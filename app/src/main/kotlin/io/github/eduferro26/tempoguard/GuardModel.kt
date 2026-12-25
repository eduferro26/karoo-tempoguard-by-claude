package io.github.eduferro26.tempoguard

import kotlin.math.roundToInt

// Lógica pura, sin Android: terreno, límites, colores y cuándo avisar. Los tiempos van en
// milisegundos de un reloj que solo avanza.

enum class Terrain(val label: String, val phrase: String) {
    FLAT("LLANO", "en llano"),
    CLIMB("SUBIDA", "en subida"),
    DESCENT("BAJADA", "en bajada"),
}

enum class Metric(val unit: String) {
    POWER("W"),
    HEART_RATE("ppm"),
}

/** Qué hace la métrica que no es la principal; se muestra siempre. */
enum class Secondary {
    /** Vigilada: si pasa su límite, también pone el campo en rojo y avisa. */
    SAFETY,

    /** Solo se muestra, en gris. */
    OFF,
}

/** De menos a más grave; el campo toma el color del peor. */
enum class Status {
    NO_DATA,
    DESCENT,
    OK,
    NEAR,
    OVER,
}

data class GuardConfig(
    /** Interruptor general: apagado no avisa nunca y la pantalla pasa a mostrar zonas. Manda sobre todo. */
    val alertsOn: Boolean = true,
    val primary: Metric = Metric.POWER,
    val secondary: Secondary = Secondary.SAFETY,
    /** Pendiente (%) a partir de la que se entra en subida. */
    val climbEnterGrade: Double = 3.5,
    /** Pendiente (%) por debajo de la que se sale de la subida. */
    val climbExitGrade: Double = 2.5,
    /** Pendiente (%) a partir de la que se considera bajada. */
    val descentGrade: Double = -3.0,
    /** Segundos que tiene que mantenerse la pendiente para cambiar de terreno. */
    val terrainSeconds: Int = 25,
    /** Ventana de la media móvil de la pendiente. */
    val smoothingSeconds: Int = 10,
    val flatPowerPercent: Int = 76,
    val climbPowerPercent: Int = 82,
    val flatHeartRatePercent: Int = 80,
    val climbHeartRatePercent: Int = 86,
    /** Tolerancia de repecho: en subida se puede pasar del límite hasta este % ... */
    val burstPercent: Int = 5,
    /** ... durante estos segundos seguidos, en amarillo. 0 la desactiva. */
    val burstSeconds: Int = 30,
    /** Amarillo a partir de este % del límite. */
    val warningPercent: Int = 95,
    /** Segundos seguidos en rojo antes de avisar. */
    val alertDelaySeconds: Int = 15,
    val sound: Boolean = true,
)

/** Datos del perfil del Karoo. 0 o vacío significa que no están configurados. */
data class Profile(
    val ftp: Int = 0,
    val maxHeartRate: Int = 0,
    /** Límite inferior de cada zona, como los da el Karoo. */
    val powerZones: List<Int> = emptyList(),
    val heartRateZones: List<Int> = emptyList(),
    /** Desnivel y VAM en pies en lugar de metros. */
    val imperialElevation: Boolean = false,
)

data class Reading(
    val metric: Metric,
    val value: Int?,
    val limit: Int?,
    val status: Status,
) {
    /** «212 / 215 W»; sin límite (en bajada), solo «212 W». */
    fun text(): String {
        val shown = value?.toString() ?: "--"
        return if (limit == null) "$shown ${metric.unit}" else "$shown / $limit ${metric.unit}"
    }
}

data class GuardState(
    val terrain: Terrain,
    val primary: Reading?,
    val secondary: Reading?,
    val status: Status,
    /** Si la secundaria se vigila (cuenta para el color y el aviso) o solo se muestra. */
    val watched: Boolean = true,
    /** Pendiente suavizada, en %. */
    val grade: Double? = null,
    /** Segundos de repecho que quedan; null si la tolerancia está apagada. */
    val burstLeft: Int? = null,
    /** Segundos seguidos en rojo ahora mismo. */
    val redSeconds: Int = 0,
    /** Segundos en rojo acumulados en la actividad que se graba. */
    val totalRedSeconds: Int = 0,
    val cadence: Int? = null,
    val averageCadence: Int? = null,
    /** Desde qué % del límite es amarillo; la barra de estado lo necesita para situar el valor. */
    val warningPercent: Int = 95,
    /** Interruptor general: apagado, la pantalla muestra zonas, medias, ascenso y VAM. */
    val alertsOn: Boolean = true,
    val averagePower: Int? = null,
    val averageHeartRate: Int? = null,
    /** Ascenso acumulado, en metros. */
    val ascent: Int? = null,
    /** VAM media de 30 s, en metros por hora. */
    val vam: Int? = null,
    val profile: Profile = Profile(),
) {
    /** Primera línea del campo: «212 / 215 W · SUBIDA». */
    fun headline(): String = "${primary?.text() ?: "Sin perfil"} · ${terrain.label}"

    /** Segunda línea del campo: la métrica secundaria, si la hay. */
    fun detail(): String? = secondary?.text()

    companion object {
        val EMPTY = GuardState(Terrain.FLAT, null, null, Status.NO_DATA)

        /** Lo que se ve al elegir el campo en el editor de páginas. */
        val PREVIEW =
            GuardState(
                terrain = Terrain.CLIMB,
                primary = Reading(Metric.POWER, 212, 215, Status.NEAR),
                secondary = Reading(Metric.HEART_RATE, 158, 168, Status.OK),
                status = Status.NEAR,
                grade = 5.8,
                burstLeft = 30,
                totalRedSeconds = 214,
                cadence = 88,
                averageCadence = 85,
            )
    }
}

data class Alert(
    val reading: Reading,
    val terrain: Terrain,
) {
    /** «Afloja: 224 W»: corto, porque el Karoo corta el título del aviso hacia los 17 caracteres. */
    fun title(): String = "Afloja: ${reading.value ?: "--"} ${reading.metric.unit}"

    /** «Límite 215 W en subida», para la segunda línea del aviso. */
    fun limitText(): String = "Límite ${reading.limit ?: "--"} ${reading.metric.unit} ${terrain.phrase}"
}

data class Evaluation(
    val state: GuardState,
    /** Aviso que hay que lanzar ahora; solo aparece una vez por cada racha en rojo. */
    val alert: Alert?,
)

class GuardModel(
    var config: GuardConfig = GuardConfig(),
) {
    var profile = Profile()

    /** Solo se avisa mientras se graba la actividad. */
    var recording = false

    var terrain = Terrain.FLAT
        private set

    private val grades = ArrayDeque<Sample>()
    private var pendingTerrain: Terrain? = null
    private var pendingSince = 0L
    private var power: Sample? = null
    private var heartRate: Sample? = null
    private var cadence: Sample? = null
    private var averageCadence: Sample? = null
    private var averagePower: Sample? = null
    private var averageHeartRate: Sample? = null
    private var ascent: Sample? = null
    private var vam: Sample? = null
    private var grade: Double? = null
    private var burstSince: Long? = null
    private var redSince: Long? = null
    private var alerted = false
    private var overSince: Long? = null
    private var totalRedMs = 0L
    private var lastEvaluation: Long? = null

    /** Al empezar una actividad nueva: el total en rojo vuelve a 0. */
    fun newRide() {
        totalRedMs = 0
    }

    /** Pendiente instantánea del Karoo, en %. */
    fun onGrade(
        time: Long,
        grade: Double,
    ) {
        grades.addLast(Sample(time, grade))
        while (grades.size > 1 && time - grades.first().time >= config.smoothingSeconds * 1000L) grades.removeFirst()
        val smoothed = grades.map { it.value }.average()
        this.grade = smoothed
        updateTerrain(time, smoothed)
    }

    /** Media de 3 s de potencia; null si el sensor no da dato. */
    fun onPower(
        time: Long,
        watts: Double?,
    ) {
        if (watts != null) power = Sample(time, watts)
    }

    fun onHeartRate(
        time: Long,
        bpm: Double?,
    ) {
        if (bpm != null) heartRate = Sample(time, bpm)
    }

    fun onCadence(
        time: Long,
        rpm: Double?,
    ) {
        if (rpm != null) cadence = Sample(time, rpm)
    }

    fun onAverageCadence(
        time: Long,
        rpm: Double?,
    ) {
        if (rpm != null) averageCadence = Sample(time, rpm)
    }

    fun onAveragePower(
        time: Long,
        watts: Double?,
    ) {
        if (watts != null) averagePower = Sample(time, watts)
    }

    fun onAverageHeartRate(
        time: Long,
        bpm: Double?,
    ) {
        if (bpm != null) averageHeartRate = Sample(time, bpm)
    }

    /** Ascenso acumulado, en metros. */
    fun onAscent(
        time: Long,
        meters: Double?,
    ) {
        if (meters != null) ascent = Sample(time, meters)
    }

    /** VAM de 30 s, en metros por hora. */
    fun onVam(
        time: Long,
        metersPerHour: Double?,
    ) {
        if (metersPerHour != null) vam = Sample(time, metersPerHour)
    }

    private fun updateTerrain(
        time: Long,
        grade: Double,
    ) {
        val target =
            when {
                grade <= config.descentGrade -> Terrain.DESCENT
                grade >= config.climbEnterGrade -> Terrain.CLIMB
                // Histéresis: una vez en subida, se sigue en ella hasta bajar del umbral de salida.
                terrain == Terrain.CLIMB && grade >= config.climbExitGrade -> Terrain.CLIMB
                else -> Terrain.FLAT
            }
        if (target == terrain) {
            pendingTerrain = null
            return
        }
        if (target != pendingTerrain) {
            pendingTerrain = target
            pendingSince = time
        }
        if (time - pendingSince >= config.terrainSeconds * 1000L) {
            terrain = target
            pendingTerrain = null
        }
    }

    fun evaluate(time: Long): Evaluation {
        // Sin potenciómetro (o sin FTP en el perfil) se pasa solo al pulso.
        val usePower = config.primary == Metric.POWER && profile.ftp > 0 && power.isFresh(time)
        val primaryMetric = if (usePower) Metric.POWER else Metric.HEART_RATE
        val secondaryMetric = if (usePower) Metric.HEART_RATE else Metric.POWER

        val primary = reading(primaryMetric, time, tolerant = true)
        if (primary?.status != Status.OVER && primary?.status != Status.NEAR) burstSince = null
        // La secundaria se muestra siempre; solo cuenta para el color y el aviso si se vigila.
        val watched = config.secondary == Secondary.SAFETY
        val secondary = reading(secondaryMetric, time, tolerant = false)?.takeIf { it.value != null }

        val status =
            when {
                terrain == Terrain.DESCENT -> Status.DESCENT
                watched && secondary?.status == Status.OVER -> Status.OVER
                else -> primary?.status ?: Status.NO_DATA
            }
        countRed(time, status)
        val state =
            GuardState(
                terrain = terrain,
                primary = primary,
                secondary = secondary,
                status = status,
                watched = watched,
                grade = grade,
                burstLeft = burstLeft(time),
                redSeconds = overSince?.let { ((time - it) / 1000).toInt() } ?: 0,
                totalRedSeconds = (totalRedMs / 1000).toInt(),
                cadence = cadence?.takeIf { it.isFresh(time) }?.value?.roundToInt(),
                averageCadence = averageCadence?.value?.roundToInt(),
                warningPercent = config.warningPercent,
                alertsOn = config.alertsOn,
                averagePower = averagePower?.value?.roundToInt(),
                averageHeartRate = averageHeartRate?.value?.roundToInt(),
                ascent = ascent?.value?.roundToInt(),
                vam = vam?.takeIf { it.isFresh(time) }?.value?.roundToInt(),
                profile = profile,
            )
        return Evaluation(state, checkAlert(time, state))
    }

    /** Racha actual en rojo y total de la actividad (este, solo mientras se graba). */
    private fun countRed(
        time: Long,
        status: Status,
    ) {
        val over = status == Status.OVER
        if (!over) overSince = null else if (overSince == null) overSince = time
        val previous = lastEvaluation
        // Un hueco largo sin datos no cuenta entero: como mucho lo que tarda un dato en darse por perdido.
        if (over && recording && previous != null) totalRedMs += (time - previous).coerceIn(0, STALE_MS)
        lastEvaluation = time
    }

    /** Lo que queda de la tolerancia de repecho; entera mientras no se esté gastando. */
    private fun burstLeft(time: Long): Int? {
        if (config.burstPercent <= 0 || config.burstSeconds <= 0) return null
        val used = burstSince?.let { ((time - it) / 1000).toInt() } ?: 0
        return (config.burstSeconds - used).coerceAtLeast(0)
    }

    private fun checkAlert(
        time: Long,
        state: GuardState,
    ): Alert? {
        // Interruptor general apagado: nunca avisa.
        if (!config.alertsOn) {
            redSince = null
            alerted = false
            return null
        }
        if (state.status != Status.OVER) {
            redSince = null
            alerted = false
            return null
        }
        if (!recording) {
            redSince = null
            return null
        }
        val since = redSince ?: time.also { redSince = it }
        if (alerted || time - since < config.alertDelaySeconds * 1000L) return null
        alerted = true
        val culprit = state.primary?.takeIf { it.status == Status.OVER } ?: state.secondary?.takeIf { state.watched } ?: return null
        return Alert(culprit, state.terrain)
    }

    private fun reading(
        metric: Metric,
        time: Long,
        tolerant: Boolean,
    ): Reading? {
        val limit = limit(metric) ?: return null
        val sample = if (metric == Metric.POWER) power else heartRate
        val value = sample?.takeIf { it.isFresh(time) }?.value?.roundToInt()
        val status =
            when {
                terrain == Terrain.DESCENT -> Status.DESCENT
                value == null -> Status.NO_DATA
                tolerant -> classifyWithBurst(value, limit, time)
                else -> classify(value, limit)
            }
        return Reading(metric, value, if (terrain == Terrain.DESCENT) null else limit, status)
    }

    /** Límite del terreno actual; null si el perfil no tiene el dato. */
    fun limit(metric: Metric): Int? {
        val climb = terrain == Terrain.CLIMB
        return when (metric) {
            Metric.POWER -> percentOf(profile.ftp, if (climb) config.climbPowerPercent else config.flatPowerPercent)
            Metric.HEART_RATE -> percentOf(profile.maxHeartRate, if (climb) config.climbHeartRatePercent else config.flatHeartRatePercent)
        }
    }

    private fun classify(
        value: Int,
        limit: Int,
    ): Status =
        when {
            value > limit -> Status.OVER
            value >= limit * config.warningPercent / 100.0 -> Status.NEAR
            else -> Status.OK
        }

    /** Como [classify], pero en subida deja pasar un repecho corto en amarillo. */
    private fun classifyWithBurst(
        value: Int,
        limit: Int,
        time: Long,
    ): Status {
        val plain = classify(value, limit)
        if (plain != Status.OVER || terrain != Terrain.CLIMB || config.burstPercent <= 0 || config.burstSeconds <= 0) {
            burstSince = null
            return plain
        }
        val since = burstSince ?: time.also { burstSince = it }
        val withinBand = value <= limit * (100 + config.burstPercent) / 100.0
        return if (withinBand && time - since < config.burstSeconds * 1000L) Status.NEAR else Status.OVER
    }

    private fun Sample?.isFresh(time: Long) = this != null && time - this.time <= STALE_MS

    private data class Sample(
        val time: Long,
        val value: Double,
    )

    companion object {
        /** Un dato más viejo que esto cuenta como perdido (sensor desconectado). */
        const val STALE_MS = 5_000L
    }
}

/** El % de una referencia del perfil, redondeado; null si el perfil no la tiene. */
fun percentOf(
    reference: Int,
    percent: Int,
): Int? = if (reference > 0) (reference * percent / 100.0).roundToInt() else null

/** Zona (desde 0) según los límites inferiores del perfil, o null si no hay zonas. Igual que en karoo-screens. */
fun zoneOf(
    value: Int,
    lowerLimits: List<Int>,
): Int? {
    if (lowerLimits.isEmpty()) return null
    return lowerLimits.indexOfLast { value >= it }.coerceAtLeast(0)
}

/** Posición dentro de la zona, de 0 a 1. La última no tiene límite superior: se le da el ancho de la anterior. */
fun zoneProgress(
    value: Int,
    lowerLimits: List<Int>,
): Float {
    val zone = zoneOf(value, lowerLimits) ?: return 0f
    val low = lowerLimits[zone]
    val width = if (zone < lowerLimits.lastIndex) lowerLimits[zone + 1] - low else low - (lowerLimits.getOrNull(zone - 1) ?: 0)
    return if (width <= 0) 0f else ((value - low).toFloat() / width).coerceIn(0f, 1f)
}
