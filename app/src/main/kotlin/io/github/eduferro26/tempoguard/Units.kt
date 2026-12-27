package io.github.eduferro26.tempoguard

import java.util.Locale
import kotlin.math.roundToInt

/** Cómo se escriben los datos en las dos pantallas, Franjas y Cuadro, con las unidades del perfil. */
object Units {
    const val NO_VALUE = "--"
    private const val FEET_PER_METER = 3.28084
    private const val METERS_PER_MILE = 1609.344

    /** Con un decimal y coma: «5,8». */
    fun decimal(value: Double): String = String.format(Locale.forLanguageTag("es"), "%.1f", value)

    /** «3:42», o «1:03:42» pasada la hora. */
    fun duration(seconds: Int): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** Desnivel en metros o en pies, según el perfil. */
    fun elevation(
        meters: Int,
        profile: Profile,
    ): String = (if (profile.imperialElevation) (meters * FEET_PER_METER).roundToInt() else meters).toString()

    fun elevationUnit(profile: Profile): String = if (profile.imperialElevation) "ft" else "m"

    /** Distancia en km o millas, con un decimal: «1,8». */
    fun distance(
        meters: Int,
        profile: Profile,
    ): String = decimal(meters / if (profile.imperialDistance) METERS_PER_MILE else 1000.0)

    fun distanceUnit(profile: Profile): String = if (profile.imperialDistance) "mi" else "km"
}
