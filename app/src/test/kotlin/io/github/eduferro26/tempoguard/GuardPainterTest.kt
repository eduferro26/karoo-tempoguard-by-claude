package io.github.eduferro26.tempoguard

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Dibuja la pantalla de datos con el motor gráfico real de Android y guarda las imágenes en build/capturas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es")
class GuardPainterTest {
    private val painter = GuardPainter(RuntimeEnvironment.getApplication())
    private val gauge = GaugePainter(RuntimeEnvironment.getApplication())
    private val dentro = GuardState.PREVIEW
    private val pasado =
        dentro.copy(
            primary = Reading(Metric.POWER, 224, 215, Status.OVER),
            status = Status.OVER,
            climbElevationLeft = null,
            climbDistanceLeft = null,
            redSeconds = 8,
            totalRedSeconds = 222,
        )

    /** Interruptor general apagado, con las zonas del usuario (FTP 262, FC máx. 195). */
    private val apagado =
        pasado.copy(
            alertsOn = false,
            averagePower = 186,
            averageHeartRate = 142,
            ascent = 842,
            vam = 1_120,
            profile =
                Profile(
                    ftp = 262,
                    maxHeartRate = 195,
                    powerZones = listOf(0, 145, 197, 236, 275, 315, 393),
                    heartRateZones = listOf(0, 117, 136, 156, 175),
                ),
        )

    private val states =
        mapOf(
            "dentro" to dentro,
            "pasado" to pasado,
            "pulso_off" to dentro.copy(watched = false),
            "pulso_pasado_off" to dentro.copy(watched = false, secondary = Reading(Metric.HEART_RATE, 175, 168, Status.OVER)),
            "pulso_pasado_on" to
                dentro.copy(secondary = Reading(Metric.HEART_RATE, 175, 168, Status.OVER), status = Status.OVER, redSeconds = 4),
            "llano_verde" to
                dentro.copy(
                    terrain = Terrain.FLAT,
                    primary = Reading(Metric.POWER, 180, 199, Status.OK),
                    secondary = Reading(Metric.HEART_RATE, 130, 156, Status.OK),
                    status = Status.OK,
                    grade = 0.8,
                ),
            "bajada" to
                dentro.copy(
                    terrain = Terrain.DESCENT,
                    primary = Reading(Metric.POWER, 40, null, Status.DESCENT),
                    secondary = Reading(Metric.HEART_RATE, 121, null, Status.DESCENT),
                    status = Status.DESCENT,
                    grade = -6.4,
                ),
            "solo_pulso" to dentro.copy(primary = Reading(Metric.HEART_RATE, 150, 156, Status.NEAR), secondary = null),
            "sin_datos" to GuardState.EMPTY.copy(primary = Reading(Metric.POWER, null, 199, Status.NO_DATA)),
            "sin_perfil" to GuardState.EMPTY,
            "total_largo" to pasado.copy(totalRedSeconds = 3_822, redSeconds = 125),
            "a_la_cima_pies_millas" to dentro.copy(profile = Profile(imperialElevation = true, imperialDistance = true)),
            "a_la_cima_largo" to dentro.copy(climbElevationLeft = 1_234, climbDistanceLeft = 18_400),
            "avisos_off" to apagado,
            "avisos_off_sin_datos" to GuardState.EMPTY.copy(alertsOn = false, profile = apagado.profile),
            "avisos_off_sin_zonas" to apagado.copy(profile = Profile(ftp = 262, maxHeartRate = 195)),
            "avisos_off_pies" to apagado.copy(profile = apagado.profile.copy(imperialElevation = true)),
        )

    @Test
    fun `pagina entera de dia y de noche`() {
        states.forEach { (name, state) ->
            val day = save("pantalla_${name}_dia", state, false, 480, 641)
            val night = save("pantalla_${name}_noche", state, true, 480, 641)
            assertNotEquals(name, day.getPixel(2, 2), night.getPixel(2, 2))
        }
    }

    @Test
    fun `cuadro de dia y de noche`() {
        states.forEach { (name, state) ->
            val day = save("cuadro_${name}_dia", state, false, 480, 641, gauge::render)
            val night = save("cuadro_${name}_noche", state, true, 480, 641, gauge::render)
            assertNotEquals(name, day.getPixel(2, 2), night.getPixel(2, 2))
        }
        // La muestra de la página de elegir estilo.
        save("cuadro_muestra", dentro, false, 198, 264, gauge::render)
    }

    @Test
    fun `en una celda pequena se escala`() {
        save("pantalla_celda_dia", dentro, false, 480, 200)
    }

    @Test
    fun `fondo del estilo franjas`() {
        val day = save("fondo_dia", dentro, false, 48, 64)
        assertEquals(GuardTheme.DAY.background, day.getPixel(1, 1))
    }

    @Test
    fun `duracion del total en rojo`() {
        assertEquals("0:00", Units.duration(0))
        assertEquals("3:42", Units.duration(222))
        assertEquals("1:03:42", Units.duration(3_822))
    }

    private fun save(
        name: String,
        state: GuardState,
        night: Boolean,
        width: Int,
        height: Int,
        render: (GuardState, Boolean, Int, Int) -> Bitmap = painter::render,
    ): Bitmap {
        val bitmap = render(state, night, width, height)
        val file = File("build/capturas/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }
}
