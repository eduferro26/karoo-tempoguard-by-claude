plugins {
    // Mismas versiones que karoo-screens. AGP 9 ya incluye el soporte de Kotlin.
    id("com.android.application") version "9.4.1" apply false
    // Solo para la pantalla de ajustes; misma versión que karoo-lightcontrol.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
