package io.github.eduferro26.tempoguard

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.UserProfile
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Ajustes en el propio Karoo. Cada cambio se guarda al momento y el [GuardEngine], que escucha
 * las preferencias, lo aplica en caliente. Es también la pantalla que abre el lanzador.
 */
class SettingsActivity : Activity() {
    private lateinit var settings: GuardSettings
    private lateinit var config: GuardConfig
    private var profile = Profile()
    private val refreshers = mutableListOf<() -> Unit>()
    private val karoo by lazy { KarooSystemService(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = GuardSettings(this)
        config = settings.load()
        setContentView(build())
        refresh()

        // El perfil solo hace falta para mostrar los W y ppm al lado de cada %.
        karoo.connect()
        karoo.addConsumer { user: UserProfile ->
            runOnUiThread {
                profile = Profile(ftp = user.ftp, maxHeartRate = user.maxHr)
                refresh()
            }
        }
    }

    override fun onDestroy() {
        // Fuera del Karoo no hay servicio al que conectarse y desconectar falla.
        runCatching { karoo.disconnect() }
        super.onDestroy()
    }

    private fun build(): View {
        val column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(16))
            }
        column.addView(text(getString(R.string.app_name), 24f, bold = true))
        column.addView(text(getString(R.string.version, BuildConfig.VERSION_NAME), 14f, muted = true))

        column.addView(section(R.string.section_metric))
        column.addView(
            choice(
                R.string.primary,
                listOf(Metric.POWER to R.string.power, Metric.HEART_RATE to R.string.heart_rate),
                { primary },
                { copy(primary = it) },
            ),
        )
        column.addView(
            choice(
                R.string.secondary,
                listOf(Secondary.SAFETY to R.string.secondary_safety, Secondary.OFF to R.string.secondary_off),
                { secondary },
                { copy(secondary = it) },
            ),
        )

        column.addView(section(R.string.section_terrain))
        column.addView(number(R.string.climb_enter, 0.5, 1.0..10.0, this::grade, { climbEnterGrade }) { copy(climbEnterGrade = it, climbExitGrade = minOf(climbExitGrade, it)) })
        column.addView(number(R.string.climb_exit, 0.5, 0.0..10.0, this::grade, { climbExitGrade }) { copy(climbExitGrade = it, climbEnterGrade = maxOf(climbEnterGrade, it)) })
        column.addView(number(R.string.descent, 0.5, -10.0..0.0, this::grade, { descentGrade }) { copy(descentGrade = it) })
        column.addView(number(R.string.terrain_seconds, 5.0, 5.0..120.0, this::seconds, { terrainSeconds.toDouble() }) { copy(terrainSeconds = it.roundToInt()) })

        column.addView(section(R.string.section_limits))
        column.addView(
            number(R.string.flat_power, 1.0, 50.0..120.0, this::percent, { flatPowerPercent.toDouble() }, { watts(profile.ftp, flatPowerPercent) }) {
                copy(flatPowerPercent = it.roundToInt())
            },
        )
        column.addView(
            number(R.string.climb_power, 1.0, 50.0..120.0, this::percent, { climbPowerPercent.toDouble() }, { watts(profile.ftp, climbPowerPercent) }) {
                copy(climbPowerPercent = it.roundToInt())
            },
        )
        column.addView(
            number(R.string.flat_hr, 1.0, 50.0..100.0, this::percent, { flatHeartRatePercent.toDouble() }, { bpm(profile.maxHeartRate, flatHeartRatePercent) }) {
                copy(flatHeartRatePercent = it.roundToInt())
            },
        )
        column.addView(
            number(R.string.climb_hr, 1.0, 50.0..100.0, this::percent, { climbHeartRatePercent.toDouble() }, { bpm(profile.maxHeartRate, climbHeartRatePercent) }) {
                copy(climbHeartRatePercent = it.roundToInt())
            },
        )
        column.addView(
            number(R.string.burst_percent, 1.0, 0.0..20.0, { "+${percent(it)}" }, { burstPercent.toDouble() }, this::burstLimit) {
                copy(burstPercent = it.roundToInt())
            },
        )
        column.addView(number(R.string.burst_seconds, 5.0, 0.0..120.0, this::seconds, { burstSeconds.toDouble() }) { copy(burstSeconds = it.roundToInt()) })

        column.addView(section(R.string.section_alerts))
        column.addView(number(R.string.warning, 1.0, 80.0..99.0, this::percent, { warningPercent.toDouble() }) { copy(warningPercent = it.roundToInt()) })
        column.addView(number(R.string.alert_delay, 5.0, 0.0..120.0, this::seconds, { alertDelaySeconds.toDouble() }) { copy(alertDelaySeconds = it.roundToInt()) })
        column.addView(choice(R.string.sound, listOf(true to R.string.yes, false to R.string.no), { sound }, { copy(sound = it) }))

        val buttons = LinearLayout(this).apply { setPadding(0, dp(20), 0, 0) }
        buttons.addView(
            button(getString(R.string.defaults)) { change(GuardConfig()) }.apply { id = R.id.defaults },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f),
        )
        buttons.addView(
            button(getString(R.string.back)) { finish() }.apply { id = R.id.back },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(8) },
        )
        column.addView(buttons)

        return ScrollView(this).apply { addView(column, MATCH_PARENT, WRAP_CONTENT) }
    }

    private fun change(next: GuardConfig) {
        config = next
        settings.save(next)
        refresh()
    }

    private fun refresh() = refreshers.forEach { it() }

    /** Fila con una opción que cambia al tocar el botón. */
    private fun <T> choice(
        label: Int,
        options: List<Pair<T, Int>>,
        get: GuardConfig.() -> T,
        set: GuardConfig.(T) -> GuardConfig,
    ): View {
        val row = row(label)
        val toggle =
            button("") {
                val index = options.indexOfFirst { it.first == config.get() }
                change(config.set(options[(index + 1) % options.size].first))
            }
        row.addView(toggle, LinearLayout.LayoutParams(dp(150), WRAP_CONTENT))
        refreshers += { toggle.text = getString(options.first { it.first == config.get() }.second) }
        return row
    }

    /** Fila con − valor + y, opcionalmente, lo que supone según el perfil. */
    private fun number(
        label: Int,
        step: Double,
        range: ClosedFloatingPointRange<Double>,
        format: (Double) -> String,
        get: GuardConfig.() -> Double,
        extra: (GuardConfig.() -> String)? = null,
        set: GuardConfig.(Double) -> GuardConfig,
    ): View {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = row(label)
        val value = text("", 18f, bold = true).apply { gravity = Gravity.CENTER }
        fun shift(sign: Int) {
            val next = ((config.get() + sign * step) * 10).roundToInt() / 10.0
            change(config.set(next.coerceIn(range)))
        }
        row.addView(button("−") { shift(-1) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        row.addView(value, LinearLayout.LayoutParams(dp(62), WRAP_CONTENT))
        row.addView(button("+") { shift(+1) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        column.addView(row)
        val hint = extra?.let { text("", 14f, muted = true).apply { gravity = Gravity.END } }
        hint?.let(column::addView)
        refreshers += {
            value.text = format(config.get())
            hint?.text = config.extra()
        }
        return column
    }

    private fun row(label: Int): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            addView(text(getString(label), 16f), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }

    private fun section(title: Int): View =
        text(getString(title), 18f, bold = true).apply {
            setTextColor(getColor(R.color.accent))
            setPadding(0, dp(18), 0, dp(4))
        }

    private fun text(
        value: String,
        sizeSp: Float,
        bold: Boolean = false,
        muted: Boolean = false,
    ) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(getColor(if (muted) R.color.muted else R.color.ink))
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(
        label: String,
        onClick: () -> Unit,
    ) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun grade(value: Double) = String.format(Locale.forLanguageTag("es"), "%.1f %%", value)

    private fun percent(value: Double) = "${value.roundToInt()} %"

    private fun seconds(value: Double) = "${value.roundToInt()} s"

    private fun watts(
        ftp: Int,
        percent: Int,
    ) = percentOf(ftp, percent)?.let { getString(R.string.watts, it) } ?: getString(R.string.no_ftp)

    private fun bpm(
        maxHeartRate: Int,
        percent: Int,
    ) = percentOf(maxHeartRate, percent)?.let { getString(R.string.bpm, it) } ?: getString(R.string.no_max_hr)

    private fun burstLimit(config: GuardConfig): String {
        val limit = percentOf(profile.ftp, config.climbPowerPercent) ?: return getString(R.string.no_ftp)
        return getString(R.string.burst_up_to, (limit * (100 + config.burstPercent) / 100.0).toInt())
    }
}
