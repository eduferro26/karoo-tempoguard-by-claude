package io.github.eduferro26.tempoguard

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.InRideAlert
import io.hammerhead.karooext.models.OnStreamState
import io.hammerhead.karooext.models.PlayBeepPattern
import io.hammerhead.karooext.models.RideState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Vive en el servicio de la extensión: escucha pendiente, potencia, pulso, cadencia, perfil y estado
 * de la grabación, se los pasa a [GuardModel] y lanza los avisos. El campo de datos lee [state] y,
 * al tocar la franja de la métrica vigilada, llama a [onWatchTap].
 */
class GuardEngine(
    private val context: Context,
    private val karoo: KarooSystemService,
) {
    private val settings = GuardSettings(context)
    private val model = GuardModel(settings.load())
    private val mutableState = MutableStateFlow(GuardState.EMPTY)
    private val consumers = mutableListOf<String>()
    private var rideState: RideState? = null
    private var firstTapAt: Long? = null

    /** Se guarda en un campo porque SharedPreferences solo lo referencia débilmente. */
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update { config = settings.load() } }

    val state: StateFlow<GuardState> = mutableState.asStateFlow()

    fun start() {
        settings.register(settingsListener)
        consumers += stream(DataType.Type.ELEVATION_GRADE) { time, value -> if (value != null) onGrade(time, value) }
        consumers += stream(DataType.Type.SMOOTHED_3S_AVERAGE_POWER) { time, value -> onPower(time, value) }
        consumers += stream(DataType.Type.HEART_RATE) { time, value -> onHeartRate(time, value) }
        consumers += stream(DataType.Type.CADENCE) { time, value -> onCadence(time, value) }
        consumers += stream(DataType.Type.AVERAGE_CADENCE) { time, value -> onAverageCadence(time, value) }
        // Para la pantalla con el interruptor general apagado.
        consumers += stream(DataType.Type.AVERAGE_POWER) { time, value -> onAveragePower(time, value) }
        consumers += stream(DataType.Type.AVERAGE_HR) { time, value -> onAverageHeartRate(time, value) }
        consumers += stream(DataType.Type.ELEVATION_GAIN) { time, value -> onAscent(time, value) }
        consumers += stream(DataType.Type.AVERAGE_VERTICAL_SPEED_30S) { time, value -> onVam(time, value) }
        // ClimbER: dentro de una subida, el terreno no sale de SUBIDA por un descanso. Funciona sin ruta.
        consumers +=
            karoo.addConsumer(OnStreamState.StartStreaming(DataType.Type.CLIMB)) { event: OnStreamState ->
                val values = (event.state as? StreamState.Streaming)?.dataPoint?.values.orEmpty()
                // Fuera de una subida no llega nada, o llega a 0: las dos cosas son «sin subida».
                val elevation = values[DataType.Field.ELEVATION_TO_TOP]?.takeIf { it > 0 }
                val distance = values[DataType.Field.DISTANCE_TO_TOP]?.takeIf { it > 0 }
                update { onClimb(elevation, distance) }
            }
        consumers +=
            karoo.addConsumer { user: UserProfile ->
                update {
                    profile =
                        Profile(
                            ftp = user.ftp,
                            maxHeartRate = user.maxHr,
                            powerZones = user.powerZones.map { it.min },
                            heartRateZones = user.heartRateZones.map { it.min },
                            imperialElevation = user.preferredUnit.elevation == UserProfile.PreferredUnit.UnitType.IMPERIAL,
                            imperialDistance = user.preferredUnit.distance == UserProfile.PreferredUnit.UnitType.IMPERIAL,
                        )
                }
            }
        consumers +=
            karoo.addConsumer { ride: RideState ->
                // Grabar desde parado es una actividad nueva; volver de una pausa, no.
                val started = ride is RideState.Recording && (rideState == null || rideState is RideState.Idle)
                rideState = ride
                update {
                    if (started) newRide()
                    recording = ride is RideState.Recording
                }
            }
    }

    fun stop() {
        consumers.forEach(karoo::removeConsumer)
        consumers.clear()
        settings.unregister(settingsListener)
    }

    private fun stream(
        dataTypeId: String,
        onValue: GuardModel.(Long, Double?) -> Unit,
    ): String =
        karoo.addConsumer(OnStreamState.StartStreaming(dataTypeId)) { event: OnStreamState ->
            val value = (event.state as? StreamState.Streaming)?.dataPoint?.singleValue
            update { onValue(SystemClock.elapsedRealtime(), value) }
        }

    /** Los datos llegan por separado; cada uno vuelve a evaluar y, si cambia, redibuja el campo. */
    private fun update(change: GuardModel.() -> Unit) {
        val evaluation =
            synchronized(model) {
                model.change()
                model.evaluate(SystemClock.elapsedRealtime())
            }
        mutableState.value = evaluation.state
        evaluation.alert?.let(::warn)
    }

    /**
     * Toque en la franja de la métrica vigilada. Hacen falta dos toques en menos de [CONFIRM_MS]: el
     * primero solo avisa, para que un roce (guantes, lluvia, el timbre) no apague el aviso sin querer.
     * Cambia el mismo ajuste que «Vigilar pulso» en la pantalla de ajustes.
     */
    fun onWatchTap() {
        val now = SystemClock.elapsedRealtime()
        val config = settings.load()
        // El interruptor general manda: apagado, el toque no cambia nada y solo lo recuerda.
        if (!config.alertsOn) {
            firstTapAt = null
            showTapMessage(context.getString(R.string.alerts_off_title), context.getString(R.string.alerts_off_detail))
            return
        }
        val watched = config.secondary == Secondary.SAFETY
        // La métrica de la franja tocada: sin potenciómetro el pulso pasa arriba y la potencia abajo.
        val primary = mutableState.value.primary?.metric ?: config.primary
        val name = context.getString(if (primary == Metric.POWER) R.string.watch_name_heart_rate else R.string.watch_name_power)
        val first = firstTapAt
        if (first == null || now - first > CONFIRM_MS) {
            firstTapAt = now
            showTapMessage(
                context.getString(if (watched) R.string.tap_again_off else R.string.tap_again_on),
                context.getString(R.string.tap_again_detail, name),
            )
            return
        }
        firstTapAt = null
        settings.save(config.copy(secondary = if (watched) Secondary.OFF else Secondary.SAFETY))
        showTapMessage(
            context.getString(if (watched) R.string.watch_now_off else R.string.watch_now_on),
            context.getString(if (watched) R.string.watch_now_off_detail else R.string.watch_now_on_detail, name),
        )
    }

    private fun showTapMessage(
        title: String,
        detail: String,
    ) {
        karoo.dispatch(
            InRideAlert(
                id = TAP_ID,
                icon = R.drawable.ic_guard,
                title = title,
                detail = detail,
                autoDismissMs = CONFIRM_MS,
                backgroundColor = R.color.tap_background,
                textColor = R.color.alert_text,
            ),
        )
    }

    private fun warn(alert: Alert) {
        karoo.dispatch(
            InRideAlert(
                id = ALERT_ID,
                icon = R.drawable.ic_guard,
                title = alert.title(),
                // El Karoo enseña unos 36 caracteres de detalle: solo el límite y el terreno.
                detail = alert.limitText(),
                autoDismissMs = ALERT_MS,
                backgroundColor = R.color.alert_background,
                textColor = R.color.alert_text,
            ),
        )
        if (model.config.sound) karoo.dispatch(PlayBeepPattern(BEEPS))
    }

    private companion object {
        const val ALERT_ID = "tempo-guard"
        const val ALERT_MS = 6_000L
        const val TAP_ID = "tempo-guard-toque"

        /** Tiempo para el segundo toque; también lo que dura el mensaje. */
        const val CONFIRM_MS = 3_000L
        val BEEPS =
            listOf(
                PlayBeepPattern.Tone(frequency = 2_000, durationMs = 150),
                PlayBeepPattern.Tone(frequency = null, durationMs = 100),
                PlayBeepPattern.Tone(frequency = 2_000, durationMs = 150),
            )
    }
}
