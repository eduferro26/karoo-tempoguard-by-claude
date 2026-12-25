package io.github.eduferro26.tempoguard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.widget.RemoteViews
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.ViewConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Campo gráfico: «212 / 215 W · SUBIDA» sobre el color del estado y, si cabe, la métrica secundaria debajo. */
class GuardDataType(
    private val state: StateFlow<GuardState>,
    extension: String,
) : DataTypeImpl(extension, TYPE_ID) {
    override fun startView(
        context: Context,
        config: ViewConfig,
        emitter: ViewEmitter,
    ) {
        emitter.onNext(UpdateGraphicConfig(showHeader = false))

        val source = if (config.preview) MutableStateFlow(GuardState.PREVIEW) else state
        val (width, height) = config.viewSize
        val twoLines = config.gridSize.second >= LARGE_ROWS
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            val painter = GuardPainter()
            var drawn: Pair<GuardState, Boolean>? = null
            var drawnAt = 0L
            // Se redibuja al llegar cada dato, pero no más de una vez por segundo: el SDK descarta el resto.
            source.collect {
                val wait = drawnAt + UPDATE_MS - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                val next = source.value to isNight(context)
                if (next != drawn) {
                    val views = RemoteViews(context.packageName, R.layout.field)
                    views.setImageViewBitmap(R.id.field, painter.render(next.first, next.second, width, height, twoLines))
                    emitter.updateView(views)
                    drawn = next
                    drawnAt = SystemClock.elapsedRealtime()
                }
            }
        }
        emitter.setCancellable { scope.cancel() }
    }

    private fun isNight(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    companion object {
        const val TYPE_ID = "guard"

        /** El SDK descarta las actualizaciones a más de una por segundo (con 100 ms de margen). */
        const val UPDATE_MS = 1_000L

        /** A partir de este alto (de 60) el campo es «grande» y muestra la segunda línea. */
        const val LARGE_ROWS = 15
    }
}

/** Dibuja el campo en un bitmap; separado de la vista para poder sacar capturas en los tests. */
class GuardPainter {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

    fun render(
        state: GuardState,
        night: Boolean,
        width: Int,
        height: Int,
        twoLines: Boolean,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val colors = FieldColors.of(state.status, night)
        canvas.drawColor(colors.background)
        paint.color = colors.text

        val detail = if (twoLines) state.detail() else null
        val padding = width * 0.05f
        val usable = width - 2 * padding
        if (detail == null) {
            drawFitted(canvas, state.headline(), usable, height * 0.62f, height / 2f)
        } else {
            drawFitted(canvas, state.headline(), usable, height * 0.42f, height * 0.36f)
            drawFitted(canvas, detail, usable, height * 0.30f, height * 0.76f)
        }
        return bitmap
    }

    /** Texto centrado en [centerY], lo más grande posible sin pasar de [maxWidth] ni de [maxHeight]. */
    private fun drawFitted(
        canvas: Canvas,
        text: String,
        maxWidth: Float,
        maxHeight: Float,
        centerY: Float,
    ) {
        paint.textSize = maxHeight
        val measured = paint.measureText(text)
        if (measured > maxWidth) paint.textSize = maxHeight * maxWidth / measured
        val metrics = paint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2
        canvas.drawText(text, canvas.width / 2f, baseline, paint)
    }
}

/** Colores del campo según el estado, de día y de noche. */
data class FieldColors(
    val background: Int,
    val text: Int,
) {
    companion object {
        private val WHITE = rgb(0xFFFFFF)
        private val BLACK = rgb(0x000000)

        fun of(
            status: Status,
            night: Boolean,
        ): FieldColors =
            when (status) {
                Status.OK -> FieldColors(rgb(if (night) 0x0A6A0A else 0x0B810B), WHITE)
                Status.NEAR -> FieldColors(rgb(if (night) 0xC79A0E else 0xF2C318), BLACK)
                Status.OVER -> FieldColors(rgb(if (night) 0x9E0C39 else 0xC8102E), WHITE)
                Status.DESCENT -> FieldColors(rgb(if (night) 0x3C3C3C else 0x8A8A8A), WHITE)
                Status.NO_DATA -> if (night) FieldColors(BLACK, rgb(0xA8A8A8)) else FieldColors(WHITE, rgb(0x565656))
            }

        private fun rgb(value: Int): Int = value or (0xFF shl 24)
    }
}
