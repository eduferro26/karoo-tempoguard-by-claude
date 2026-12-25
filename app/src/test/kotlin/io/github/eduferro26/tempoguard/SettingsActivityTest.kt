package io.github.eduferro26.tempoguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.compose.setContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

/**
 * Dibuja cada página de ajustes a la escala exacta del Karoo 3 (480 × 800 px, 300 dpi) y guarda las
 * imágenes en build/capturas, para compararlas con las pantallas del Karoo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es-w256dp-h426dp-300dpi")
class SettingsActivityTest {
    private val app = RuntimeEnvironment.getApplication()

    /** Con el perfil del usuario, para que salgan los W y ppm. */
    private val profile = Profile(ftp = 262, maxHeartRate = 195)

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
    fun `cada pagina a la escala del Karoo`() {
        SettingsPage.entries.forEach { capture("ajustes_${it.name.lowercase()}", it) }
        capture("ajustes_burst_apagado", SettingsPage.BURST, GuardConfig(burstPercent = 0))
        capture("ajustes_main_sin_perfil", SettingsPage.MAIN, profile = Profile())
        capture("ajustes_main_pulso", SettingsPage.MAIN, GuardConfig(primary = Metric.HEART_RATE, secondary = Secondary.OFF))
        capture("ajustes_main_avisos_off", SettingsPage.MAIN, GuardConfig(alertsOn = false))
        capture("ajustes_main_en_marcha", SettingsPage.MAIN, riding = true)
    }

    @Test
    @Config(qualifiers = "es-w256dp-h1200dp-300dpi")
    fun `pagina principal entera`() = capture("ajustes_main_entera", SettingsPage.MAIN)

    @Test
    fun `los ajustes se guardan y se leen igual`() {
        val settings = GuardSettings(app)
        val config =
            GuardConfig(
                alertsOn = false,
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

    private fun capture(
        name: String,
        page: SettingsPage,
        config: GuardConfig = GuardConfig(),
        profile: Profile = this.profile,
        riding: Boolean = false,
    ) {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        activity.setContent { SettingsScreen(config, profile, onChange = {}, onClose = {}, startPage = page, riding = riding) }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = activity.window.decorView.findViewById<View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val file = File("build/capturas/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
