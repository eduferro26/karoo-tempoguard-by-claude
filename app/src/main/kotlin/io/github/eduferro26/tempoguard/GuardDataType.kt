package io.github.eduferro26.tempoguard

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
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
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * La pantalla de datos, pensada para ocupar una página entera con el estilo Franjas de karoo-screens.
 *
 * El SDK no tiene evento de toque, así que la franja de la métrica vigilada lleva un PendingIntent de
 * Android: al tocarla, el Karoo lo entrega a [onWatchTap] (probado en un Karoo 3 el 25-12-2026).
 */
class GuardDataType(
    private val state: StateFlow<GuardState>,
    extension: String,
    private val onWatchTap: () -> Unit,
) : DataTypeImpl(extension, TYPE_ID) {
    override fun startView(
        context: Context,
        config: ViewConfig,
        emitter: ViewEmitter,
    ) {
        emitter.onNext(UpdateGraphicConfig(showHeader = false))

        val source = if (config.preview) MutableStateFlow(GuardState.PREVIEW) else state
        val tap = if (config.preview) null else TapTarget(context, onWatchTap)
        val (width, height) = config.viewSize
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope.launch {
            val painter = GuardPainter(context)
            var drawn: Pair<GuardState, Boolean>? = null
            var drawnAt = 0L
            // Se redibuja al llegar cada dato, pero no más de una vez por segundo: el SDK descarta el resto.
            source.collect {
                val wait = drawnAt + UPDATE_MS - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                val next = source.value to isNight(context)
                if (next != drawn) {
                    val views = RemoteViews(context.packageName, R.layout.field)
                    views.setImageViewBitmap(R.id.field, painter.render(next.first, next.second, width, height))
                    tap?.let { views.setOnClickPendingIntent(R.id.tap_watch, it.intent) }
                    emitter.updateView(views)
                    drawn = next
                    drawnAt = SystemClock.elapsedRealtime()
                }
            }
        }
        emitter.setCancellable {
            scope.cancel()
            tap?.release()
        }
    }

    private fun isNight(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    /** Recibe el toque de una vista. Cada vista tiene su acción, por si hay más de una en pantalla. */
    private class TapTarget(
        context: Context,
        onTap: () -> Unit,
    ) {
        private val app = context.applicationContext
        private val action = "${context.packageName}.TOQUE.${views.incrementAndGet()}"
        private val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context?,
                    intent: Intent?,
                ) = onTap()
            }

        val intent: PendingIntent

        init {
            ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            intent =
                PendingIntent.getBroadcast(
                    app,
                    action.hashCode(),
                    Intent(action).setPackage(app.packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
        }

        fun release() {
            runCatching { app.unregisterReceiver(receiver) }
        }

        private companion object {
            val views = AtomicInteger()
        }
    }

    companion object {
        const val TYPE_ID = "guard"

        /** El SDK descarta las actualizaciones a más de una por segundo (con 100 ms de margen). */
        const val UPDATE_MS = 1_000L
    }
}

/** Colores del estilo Franjas de karoo-screens (BandTheme), de día y de noche. */
data class GuardTheme(
    val background: Int,
    val ink: Int,
    val muted: Int,
    val line: Int,
    val off: Int,
    /** Número en rojo cuando se pasa del límite. */
    val over: Int,
    /** Borde de la barra activa; de noche evita que se pierda en el fondo. */
    val outline: Int?,
) {
    companion object {
        val DAY = GuardTheme(rgb(0xFFFFFF), rgb(0x0B0B0B), rgb(0x565656), rgb(0x9A9A9A), rgb(0xC4C4C4), rgb(0xB10E40), null)
        val NIGHT = GuardTheme(rgb(0x000000), rgb(0xF2F2F2), rgb(0xA8A8A8), rgb(0x5C5C5C), rgb(0x4A4A4A), rgb(0xFF526E), rgb(0xFFFFFF))
        val GREEN = rgb(0x0B810B)
        /** Etiqueta «3s», como en karoo-screens. */
        val ORANGE = rgb(0xCA6A15)

        /** Tramo de aviso de la barra: el amarillo de la zona 3, con el texto en negro para que se lea. */
        val YELLOW = rgb(0xCAA315)
        val BLACK = rgb(0x000000)
        val RED = rgb(0xB10E40)
        val WHITE = rgb(0xFFFFFF)

        /** Colores de zona de karoo-screens; en Z3 y Z4 el texto va en negro para que se lea. */
        private val ZONES = listOf(0x0B816B, 0x0B810B, 0xCAA315, 0xCA6A15, 0xB10E40, 0x5731A4, 0x484154).map(::rgb)
        private val DARK_TEXT_ZONES = setOf(2, 3)

        fun zoneColor(zone: Int): Int = ZONES[zone.coerceIn(ZONES.indices)]

        fun zoneTextColor(zone: Int): Int = rgb(if (zone in DARK_TEXT_ZONES) 0x000000 else 0xFFFFFF)

        fun rgb(value: Int): Int = value or (0xFF shl 24)
    }
}

/**
 * Dibuja la pantalla en un bitmap; separado de la vista para poder sacar capturas en los tests.
 * Medidas en píxeles del Karoo 3 (480 × 641), como en karoo-screens; en otro tamaño se escala.
 */
class GuardPainter(
    private val context: Context,
) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
    private val dots =
        Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(2f, 2f), 0f)
        }
    private val text =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = context.resources.getFont(R.font.franjas)
            // Cifras del mismo ancho, para que los números no bailen.
            fontFeatureSettings = "tnum"
        }

    fun render(
        state: GuardState,
        night: Boolean,
        width: Int,
        height: Int,
    ): Bitmap {
        // RGB_565 ocupa la mitad: la imagen viaja a la app del Karoo una vez por segundo.
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val scale = min(width / REF_WIDTH, height / REF_HEIGHT)
        canvas.scale(scale, scale)
        Frame(canvas, state, if (night) GuardTheme.NIGHT else GuardTheme.DAY).draw()
        return bitmap
    }

    private inner class Frame(
        private val canvas: Canvas,
        private val state: GuardState,
        private val theme: GuardTheme,
    ) {
        private var top = 0f

        fun draw() {
            canvas.drawColor(theme.background)
            dots.color = theme.line
            val alertsOn = state.alertsOn
            val primaryMetric = state.primary?.metric ?: Metric.POWER
            val otherMetric = if (primaryMetric == Metric.POWER) Metric.HEART_RATE else Metric.POWER
            big(
                reading = state.primary,
                metric = primaryMetric,
                sideLabel = context.getString(R.string.screen_terrain),
                sideValue = state.terrain.label,
                sideColor = theme.ink,
                active = alertsOn,
            )
            next(BIG_HEIGHT)
            val watching = alertsOn && state.watched
            big(
                reading = state.secondary,
                metric = otherMetric,
                sideLabel = context.getString(R.string.screen_alert),
                sideValue = if (watching) "ON" else "OFF",
                sideColor = if (watching) theme.ink else theme.muted,
                active = watching,
            )
            next(BIG_HEIGHT)
            cell(context.getString(R.string.screen_grade), state.grade?.let { decimal(it) }, "%", LEFT)
            if (alertsOn) {
                // Sin subida de ClimbER no hay cima: «--» y sin dato al lado.
                val left = state.climbElevationLeft
                cell(
                    context.getString(R.string.screen_climb_left),
                    left?.let { elevation(it) },
                    elevationUnit(),
                    RIGHT,
                    side = state.climbDistanceLeft?.takeIf { left != null }?.let { distanceUnit() to distance(it) },
                    end = REF_WIDTH - MARGIN,
                )
            } else {
                cell(context.getString(R.string.screen_ascent), state.ascent?.let { elevation(it) }, elevationUnit(), RIGHT)
            }
            next(PAIR_HEIGHT)
            cell(
                context.getString(R.string.screen_cadence),
                state.cadence?.toString(),
                "rpm",
                LEFT,
                side = context.getString(R.string.screen_average) to (state.averageCadence?.toString() ?: NO_VALUE),
                end = REF_WIDTH / 2 - 22f,
            )
            if (alertsOn) {
                cell(
                    context.getString(R.string.screen_red),
                    state.redSeconds.toString(),
                    "s",
                    RIGHT,
                    side = context.getString(R.string.screen_total) to duration(state.totalRedSeconds),
                    end = REF_WIDTH - MARGIN,
                    color = if (state.redSeconds > 0) theme.over else theme.ink,
                )
            } else {
                cell(context.getString(R.string.screen_vam), state.vam?.let { elevation(it) }, elevationUnit() + "/h", RIGHT)
            }
        }

        private fun elevation(meters: Int): String =
            (if (state.profile.imperialElevation) (meters * FEET_PER_METER).roundToInt() else meters).toString()

        private fun elevationUnit(): String = if (state.profile.imperialElevation) "ft" else "m"

        /** Distancia en km o millas, con un decimal: «1,8». */
        private fun distance(meters: Int): String = decimal(meters / if (state.profile.imperialDistance) METERS_PER_MILE else 1000.0)

        private fun distanceUnit(): String = if (state.profile.imperialDistance) "MI" else "KM"

        private fun next(height: Float) {
            top += height
            canvas.drawLine(MARGIN, top, REF_WIDTH - MARGIN, top, dots)
        }

        /**
         * Franja grande: número en el centro y un dato a la derecha. Con avisos, el límite a la izquierda y
         * la barra de estado; con el interruptor general apagado, la media y las zonas del perfil.
         */
        private fun big(
            reading: Reading?,
            metric: Metric,
            sideLabel: String,
            sideValue: String,
            sideColor: Int,
            active: Boolean,
        ) {
            val right = REF_WIDTH - MARGIN
            val alertsOn = state.alertsOn
            val average = if (metric == Metric.POWER) state.averagePower else state.averageHeartRate
            label(context.getString(if (alertsOn) R.string.screen_limit else R.string.screen_average), MARGIN, 32f)
            write((if (alertsOn) reading?.limit else average)?.toString() ?: NO_VALUE, MARGIN, 78f, 52f)
            label(sideLabel, right, 32f, Paint.Align.RIGHT)
            write(sideValue, right, 78f, 44f, Paint.Align.RIGHT, sideColor)

            // Encima del número, la unidad; la potencia es la media de 3 s, como en karoo-screens.
            val unit = if (metric == Metric.POWER) " W" else metric.unit
            val prefix = if (metric == Metric.POWER) "3s" else ""
            val left = REF_WIDTH / 2 - (measure(prefix, LABEL) + measure(unit, LABEL)) / 2
            write(prefix, left, 32f, LABEL, color = GuardTheme.ORANGE)
            label(unit, left + measure(prefix, LABEL), 32f)

            val number = reading?.value?.toString() ?: NO_VALUE
            val over = active && reading?.status == Status.OVER
            write(number, REF_WIDTH / 2, 134f, fit(number, REF_WIDTH - 2 * 132f, 120f), Paint.Align.CENTER, if (over) theme.over else theme.ink)
            if (alertsOn) {
                bar(reading, active)
            } else {
                ladder(reading?.value, if (metric == Metric.POWER) state.profile.powerZones else state.profile.heartRateZones)
            }
        }

        /** Escalera de zonas, como en karoo-screens: la zona activa crece y lleva su nombre y el triángulo. */
        private fun ladder(
            value: Int?,
            limits: List<Int>,
        ) {
            val y = 140f
            if (limits.isEmpty()) {
                bar(null, false)
                return
            }
            val active = value?.let { zoneOf(it, limits) }
            val big = if (active == null) 0f else if (limits.size > 5) 96f else 118f
            val others = if (active == null) limits.size else (limits.size - 1).coerceAtLeast(1)
            val small = (REF_WIDTH - 2 * MARGIN - big - GAP * (limits.size - 1)) / others
            var x = MARGIN
            limits.indices.forEach { zone ->
                if (zone != active || value == null) {
                    slanted(x, y + 11f, small, SEGMENT, GuardTheme.zoneColor(zone))
                    x += small + GAP
                    return@forEach
                }
                val shape = slanted(x, y, big, 44f, GuardTheme.zoneColor(zone))
                theme.outline?.let {
                    outline.color = it
                    canvas.drawPath(shape, outline)
                }
                text.textSkewX = -0.25f
                write("Z${zone + 1}", x + big / 2, y + 36f, 38f, Paint.Align.CENTER, GuardTheme.zoneTextColor(zone))
                text.textSkewX = 0f
                pointer(x + big * zoneProgress(value, limits), y + 47f)
                x += big + GAP
            }
        }

        /** Verde hasta el amarillo, naranja hasta el límite y rojo por encima; el tramo activo crece con el %. */
        private fun bar(
            reading: Reading?,
            active: Boolean,
        ) {
            val y = 140f
            val value = reading?.value
            val limit = reading?.limit
            val segment =
                when (reading?.status) {
                    Status.OK -> 0
                    Status.NEAR -> 1
                    Status.OVER -> 2
                    else -> null
                }
            val colors = listOf(GuardTheme.GREEN, GuardTheme.YELLOW, GuardTheme.RED)
            val big = 118f
            val small = (REF_WIDTH - 2 * MARGIN - big - 2 * GAP) / 2
            val idle = (REF_WIDTH - 2 * MARGIN - 2 * GAP) / 3
            var x = MARGIN
            colors.forEachIndexed { index, color ->
                val shown = if (active) color else theme.off
                if (segment == null || value == null || limit == null) {
                    slanted(x, y + 11f, idle, SEGMENT, theme.off)
                    x += idle + GAP
                    return@forEachIndexed
                }
                if (index != segment) {
                    slanted(x, y + 11f, small, SEGMENT, shown)
                    x += small + GAP
                    return@forEachIndexed
                }
                val shape = slanted(x, y, big, 44f, shown)
                if (active) {
                    theme.outline?.let {
                        outline.color = it
                        canvas.drawPath(shape, outline)
                    }
                }
                val percent = (value * 100.0 / limit).roundToInt()
                write("$percent %", x + big / 2, y + 36f, 36f, Paint.Align.CENTER, if (!active) theme.ink else if (index == 1) GuardTheme.BLACK else GuardTheme.WHITE)
                pointer(x + big * progress(percent, index), y + 47f)
                x += big + GAP
            }
        }

        /** Dónde cae el % dentro de su tramo: 0-95, 95-100 y 100-130 (más allá, al final). */
        private fun progress(
            percent: Int,
            segment: Int,
        ): Float {
            val warning = state.warningPercent.toFloat()
            val (from, to) =
                when (segment) {
                    0 -> 0f to warning
                    1 -> warning to 100f
                    else -> 100f to 130f
                }
            return ((percent - from) / (to - from)).coerceIn(0f, 1f)
        }

        /** Celda de dato; [side] es el dato secundario apilado a la derecha, como «136 MEDIA» en karoo-screens. */
        private fun cell(
            name: String,
            value: String?,
            unit: String,
            left: Float,
            side: Pair<String, String>? = null,
            end: Float = REF_WIDTH - MARGIN,
            color: Int = theme.ink,
        ) {
            label(name, left, 32f)
            var room = end - left
            side?.let { (sideLabel, sideValue) ->
                val size = fit(sideValue, 90f, 42f)
                label(sideLabel, end, 56f, Paint.Align.RIGHT)
                write(sideValue, end, 95f, size, Paint.Align.RIGHT)
                room -= maxOf(measure(sideValue, size), measure(sideLabel, LABEL)) + 12f
            }
            val number = value ?: NO_VALUE
            val size = fit(number, room - measure(unit, LABEL) - 7f, 74f)
            write(number, left - 3f, 95f, size, color = color)
            label(unit, left - 3f + measure(number, size) + 5f, 95f)
        }

        private fun pointer(
            x: Float,
            y: Float,
        ) {
            fill.color = theme.ink
            val shape = Path()
            shape.moveTo(x, top + y)
            shape.lineTo(x + 9f, top + y + 11f)
            shape.lineTo(x - 9f, top + y + 11f)
            shape.close()
            canvas.drawPath(shape, fill)
        }

        private fun slanted(
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            color: Int,
        ): Path {
            val lean = height * SLANT / 2
            val shape = Path()
            shape.moveTo(x + lean, top + y)
            shape.lineTo(x + width + lean, top + y)
            shape.lineTo(x + width - lean, top + y + height)
            shape.lineTo(x - lean, top + y + height)
            shape.close()
            fill.color = color
            canvas.drawPath(shape, fill)
            return shape
        }

        private fun label(
            value: String,
            x: Float,
            baseline: Float,
            align: Paint.Align = Paint.Align.LEFT,
        ) = write(value, x, baseline, LABEL, align, theme.muted)

        private fun write(
            value: String,
            x: Float,
            baseline: Float,
            size: Float,
            align: Paint.Align = Paint.Align.LEFT,
            color: Int = theme.ink,
        ) {
            text.textAlign = align
            text.textSize = size
            text.color = color
            canvas.drawText(value, x, top + baseline, text)
        }
    }

    private fun measure(
        value: String,
        size: Float,
    ): Float {
        text.textSize = size
        return text.measureText(value)
    }

    private fun fit(
        value: String,
        room: Float,
        maxSize: Float,
    ): Float = min(maxSize, room * 100f / measure(value, 100f))

    companion object {
        const val REF_WIDTH = 480f
        const val REF_HEIGHT = 641f

        /** Altura de cada franja; la zona que se toca (layout/field.xml) usa las mismas proporciones. */
        const val BIG_HEIGHT = 200f
        const val PAIR_HEIGHT = 120f

        private const val MARGIN = 18f
        private const val LABEL = 27f
        private const val SEGMENT = 22f
        private const val SLANT = 0.249f
        private const val GAP = 5f
        private const val LEFT = MARGIN
        private const val RIGHT = REF_WIDTH / 2 + 24f
        private const val NO_VALUE = "--"
        private const val FEET_PER_METER = 3.28084
        private const val METERS_PER_MILE = 1609.344

        private fun decimal(value: Double) = String.format(Locale.forLanguageTag("es"), "%.1f", value)

        /** «3:42», o «1:03:42» pasada la hora. */
        fun duration(seconds: Int): String {
            val h = seconds / 3600
            val m = seconds % 3600 / 60
            val s = seconds % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }
    }
}
