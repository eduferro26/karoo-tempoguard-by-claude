package io.github.eduferro26.tempoguard

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

/** Guarda [GuardConfig] en SharedPreferences. Lo que no está guardado toma el valor por defecto. */
class GuardSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tempo_guard", Context.MODE_PRIVATE)

    fun load(): GuardConfig {
        val d = GuardConfig()
        return GuardConfig(
            alertsOn = prefs.getBoolean(ALERTS_ON, d.alertsOn),
            primary = enumOr(PRIMARY, d.primary),
            secondary = enumOr(SECONDARY, d.secondary),
            climbEnterGrade = decimal(CLIMB_ENTER, d.climbEnterGrade),
            climbExitGrade = decimal(CLIMB_EXIT, d.climbExitGrade),
            descentGrade = decimal(DESCENT, d.descentGrade),
            terrainSeconds = prefs.getInt(TERRAIN_SECONDS, d.terrainSeconds),
            smoothingSeconds = d.smoothingSeconds,
            flatPowerPercent = prefs.getInt(FLAT_POWER, d.flatPowerPercent),
            climbPowerPercent = prefs.getInt(CLIMB_POWER, d.climbPowerPercent),
            flatHeartRatePercent = prefs.getInt(FLAT_HR, d.flatHeartRatePercent),
            climbHeartRatePercent = prefs.getInt(CLIMB_HR, d.climbHeartRatePercent),
            burstPercent = prefs.getInt(BURST_PERCENT, d.burstPercent),
            burstSeconds = prefs.getInt(BURST_SECONDS, d.burstSeconds),
            warningPercent = prefs.getInt(WARNING, d.warningPercent),
            alertDelaySeconds = prefs.getInt(ALERT_DELAY, d.alertDelaySeconds),
            sound = prefs.getBoolean(SOUND, d.sound),
        )
    }

    fun save(config: GuardConfig) {
        prefs
            .edit()
            .putBoolean(ALERTS_ON, config.alertsOn)
            .putString(PRIMARY, config.primary.name)
            .putString(SECONDARY, config.secondary.name)
            .putFloat(CLIMB_ENTER, config.climbEnterGrade.toFloat())
            .putFloat(CLIMB_EXIT, config.climbExitGrade.toFloat())
            .putFloat(DESCENT, config.descentGrade.toFloat())
            .putInt(TERRAIN_SECONDS, config.terrainSeconds)
            .putInt(FLAT_POWER, config.flatPowerPercent)
            .putInt(CLIMB_POWER, config.climbPowerPercent)
            .putInt(FLAT_HR, config.flatHeartRatePercent)
            .putInt(CLIMB_HR, config.climbHeartRatePercent)
            .putInt(BURST_PERCENT, config.burstPercent)
            .putInt(BURST_SECONDS, config.burstSeconds)
            .putInt(WARNING, config.warningPercent)
            .putInt(ALERT_DELAY, config.alertDelaySeconds)
            .putBoolean(SOUND, config.sound)
            .apply()
    }

    /** El listener se avisa en cada cambio; SharedPreferences solo guarda una referencia débil. */
    fun register(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregister(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)

    private inline fun <reified T : Enum<T>> enumOr(
        key: String,
        default: T,
    ): T = enumValues<T>().firstOrNull { it.name == prefs.getString(key, null) } ?: default

    /** Las pendientes van con un decimal; el redondeo quita el ruido de Float. */
    private fun decimal(
        key: String,
        default: Double,
    ): Double = (prefs.getFloat(key, default.toFloat()) * 10).roundToInt() / 10.0

    private companion object {
        const val ALERTS_ON = "alerts_on"
        const val PRIMARY = "primary"
        const val SECONDARY = "secondary"
        const val CLIMB_ENTER = "climb_enter_grade"
        const val CLIMB_EXIT = "climb_exit_grade"
        const val DESCENT = "descent_grade"
        const val TERRAIN_SECONDS = "terrain_seconds"
        const val FLAT_POWER = "flat_power_percent"
        const val CLIMB_POWER = "climb_power_percent"
        const val FLAT_HR = "flat_hr_percent"
        const val CLIMB_HR = "climb_hr_percent"
        const val BURST_PERCENT = "burst_percent"
        const val BURST_SECONDS = "burst_seconds"
        const val WARNING = "warning_percent"
        const val ALERT_DELAY = "alert_delay_seconds"
        const val SOUND = "sound"
    }
}
