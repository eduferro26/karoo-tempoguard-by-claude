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
 * Vive en el servicio de la extensión: escucha pendiente, potencia, pulso, perfil y estado de la
 * grabación, se los pasa a [GuardModel] y lanza los avisos. El campo de datos solo lee [state].
 */
class GuardEngine(
    private val context: Context,
    private val karoo: KarooSystemService,
) {
    private val settings = GuardSettings(context)
    private val model = GuardModel(settings.load())
    private val mutableState = MutableStateFlow(GuardState.EMPTY)
    private val consumers = mutableListOf<String>()

    /** Se guarda en un campo porque SharedPreferences solo lo referencia débilmente. */
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update { config = settings.load() } }

    val state: StateFlow<GuardState> = mutableState.asStateFlow()

    fun start() {
        settings.register(settingsListener)
        consumers += stream(DataType.Type.ELEVATION_GRADE) { time, value -> if (value != null) onGrade(time, value) }
        consumers += stream(DataType.Type.SMOOTHED_3S_AVERAGE_POWER) { time, value -> onPower(time, value) }
        consumers += stream(DataType.Type.HEART_RATE) { time, value -> onHeartRate(time, value) }
        consumers +=
            karoo.addConsumer { user: UserProfile ->
                update { profile = Profile(ftp = user.ftp, maxHeartRate = user.maxHr) }
            }
        consumers +=
            karoo.addConsumer { ride: RideState ->
                update { recording = ride is RideState.Recording }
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

    private fun warn(alert: Alert) {
        karoo.dispatch(
            InRideAlert(
                id = ALERT_ID,
                icon = R.drawable.ic_guard,
                title = alert.title(),
                detail = context.getString(R.string.alert_detail, model.config.alertDelaySeconds),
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
        val BEEPS =
            listOf(
                PlayBeepPattern.Tone(frequency = 2_000, durationMs = 150),
                PlayBeepPattern.Tone(frequency = null, durationMs = 100),
                PlayBeepPattern.Tone(frequency = 2_000, durationMs = 150),
            )
    }
}
