package io.github.eduferro26.tempoguard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.UserProfile
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Ajustes en el propio Karoo, con el aspecto de sus pantallas (piezas de [KarooComponents]).
 * Cada cambio se guarda al momento y el [GuardEngine], que escucha las preferencias, lo aplica en
 * caliente. Es también la pantalla que abre el lanzador.
 */
class SettingsActivity : ComponentActivity() {
    private val karoo by lazy { KarooSystemService(this) }
    private var profile by mutableStateOf(Profile())

    /** Con una actividad grabando o en pausa, el interruptor general no se puede tocar. */
    private var riding by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Como las pantallas del Karoo: sin la barra de estado de Android.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.statusBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val settings = GuardSettings(this)
        setContent {
            var config by remember { mutableStateOf(settings.load()) }
            SettingsScreen(
                config = config,
                profile = profile,
                riding = riding,
                onChange = {
                    config = it
                    settings.save(it)
                },
                onClose = ::finish,
            )
        }

        // El perfil solo hace falta para mostrar los W y ppm al lado de cada %.
        karoo.connect()
        karoo.addConsumer { user: UserProfile ->
            runOnUiThread { profile = Profile(ftp = user.ftp, maxHeartRate = user.maxHr) }
        }
        karoo.addConsumer { ride: RideState ->
            runOnUiThread { riding = ride !is RideState.Idle }
        }
    }

    override fun onDestroy() {
        // Fuera del Karoo no hay servicio al que conectarse y desconectar falla.
        runCatching { karoo.disconnect() }
        super.onDestroy()
    }
}

/** Páginas interiores; cada una se abre desde su fila, como «Alertas de audio» en el Karoo. */
enum class SettingsPage { MAIN, PRIMARY, CLIMB_ENTER, CLIMB_EXIT, DESCENT, TERRAIN_TIME, FLAT, CLIMB, BURST, WARNING, ALERT_DELAY }

@Composable
fun SettingsScreen(
    config: GuardConfig,
    profile: Profile,
    onChange: (GuardConfig) -> Unit,
    onClose: () -> Unit,
    startPage: SettingsPage = SettingsPage.MAIN,
    riding: Boolean = false,
) {
    var page by remember { mutableStateOf(startPage) }
    val back = { if (page == SettingsPage.MAIN) onClose() else page = SettingsPage.MAIN }
    BackHandler(enabled = page != SettingsPage.MAIN) { page = SettingsPage.MAIN }

    Box(modifier = Modifier.fillMaxSize().background(KarooColors.Background)) {
        when (page) {
            SettingsPage.MAIN -> MainPage(config, profile, riding, onChange) { page = it }
            SettingsPage.PRIMARY -> PrimaryPage(config, onChange)
            SettingsPage.CLIMB_ENTER -> ClimbEnterPage(config, onChange)
            SettingsPage.CLIMB_EXIT -> ClimbExitPage(config, onChange)
            SettingsPage.DESCENT -> DescentPage(config, onChange)
            SettingsPage.TERRAIN_TIME -> TerrainTimePage(config, onChange)
            SettingsPage.FLAT -> LimitsPage(stringResource(R.string.flat), climb = false, config, profile, onChange)
            SettingsPage.CLIMB -> LimitsPage(stringResource(R.string.climb), climb = true, config, profile, onChange)
            SettingsPage.BURST -> BurstPage(config, profile, onChange)
            SettingsPage.WARNING -> WarningPage(config, onChange)
            SettingsPage.ALERT_DELAY -> AlertDelayPage(config, onChange)
        }
        KarooBackButton(onClick = back, modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun MainPage(
    config: GuardConfig,
    profile: Profile,
    riding: Boolean,
    onChange: (GuardConfig) -> Unit,
    open: (SettingsPage) -> Unit,
) {
    var confirmReset by remember { mutableStateOf(false) }
    val power = config.primary == Metric.POWER
    KarooPage(stringResource(R.string.app_name)) {
        // Interruptor general: manda sobre todo y no se cambia con una actividad en marcha.
        KarooSectionHeader(stringResource(R.string.section_general))
        KarooRow(
            label = stringResource(R.string.alerts_master),
            icon = if (config.alertsOn) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
            iconTint = if (riding) KarooColors.TextHint else KarooColors.Accent,
            labelColor = if (riding) KarooColors.TextHint else KarooColors.Text,
            subLabel =
                stringResource(
                    when {
                        riding -> R.string.alerts_master_locked
                        config.alertsOn -> R.string.alerts_master_on
                        else -> R.string.alerts_master_off
                    },
                ),
            value = onOff(config.alertsOn),
            onClick = if (riding) null else ({ onChange(config.copy(alertsOn = !config.alertsOn)) }),
        )

        KarooSectionHeader(stringResource(R.string.section_metric))
        KarooRow(
            label = stringResource(R.string.primary),
            icon = metricIcon(config.primary),
            value = stringResource(if (power) R.string.power else R.string.heart_rate),
            onClick = { open(SettingsPage.PRIMARY) },
        )
        KarooToggleRow(
            label = stringResource(if (power) R.string.watch_heart_rate else R.string.watch_power),
            icon = metricIcon(if (power) Metric.HEART_RATE else Metric.POWER),
            subLabel = stringResource(R.string.watch_desc),
            checked = config.secondary == Secondary.SAFETY,
            onCheckedChange = { onChange(config.copy(secondary = if (it) Secondary.SAFETY else Secondary.OFF)) },
        )

        KarooSectionHeader(stringResource(R.string.section_terrain))
        KarooRow(
            label = stringResource(R.string.climb_enter),
            icon = Icons.AutoMirrored.Outlined.TrendingUp,
            value = grade(config.climbEnterGrade),
            onClick = { open(SettingsPage.CLIMB_ENTER) },
        )
        KarooRow(
            label = stringResource(R.string.climb_exit),
            icon = Icons.AutoMirrored.Outlined.TrendingFlat,
            value = grade(config.climbExitGrade),
            onClick = { open(SettingsPage.CLIMB_EXIT) },
        )
        KarooRow(
            label = stringResource(R.string.descent),
            icon = Icons.AutoMirrored.Outlined.TrendingDown,
            value = grade(config.descentGrade),
            onClick = { open(SettingsPage.DESCENT) },
        )
        KarooRow(
            label = stringResource(R.string.terrain_time),
            icon = Icons.Outlined.Timer,
            value = seconds(config.terrainSeconds),
            onClick = { open(SettingsPage.TERRAIN_TIME) },
        )

        KarooSectionHeader(stringResource(R.string.section_limits))
        KarooRow(
            label = stringResource(R.string.flat),
            icon = Icons.AutoMirrored.Outlined.TrendingFlat,
            subLabel = limitsSummary(config.flatPowerPercent, config.flatHeartRatePercent, profile),
            onClick = { open(SettingsPage.FLAT) },
        )
        KarooRow(
            label = stringResource(R.string.climb),
            icon = Icons.Outlined.Terrain,
            subLabel = limitsSummary(config.climbPowerPercent, config.climbHeartRatePercent, profile),
            onClick = { open(SettingsPage.CLIMB) },
        )
        KarooRow(
            label = stringResource(R.string.burst),
            icon = Icons.Outlined.Whatshot,
            subLabel = if (config.burstOn) stringResource(R.string.burst_summary, config.burstPercent, config.burstSeconds) else null,
            value = onOff(config.burstOn),
            onClick = { open(SettingsPage.BURST) },
        )

        KarooSectionHeader(stringResource(R.string.section_alerts))
        KarooRow(
            label = stringResource(R.string.warning),
            icon = Icons.Outlined.WarningAmber,
            value = percent(config.warningPercent),
            onClick = { open(SettingsPage.WARNING) },
        )
        KarooRow(
            label = stringResource(R.string.alert_delay),
            icon = Icons.Outlined.NotificationsNone,
            value = seconds(config.alertDelaySeconds),
            onClick = { open(SettingsPage.ALERT_DELAY) },
        )
        KarooToggleRow(
            label = stringResource(R.string.sound),
            icon = Icons.AutoMirrored.Outlined.VolumeUp,
            checked = config.sound,
            onCheckedChange = { onChange(config.copy(sound = it)) },
        )

        KarooSectionHeader(stringResource(R.string.section_manage))
        KarooRow(
            label = stringResource(if (confirmReset) R.string.reset_confirm else R.string.reset),
            icon = Icons.Outlined.Refresh,
            subLabel = stringResource(R.string.reset_desc),
            onClick = {
                // El interruptor general no se toca al restablecer: es un modo, no un ajuste fino.
                if (confirmReset) onChange(GuardConfig(alertsOn = config.alertsOn))
                confirmReset = !confirmReset
            },
        )

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(R.string.version, BuildConfig.VERSION_NAME),
            fontSize = 12.sp,
            color = KarooColors.TextHint,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PrimaryPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    KarooPage(stringResource(R.string.primary_title)) {
        KarooHeading(stringResource(R.string.primary_title), metricIcon(config.primary))
        KarooSegmented(
            options = listOf(stringResource(R.string.power), stringResource(R.string.heart_rate)),
            selectedIndex = if (config.primary == Metric.POWER) 0 else 1,
        ) { onChange(config.copy(primary = if (it == 0) Metric.POWER else Metric.HEART_RATE)) }
        KarooDescription(stringResource(R.string.primary_desc))
    }
}

@Composable
private fun ClimbEnterPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    val range = 1.0..10.0
    KarooPage(stringResource(R.string.climb_enter)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.climb_enter), stringResource(R.string.unit_grade), config.climbEnterGrade, range, 0.5) {
                onChange(config.copy(climbEnterGrade = it, climbExitGrade = minOf(config.climbExitGrade, it)))
            }
        }
        KarooDescription(
            stringResource(R.string.climb_enter_desc, grade(config.climbEnterGrade), config.terrainSeconds) + " " + rangeHint(range, "%"),
        )
    }
}

@Composable
private fun ClimbExitPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    // Ligado a la entrada: la salida nunca queda por encima.
    val range = 0.0..config.climbEnterGrade
    KarooPage(stringResource(R.string.climb_exit)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.climb_exit), stringResource(R.string.unit_grade), config.climbExitGrade, range, 0.5) {
                onChange(config.copy(climbExitGrade = it))
            }
        }
        KarooDescription(
            stringResource(R.string.climb_exit_desc, grade(config.climbExitGrade), config.terrainSeconds) + " " + rangeHint(range, "%"),
        )
    }
}

@Composable
private fun DescentPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    // Se escribe en positivo (3) y se guarda en negativo (−3): el teclado numérico no tiene signo.
    val range = 0.0..10.0
    KarooPage(stringResource(R.string.descent)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.descent), stringResource(R.string.unit_descent), -config.descentGrade, range, 0.5) {
                onChange(config.copy(descentGrade = -it))
            }
        }
        KarooDescription(
            stringResource(R.string.descent_desc, grade(config.descentGrade), config.terrainSeconds) + " " + rangeHint(range, "%"),
        )
    }
}

@Composable
private fun TerrainTimePage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    val range = 5.0..60.0
    KarooPage(stringResource(R.string.terrain_time)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.terrain_time), stringResource(R.string.unit_seconds), config.terrainSeconds.toDouble(), range, 1.0) {
                onChange(config.copy(terrainSeconds = it.roundToInt()))
            }
        }
        KarooDescription(stringResource(R.string.terrain_time_desc, config.terrainSeconds) + " " + rangeHint(range, "s"))
    }
}

@Composable
private fun LimitsPage(
    title: String,
    climb: Boolean,
    config: GuardConfig,
    profile: Profile,
    onChange: (GuardConfig) -> Unit,
) {
    val powerPercent = if (climb) config.climbPowerPercent else config.flatPowerPercent
    val heartRatePercent = if (climb) config.climbHeartRatePercent else config.flatHeartRatePercent
    val powerRange = 50.0..120.0
    val heartRateRange = 50.0..100.0
    KarooPage(title) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.power), stringResource(R.string.unit_ftp), powerPercent.toDouble(), powerRange, 1.0) {
                val value = it.roundToInt()
                onChange(if (climb) config.copy(climbPowerPercent = value) else config.copy(flatPowerPercent = value))
            }
        }
        KarooDescription(powerDescription(powerPercent, profile) + " " + rangeHint(powerRange, "%"))
        KarooNumberBlock {
            NumberRow(stringResource(R.string.heart_rate), stringResource(R.string.unit_max_hr), heartRatePercent.toDouble(), heartRateRange, 1.0) {
                val value = it.roundToInt()
                onChange(if (climb) config.copy(climbHeartRatePercent = value) else config.copy(flatHeartRatePercent = value))
            }
        }
        KarooDescription(heartRateDescription(heartRatePercent, profile) + " " + rangeHint(heartRateRange, "%"))
    }
}

@Composable
private fun BurstPage(
    config: GuardConfig,
    profile: Profile,
    onChange: (GuardConfig) -> Unit,
) {
    val title = stringResource(R.string.burst)
    val defaults = GuardConfig()
    val marginRange = 1.0..15.0
    val durationRange = 5.0..120.0
    KarooPage(title) {
        KarooHeading(title, Icons.Outlined.Whatshot)
        KarooOnOff(config.burstOn) { on ->
            onChange(
                if (on) {
                    config.copy(
                        burstPercent = config.burstPercent.takeIf { it > 0 } ?: defaults.burstPercent,
                        burstSeconds = config.burstSeconds.takeIf { it > 0 } ?: defaults.burstSeconds,
                    )
                } else {
                    config.copy(burstPercent = 0)
                },
            )
        }
        KarooDescription(stringResource(R.string.burst_desc))
        if (config.burstOn) {
            KarooNumberBlock {
                NumberRow(stringResource(R.string.burst_margin), stringResource(R.string.unit_over_limit), config.burstPercent.toDouble(), marginRange, 1.0) {
                    onChange(config.copy(burstPercent = it.roundToInt()))
                }
            }
            KarooDescription(burstDescription(config.burstPercent, config, profile) + " " + rangeHint(marginRange, "%"))
            KarooNumberBlock {
                NumberRow(stringResource(R.string.burst_duration), stringResource(R.string.unit_seconds), config.burstSeconds.toDouble(), durationRange, 1.0) {
                    onChange(config.copy(burstSeconds = it.roundToInt()))
                }
            }
            KarooDescription(stringResource(R.string.burst_duration_desc, config.burstSeconds) + " " + rangeHint(durationRange, "s"))
        }
    }
}

@Composable
private fun WarningPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    val range = 80.0..99.0
    KarooPage(stringResource(R.string.warning)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.warning), stringResource(R.string.unit_of_limit), config.warningPercent.toDouble(), range, 1.0) {
                onChange(config.copy(warningPercent = it.roundToInt()))
            }
        }
        KarooDescription(stringResource(R.string.warning_desc, config.warningPercent) + " " + rangeHint(range, "%"))
    }
}

@Composable
private fun AlertDelayPage(
    config: GuardConfig,
    onChange: (GuardConfig) -> Unit,
) {
    val range = 0.0..60.0
    KarooPage(stringResource(R.string.alert_delay)) {
        KarooNumberBlock {
            NumberRow(stringResource(R.string.alert_delay), stringResource(R.string.unit_seconds_red), config.alertDelaySeconds.toDouble(), range, 1.0) {
                onChange(config.copy(alertDelaySeconds = it.roundToInt()))
            }
        }
        KarooDescription(stringResource(R.string.alert_delay_desc, config.alertDelaySeconds) + " " + rangeHint(range, "s"))
    }
}

/** Página con título fijo y contenido que se desplaza, dejando sitio al botón de volver. */
@Composable
private fun KarooPage(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        KarooTitleBar(title)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = KarooBackButtonClearance),
        ) {
            content()
        }
    }
}

/**
 * Fila con recuadro numérico. Lo escrito se ajusta al paso [step] y a [range] (200 % pasa a 120 %),
 * se guarda y el recuadro muestra el valor ya ajustado.
 */
@Composable
private fun NumberRow(
    label: String,
    unit: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    onSave: (Double) -> Unit,
) {
    val decimal = step < 1.0
    KarooNumberRow(label, unit, number(value, decimal), decimal) { typed ->
        val snapped = snap(typed, range, step)
        if (snapped != value) onSave(snapped)
        number(snapped, decimal)
    }
}

/** «Entre 1 y 10 %.» */
@Composable
private fun rangeHint(
    range: ClosedFloatingPointRange<Double>,
    unit: String,
): String {
    val decimal = range.start % 1.0 != 0.0 || range.endInclusive % 1.0 != 0.0
    return stringResource(R.string.range_hint, number(range.start, decimal), number(range.endInclusive, decimal), unit)
}

private fun number(
    value: Double,
    decimal: Boolean,
) = if (decimal) String.format(Locale.forLanguageTag("es"), "%.1f", value) else value.roundToInt().toString()

private fun snap(
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
): Double {
    val steps = ((value - range.start) / step).roundToInt()
    val snapped = range.start + steps * step
    return (Math.round(snapped * 10) / 10.0).coerceIn(range.start, range.endInclusive)
}

private val GuardConfig.burstOn get() = burstPercent > 0 && burstSeconds > 0

private fun metricIcon(metric: Metric): ImageVector = if (metric == Metric.POWER) Icons.Outlined.Bolt else Icons.Outlined.FavoriteBorder

@Composable
private fun onOff(on: Boolean) = if (on) "Encendido" else "Apagado"

private fun grade(value: Double) = String.format(Locale.forLanguageTag("es"), "%.1f %%", value).replace("-", "−")

private fun percent(value: Int) = "$value %"

private fun seconds(value: Int) = "$value s"

/** «199 W · 156 ppm» con el perfil; si falta, los porcentajes. */
@Composable
private fun limitsSummary(
    powerPercent: Int,
    heartRatePercent: Int,
    profile: Profile,
): String {
    val power = percentOf(profile.ftp, powerPercent)?.let { stringResource(R.string.watts, it) } ?: stringResource(R.string.percent_ftp, powerPercent)
    val heartRate =
        percentOf(profile.maxHeartRate, heartRatePercent)?.let { stringResource(R.string.bpm, it) }
            ?: stringResource(R.string.percent_max_hr, heartRatePercent)
    return stringResource(R.string.limits_summary, power, heartRate)
}

@Composable
private fun powerDescription(
    percent: Int,
    profile: Profile,
): String =
    percentOf(profile.ftp, percent)?.let { stringResource(R.string.limit_power_desc, percent, it) }
        ?: stringResource(R.string.limit_power_no_ftp, percent)

@Composable
private fun heartRateDescription(
    percent: Int,
    profile: Profile,
): String =
    percentOf(profile.maxHeartRate, percent)?.let { stringResource(R.string.limit_hr_desc, percent, it) }
        ?: stringResource(R.string.limit_hr_no_max, percent)

/** Hasta dónde llega el repecho, con el límite de subida de la métrica principal. */
@Composable
private fun burstDescription(
    burstPercent: Int,
    config: GuardConfig,
    profile: Profile,
): String {
    val power = config.primary == Metric.POWER
    val limit =
        if (power) percentOf(profile.ftp, config.climbPowerPercent) else percentOf(profile.maxHeartRate, config.climbHeartRatePercent)
    limit ?: return stringResource(R.string.burst_margin_desc_no_ftp, burstPercent)
    val top = (limit * (100 + burstPercent) / 100.0).toInt()
    val shown = stringResource(if (power) R.string.watts else R.string.bpm, top)
    return stringResource(R.string.burst_margin_desc, shown, burstPercent)
}
