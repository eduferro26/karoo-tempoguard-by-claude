package io.github.eduferro26.tempoguard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.min
import kotlin.math.pow

/** Colores del estilo Cuadro de karoo-screens, de día y de noche. */
private class GaugeTheme(
    /** Color de los huecos entre recuadros. */
    val gap: Int,
    val background: Int,
    val ink: Int,
    val muted: Int,
    /** Barra apagada. */
    val off: Int,
    /** Barra encendida cuando el aviso de esa métrica está apagado. */
    val idle: Int,
    val green: Int,
    val yellow: Int,
    val red: Int,
    val zones: List<Int>,
) {
    fun zone(index: Int): Int = zones[index.coerceIn(zones.indices)]

    companion object {
        val DAY =
            GaugeTheme(
                gap = rgb(0xDDDDDD),
                background = rgb(0xFFFFFF),
                ink = rgb(0x0B0B0B),
                muted = rgb(0x4A4A4A),
                off = rgb(0xDADDE0),
                idle = rgb(0x8E959B),
                green = rgb(0x0B810B),
                yellow = rgb(0xCAA315),
                red = rgb(0xB10E40),
                zones = listOf(0x0B816B, 0x0B810B, 0xCAA315, 0xCA6A15, 0xB10E40, 0x5731A4, 0x484154).map(::rgb),
            )
        val NIGHT =
            GaugeTheme(
                gap = rgb(0x484848),
                background = rgb(0x000000),
                ink = rgb(0xFFFFFF),
                muted = rgb(0xB4B4B4),
                off = rgb(0x2C2F33),
                idle = rgb(0x7C838A),
                green = rgb(0x2FAE2F),
                yellow = rgb(0xE8BE2A),
                red = rgb(0xFF3B63),
                zones = listOf(0x12B596, 0x2FAE2F, 0xE8BE2A, 0xF08A2C, 0xFF3B63, 0x8F68F5, 0xA79DBB).map(::rgb),
            )

        private fun rgb(value: Int): Int = value or (0xFF shl 24)
    }
}

/**
 * Dibuja la pantalla con el estilo Cuadro: cada métrica con 28 barras que se encienden según el % del
 * límite. Medidas de la maqueta de karoo-screens (maquetas/tempoguard-cuadro.html), en píxeles del
 * Karoo 3 (480 × 641); en otro tamaño se escala. Las dos franjas grandes miden lo mismo que en Franjas,
 * así que la zona que se toca (layout/field.xml) sirve para las dos.
 */
class GaugePainter(
    private val context: Context,
) {
    private val fill = Paint()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = context.resources.getFont(R.font.cuadro) }

    fun render(
        state: GuardState,
        night: Boolean,
        width: Int,
        height: Int,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val scale = min(width / GuardPainter.REF_WIDTH, height / GuardPainter.REF_HEIGHT)
        canvas.scale(scale, scale)
        Frame(canvas, state, if (night) GaugeTheme.NIGHT else GaugeTheme.DAY).draw()
        return bitmap
    }

    private inner class Frame(
        private val canvas: Canvas,
        private val state: GuardState,
        private val theme: GaugeTheme,
    ) {
        private val profile = state.profile

        fun draw() {
            canvas.drawColor(theme.gap)
            val alertsOn = state.alertsOn
            val primaryMetric = state.primary?.metric ?: Metric.POWER
            val otherMetric = if (primaryMetric == Metric.POWER) Metric.HEART_RATE else Metric.POWER
            val watching = alertsOn && state.watched
            big(0f, state.primary, primaryMetric, state.terrain.label, rightOn = true, active = alertsOn)
            big(200f, state.secondary, otherMetric, if (watching) "AVISO ON" else "AVISO OFF", rightOn = watching, active = watching)

            val grade = state.grade?.let { Units.decimal(it) }
            cell(0f, 400f, 115f, string(R.string.screen_grade), "%", grade)
            if (alertsOn) {
                val left = state.climbElevationLeft
                val distance = state.climbDistanceLeft?.takeIf { left != null }
                cell(
                    RIGHT_CELL,
                    400f,
                    115f,
                    string(R.string.screen_climb_left),
                    Units.elevationUnit(profile),
                    left?.let { Units.elevation(it, profile) },
                    side = distance?.let { Units.distanceUnit(profile) to Units.distance(it, profile) },
                )
            } else {
                cell(RIGHT_CELL, 400f, 115f, string(R.string.screen_ascent), Units.elevationUnit(profile), state.ascent?.let { Units.elevation(it, profile) })
            }
            cell(
                0f,
                520f,
                121f,
                string(R.string.screen_cadence),
                "rpm",
                state.cadence?.toString(),
                side = string(R.string.gauge_average) to (state.averageCadence?.toString() ?: Units.NO_VALUE),
            )
            if (alertsOn) {
                cell(
                    RIGHT_CELL,
                    520f,
                    121f,
                    string(R.string.screen_red),
                    "s",
                    state.redSeconds.toString(),
                    side = string(R.string.gauge_total) to Units.duration(state.totalRedSeconds),
                    color = if (state.redSeconds > 0) theme.red else theme.ink,
                )
            } else {
                cell(RIGHT_CELL, 520f, 121f, string(R.string.screen_vam), Units.elevationUnit(profile) + "/h", state.vam?.let { Units.elevation(it, profile) })
            }
        }

        /**
         * Franja grande. Con avisos, las barras miden el % del límite y la línea marca el 100 %, siempre
         * tras la barra 20. Con «Monitorear» apagado, las barras van por las zonas del perfil y en el sitio
         * del límite sale la media.
         */
        private fun big(
            y: Float,
            reading: Reading?,
            metric: Metric,
            right: String,
            rightOn: Boolean,
            active: Boolean,
        ) {
            rect(0f, y, REF_WIDTH, 195f, theme.background)
            val power = metric == Metric.POWER
            val value = reading?.value
            val limit = reading?.limit
            val lineX = BAR_LEFT + LINE_BAR * (BAR_WIDTH + BAR_GAP) - 2f
            if (state.alertsOn) {
                limitBars(y, value, limit, power, active)
                if (limit != null) {
                    rect(lineX - 1.5f, y + 66f, 3f, 121f, theme.ink)
                    write("${string(R.string.gauge_limit)} $limit", lineX - 9f, y + 88f, 29f, theme.ink, Paint.Align.RIGHT)
                }
            } else {
                zoneBars(y, value, power)
                val average = if (power) state.averagePower else state.averageHeartRate
                write("${string(R.string.gauge_average)} ${average ?: Units.NO_VALUE}", lineX - 9f, y + 88f, 29f, theme.ink, Paint.Align.RIGHT)
            }
            val name = if (power) string(R.string.gauge_power) else string(R.string.watch_name_heart_rate)
            write(name, 18f, y + 30f, 27f, theme.muted)
            write(metric.unit, 18f + measure(name, 27f) + 10f, y + 30f, 27f, theme.muted)
            write(right, REF_WIDTH - 18f, y + 30f, 27f, if (rightOn) theme.ink else theme.muted, Paint.Align.RIGHT)
            val number = value?.toString() ?: Units.NO_VALUE
            val over = active && reading?.status == Status.OVER
            write(number, 13f, y + 139f, fit(number, 205f, 146f), if (over) theme.red else theme.ink)
        }

        /** Barras por el % del límite: verde, amarillo desde «Amarillo desde» y rojo pasado el 100 %. */
        private fun limitBars(
            y: Float,
            value: Int?,
            limit: Int?,
            power: Boolean,
            active: Boolean,
        ) {
            val low = if (power) 50f else 65f
            val high = if (power) 120f else 114f
            val percent = if (value != null && limit != null && limit > 0) value * 100f / limit else null
            repeat(BARS) { i ->
                val from = if (i < LINE_BAR) low + i * (100f - low) / LINE_BAR else 100f + (i - LINE_BAR) * (high - 100f) / (BARS - LINE_BAR)
                val color =
                    when {
                        percent == null || percent <= from -> theme.off
                        !active -> theme.idle
                        i >= LINE_BAR -> theme.red
                        from >= state.warningPercent - 1e-3f -> theme.yellow
                        else -> theme.green
                    }
                bar(y, i, color)
            }
        }

        /** Barras por las zonas del perfil, como Cuadro en karoo-screens. Sin zonas, todas apagadas. */
        private fun zoneBars(
            y: Float,
            value: Int?,
            power: Boolean,
        ) {
            val zones = if (power) profile.powerZones else profile.heartRateZones
            if (zones.size < 2 || value == null) {
                repeat(BARS) { bar(y, it, theme.off) }
                return
            }
            // La escala acaba una zona más allá de la última; el pulso empieza a la misma distancia por debajo de Z2.
            val top = zones.last() * 2f - zones[zones.size - 2]
            val bottom = if (power) 0f else 2f * zones[1] - top
            val step = (top - bottom) / BARS
            repeat(BARS) { i ->
                val from = bottom + i * step
                val color = if (value > from) theme.zone(zoneOf(min(value.toFloat(), from + step / 2).toInt(), zones) ?: 0) else theme.off
                bar(y, i, color)
            }
        }

        private fun bar(
            y: Float,
            index: Int,
            color: Int,
        ) {
            val height = 12f + 134f * (index / (BARS - 1f)).pow(2.4f)
            rect(BAR_LEFT + index * (BAR_WIDTH + BAR_GAP), y + 187f - height, BAR_WIDTH, height, color)
        }

        private fun cell(
            x: Float,
            y: Float,
            height: Float,
            name: String,
            unit: String,
            value: String?,
            side: Pair<String, String>? = null,
            color: Int = theme.ink,
        ) {
            rect(x, y, CELL_WIDTH, height, theme.background)
            write(name, x + 18f, y + 31f, 27f, theme.muted)
            write(unit, x + 18f + measure(name, 27f) + 8f, y + 31f, 27f, theme.muted)
            var room = 207f
            side?.let { (sideLabel, sideValue) ->
                val size = fit(sideValue, 84f, 44f)
                room -= maxOf(measure(sideValue, size), measure(sideLabel, 25f)) + 12f
                write(sideLabel, x + 221f, y + 62f, 25f, theme.muted, Paint.Align.RIGHT)
                write(sideValue, x + 221f, y + 102f, size, theme.ink, Paint.Align.RIGHT)
            }
            val number = value ?: Units.NO_VALUE
            write(number, x + 14f, y + 102f, fit(number, room, 90f), color)
        }

        private fun rect(
            x: Float,
            y: Float,
            width: Float,
            height: Float,
            color: Int,
        ) {
            fill.color = color
            canvas.drawRect(x, y, x + width, y + height, fill)
        }

        private fun write(
            value: String,
            x: Float,
            baseline: Float,
            size: Float,
            color: Int,
            align: Paint.Align = Paint.Align.LEFT,
        ) {
            text.textAlign = align
            text.textSize = size
            text.color = color
            canvas.drawText(value, x, baseline, text)
        }

        private fun string(id: Int): String = context.getString(id)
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

    private companion object {
        const val REF_WIDTH = GuardPainter.REF_WIDTH
        const val BARS = 28

        /** La línea del límite va siempre tras esta barra, sea cual sea el terreno. */
        const val LINE_BAR = 20
        const val BAR_LEFT = 16f
        const val BAR_GAP = 4f
        const val BAR_WIDTH = (448f - (BARS - 1) * BAR_GAP) / BARS
        const val CELL_WIDTH = 237.5f
        const val RIGHT_CELL = 242.5f
    }
}
