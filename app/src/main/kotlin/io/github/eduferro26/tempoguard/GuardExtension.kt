package io.github.eduferro26.tempoguard

import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.extension.KarooExtension

/** Servicio que arranca el Karoo: mantiene vivo el [GuardEngine] y ofrece el campo de datos. */
class GuardExtension : KarooExtension(EXTENSION_ID, BuildConfig.VERSION_NAME) {
    private val karoo by lazy { KarooSystemService(applicationContext) }
    private val engine by lazy { GuardEngine(applicationContext, karoo) }

    override val types by lazy { listOf(GuardDataType(engine.state, extension, engine::onWatchTap)) }

    override fun onCreate() {
        super.onCreate()
        karoo.connect()
        engine.start()
    }

    override fun onDestroy() {
        engine.stop()
        karoo.disconnect()
        super.onDestroy()
    }

    companion object {
        const val EXTENSION_ID = "tempo-guard"
    }
}
