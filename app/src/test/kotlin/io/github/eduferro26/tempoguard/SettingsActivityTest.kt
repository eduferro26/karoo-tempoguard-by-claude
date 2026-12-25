package io.github.eduferro26.tempoguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.ScrollView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es-w320dp-h533dp-hdpi")
class SettingsActivityTest {
    private val app = RuntimeEnvironment.getApplication()

    /** Fuera del Karoo no existe su servicio; sin esto Robolectric finge una conexión vacía. */
    @Before
    fun withoutKaroo() {
        shadowOf(app).declareActionUnbindable("KarooSystem")
    }

    @Test
    fun `la app se puede abrir desde el menu`() {
        assertNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
    }

    @Test
    fun `se dibuja de dia`() = capture("ajustes_dia")

    @Test
    @Config(qualifiers = "+night")
    fun `se dibuja de noche`() = capture("ajustes_noche")

    @Test
    fun `valores por defecto y volver`() {
        val settings = GuardSettings(app)
        settings.save(GuardConfig(flatPowerPercent = 70, sound = false, climbEnterGrade = 5.0))
        assertEquals(70, settings.load().flatPowerPercent)

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        activity.findViewById<View>(R.id.defaults).performClick()
        assertEquals(GuardConfig(), settings.load())

        activity.findViewById<View>(R.id.back).performClick()
        assertTrue(activity.isFinishing)
    }

    @Test
    fun `los ajustes se guardan y se leen igual`() {
        val settings = GuardSettings(app)
        val config =
            GuardConfig(
                primary = Metric.HEART_RATE,
                secondary = Secondary.OFF,
                climbEnterGrade = 4.5,
                climbExitGrade = 3.0,
                descentGrade = -2.5,
                terrainSeconds = 30,
                burstPercent = 0,
                alertDelaySeconds = 20,
                sound = false,
            )
        settings.save(config)
        assertEquals(config, settings.load())
    }

    /** Captura la pantalla entera, también lo que queda por debajo del desplazamiento. */
    private fun capture(name: String) {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val scroll = activity.findViewById<View>(android.R.id.content).let { (it as android.view.ViewGroup).getChildAt(0) as ScrollView }
        val content = scroll.getChildAt(0)
        val bitmap = Bitmap.createBitmap(scroll.width, content.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(activity.getColor(R.color.background))
        content.draw(canvas)
        val file = File("build/capturas/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
