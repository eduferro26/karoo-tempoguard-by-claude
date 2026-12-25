package io.github.eduferro26.tempoguard

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Dibuja el campo con el motor gráfico real de Android y guarda las imágenes en build/capturas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es")
class GuardPainterTest {
    private val painter = GuardPainter()
    private val power = Reading(Metric.POWER, 212, 215, Status.NEAR)
    private val heartRate = Reading(Metric.HEART_RATE, 158, 168, Status.OK)

    private val states =
        mapOf(
            "amarillo" to GuardState.PREVIEW,
            "verde" to GuardState(Terrain.FLAT, power.copy(value = 180, limit = 199, status = Status.OK), heartRate.copy(limit = 156), Status.OK),
            "rojo" to GuardState(Terrain.CLIMB, power.copy(value = 224, status = Status.OVER), heartRate, Status.OVER),
            "freno" to GuardState(Terrain.CLIMB, power, heartRate.copy(value = 172, status = Status.OVER), Status.OVER),
            "bajada" to
                GuardState(
                    Terrain.DESCENT,
                    Reading(Metric.POWER, 40, null, Status.DESCENT),
                    Reading(Metric.HEART_RATE, 121, null, Status.DESCENT),
                    Status.DESCENT,
                ),
            "solo_pulso" to GuardState(Terrain.FLAT, Reading(Metric.HEART_RATE, 150, 156, Status.NEAR), null, Status.NEAR),
            "sin_datos" to GuardState(Terrain.FLAT, power.copy(value = null, limit = 199, status = Status.NO_DATA), null, Status.NO_DATA),
            "sin_perfil" to GuardState.EMPTY,
        )

    @Test
    fun `celda grande de dia y de noche`() {
        states.forEach { (name, state) ->
            val day = save("grande_${name}_dia", state, false, 480, 200, twoLines = true)
            val night = save("grande_${name}_noche", state, true, 480, 200, twoLines = true)
            assertNotEquals(name, day.getPixel(2, 2), night.getPixel(2, 2))
        }
    }

    @Test
    fun `celdas pequenas solo con la primera linea`() {
        states.forEach { (name, state) ->
            save("ancha_${name}_dia", state, false, 480, 133, twoLines = false)
            save("media_${name}_noche", state, true, 240, 133, twoLines = false)
        }
    }

    @Test
    fun `el color sigue al estado`() {
        val colors = Status.entries.map { FieldColors.of(it, night = false).background }.toSet()
        assertEquals(Status.entries.size, colors.size)
        val red = save("color_rojo", states.getValue("rojo"), false, 100, 50, twoLines = false)
        assertEquals(FieldColors.of(Status.OVER, night = false).background, red.getPixel(1, 1))
    }

    private fun save(
        name: String,
        state: GuardState,
        night: Boolean,
        width: Int,
        height: Int,
        twoLines: Boolean,
    ): Bitmap {
        val bitmap = painter.render(state, night, width, height, twoLines)
        val file = File("build/capturas/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }
}
