package io.github.eduferro26.tempoguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** El modelo con los datos del usuario: FTP 262 W y FC máx. 195 ppm. */
class GuardModelTest {
    private val model = GuardModel().apply { profile = Profile(ftp = 262, maxHeartRate = 195) }
    private var time = 0L

    /** Avanza segundo a segundo con la misma pendiente, potencia y pulso. Devuelve el último estado y el primer aviso del tramo. */
    private fun ride(
        seconds: Int,
        grade: Double = 0.0,
        watts: Double? = 150.0,
        bpm: Double? = 130.0,
    ): Evaluation {
        var last: Evaluation? = null
        var alert: Alert? = null
        repeat(seconds) {
            time += 1_000
            model.onGrade(time, grade)
            model.onPower(time, watts)
            model.onHeartRate(time, bpm)
            last = model.evaluate(time)
            alert = alert ?: last?.alert
        }
        return last!!.copy(alert = alert)
    }

    /** Pasa a subida y descarta los avisos de mientras tanto. */
    private fun climb() {
        ride(60, grade = 6.0)
        assertEquals(Terrain.CLIMB, model.terrain)
    }

    @Test
    fun `limites por defecto con el perfil del usuario`() {
        assertEquals(199, model.limit(Metric.POWER))
        assertEquals(156, model.limit(Metric.HEART_RATE))
        climb()
        assertEquals(215, model.limit(Metric.POWER))
        assertEquals(168, model.limit(Metric.HEART_RATE))
    }

    @Test
    fun `entra en subida solo tras mantener la pendiente`() {
        // Hacen falta 25 s seguidos por encima de 3,5 %.
        ride(20, grade = 4.0)
        assertEquals(Terrain.FLAT, model.terrain)
        ride(15, grade = 4.0)
        assertEquals(Terrain.CLIMB, model.terrain)
    }

    @Test
    fun `un repecho corto no cambia el terreno`() {
        ride(15, grade = 8.0)
        ride(30, grade = 0.0)
        assertEquals(Terrain.FLAT, model.terrain)
    }

    @Test
    fun `histeresis entre la entrada y la salida de la subida`() {
        climb()
        // 3 % no basta para entrar desde el llano, pero tampoco saca de la subida.
        ride(120, grade = 3.0)
        assertEquals(Terrain.CLIMB, model.terrain)
        ride(40, grade = 2.0)
        assertEquals(Terrain.FLAT, model.terrain)
        ride(120, grade = 3.0)
        assertEquals(Terrain.FLAT, model.terrain)
    }

    @Test
    fun `colores segun el limite`() {
        assertEquals(Status.OK, ride(1, watts = 180.0).state.status)
        assertEquals(Status.NEAR, ride(1, watts = 190.0).state.status)
        assertEquals(Status.NEAR, ride(1, watts = 199.0).state.status)
        assertEquals(Status.OVER, ride(1, watts = 200.0).state.status)
    }

    @Test
    fun `texto del campo y del aviso`() {
        val state = ride(1, watts = 190.0).state
        assertEquals("190 / 199 W · LLANO", state.headline())
        assertEquals("130 / 156 ppm", state.detail())
        model.recording = true
        val alert = ride(20, watts = 224.0).alert
        assertEquals("Afloja: 224 W", alert?.title())
        assertEquals("Límite 199 W en llano", alert?.limitText())
    }

    @Test
    fun `avisa tras el retraso y no repite hasta salir del rojo`() {
        model.recording = true
        // El primer dato en rojo empieza la cuenta; a los 15 s, avisa.
        assertNull(ride(15, watts = 230.0).alert)
        assertNotNull(ride(1, watts = 230.0).alert)
        assertNull(ride(60, watts = 230.0).alert)
        ride(1, watts = 150.0)
        assertNull(ride(15, watts = 230.0).alert)
        assertNotNull(ride(1, watts = 230.0).alert)
    }

    @Test
    fun `sin grabar no avisa`() {
        assertNull(ride(60, watts = 230.0).alert)
        model.recording = true
        assertNull(ride(15, watts = 230.0).alert)
        assertNotNull(ride(1, watts = 230.0).alert)
    }

    @Test
    fun `en bajada nunca avisa`() {
        ride(30, grade = -6.0, watts = 100.0, bpm = 100.0)
        model.recording = true
        val state = ride(120, grade = -6.0, watts = 400.0, bpm = 190.0)
        assertEquals(Terrain.DESCENT, state.state.terrain)
        assertEquals(Status.DESCENT, state.state.status)
        assertEquals("400 W · BAJADA", state.state.headline())
        assertNull(state.alert)
    }

    @Test
    fun `sin potenciometro pasa al pulso`() {
        val state = ride(10, watts = null, bpm = 160.0).state
        assertEquals(Metric.HEART_RATE, state.primary?.metric)
        assertEquals(Status.OVER, state.status)
        assertNull(state.secondary)
        // Si vuelve la potencia, vuelve a mandar ella.
        assertEquals(Metric.POWER, ride(1, watts = 150.0, bpm = 130.0).state.primary?.metric)
    }

    @Test
    fun `potencia perdida a media salida pasa al pulso`() {
        ride(10)
        assertEquals(Metric.POWER, ride(5, watts = null).state.primary?.metric)
        assertEquals(Metric.HEART_RATE, ride(1, watts = null).state.primary?.metric)
    }

    @Test
    fun `el pulso como freno de seguridad`() {
        val state = ride(1, watts = 150.0, bpm = 170.0).state
        assertEquals(Status.OK, state.primary?.status)
        assertEquals(Status.OVER, state.status)
        model.recording = true
        val alert = ride(20, watts = 150.0, bpm = 170.0).alert
        assertEquals("Afloja: 170 ppm", alert?.title())
        assertEquals("Límite 156 ppm en llano", alert?.limitText())
    }

    @Test
    fun `secundaria sin vigilar se muestra pero no cuenta`() {
        model.config = model.config.copy(secondary = Secondary.OFF)
        val state = ride(1, watts = 150.0, bpm = 190.0).state
        assertEquals(190, state.secondary?.value)
        assertEquals(Status.OVER, state.secondary?.status)
        assertEquals(false, state.watched)
        assertEquals(Status.OK, state.status)
        model.recording = true
        assertNull(ride(30, watts = 150.0, bpm = 190.0).alert)
    }

    @Test
    fun `con el interruptor general apagado nunca avisa`() {
        model.config = model.config.copy(alertsOn = false)
        model.recording = true
        val evaluation = ride(60, watts = 260.0, bpm = 190.0)
        assertNull(evaluation.alert)
        assertEquals(false, evaluation.state.alertsOn)
        // Al encenderlo, vuelve a avisar con la racha nueva.
        model.config = model.config.copy(alertsOn = true)
        assertNull(ride(15, watts = 260.0).alert)
        assertNotNull(ride(1, watts = 260.0).alert)
    }

    @Test
    fun `zona y posicion dentro de ella`() {
        val zones = listOf(0, 145, 197, 236, 275, 315, 393)
        assertEquals(0, zoneOf(100, zones))
        assertEquals(3, zoneOf(250, zones))
        assertEquals(6, zoneOf(500, zones))
        assertNull(zoneOf(250, emptyList()))
        assertEquals(0.5f, zoneProgress(255, listOf(0, 145, 197, 236, 274)), 0.01f)
        // La última zona usa el ancho de la anterior: 393 + 78 = 471 es el final.
        assertEquals(1f, zoneProgress(600, zones), 0.01f)
    }

    @Test
    fun `segundos seguidos en rojo`() {
        assertEquals(0, ride(5).state.redSeconds)
        assertEquals(8, ride(9, watts = 230.0).state.redSeconds)
        assertEquals(0, ride(1).state.redSeconds)
    }

    @Test
    fun `total en rojo solo mientras se graba y a cero en una actividad nueva`() {
        assertEquals(0, ride(10, watts = 230.0).state.totalRedSeconds)
        model.recording = true
        assertEquals(10, ride(10, watts = 230.0).state.totalRedSeconds)
        assertEquals(10, ride(5).state.totalRedSeconds)
        assertEquals(13, ride(3, watts = 230.0).state.totalRedSeconds)
        model.newRide()
        assertEquals(0, ride(1).state.totalRedSeconds)
    }

    @Test
    fun `en subida pasarse del limite es rojo desde el primer vatio`() {
        climb()
        assertEquals(Status.OVER, ride(1, grade = 6.0, watts = 216.0).state.status)
    }

    @Test
    fun `dentro de una subida de ClimbER un descanso no cambia el terreno`() {
        model.onClimb(elevationLeft = 186.0, distanceLeft = 1_800.0)
        climb()
        // Un descanso llano de 2 min a mitad de subida: sigue en subida.
        val state = ride(120, grade = 0.5).state
        assertEquals(Terrain.CLIMB, state.terrain)
        assertEquals(186, state.climbElevationLeft)
        assertEquals(1_800, state.climbDistanceLeft)
        // Al coronar, ClimbER suelta la subida y vuelve la pendiente: llano tras 25 s.
        model.onClimb(elevationLeft = null, distanceLeft = null)
        assertNull(ride(1, grade = 0.5).state.climbElevationLeft)
        assertEquals(Terrain.FLAT, ride(25, grade = 0.5).state.terrain)
    }

    @Test
    fun `un desvio cuesta abajo sale de la subida aunque ClimbER no la suelte`() {
        model.onClimb(elevationLeft = 186.0, distanceLeft = 1_800.0)
        climb()
        assertEquals(Terrain.DESCENT, ride(30, grade = -5.0).state.terrain)
    }

    @Test
    fun `ClimbER pasa a subida aunque la pendiente no llegue al umbral`() {
        model.onClimb(elevationLeft = 60.0, distanceLeft = 900.0)
        ride(20, grade = 2.0)
        assertEquals(Terrain.FLAT, model.terrain)
        assertEquals(Terrain.CLIMB, ride(10, grade = 2.0).state.terrain)
    }

    @Test
    fun `cadencia y su media`() {
        time += 1_000
        model.onCadence(time, 88.0)
        model.onAverageCadence(time, 85.4)
        val state = model.evaluate(time).state
        assertEquals(88, state.cadence)
        assertEquals(85, state.averageCadence)
        // Sin datos de cadencia durante más de 5 s, deja de mostrarla; la media se queda.
        val later = ride(6).state
        assertNull(later.cadence)
        assertEquals(85, later.averageCadence)
    }

    @Test
    fun `pulso como metrica principal`() {
        model.config = model.config.copy(primary = Metric.HEART_RATE)
        val state = ride(1, watts = 150.0, bpm = 150.0).state
        assertEquals("150 / 156 ppm · LLANO", state.headline())
        assertEquals("150 / 199 W", state.detail())
    }

    @Test
    fun `tolerancia de repecho en subida`() {
        climb()
        // 225 W cabe en el +5 % sobre 215 W: amarillo durante 30 s, después rojo.
        assertEquals(Status.NEAR, ride(30, grade = 6.0, watts = 225.0).state.status)
        assertEquals(Status.OVER, ride(1, grade = 6.0, watts = 225.0).state.status)
        // Al volver bajo el límite se recupera la tolerancia entera.
        ride(1, grade = 6.0, watts = 200.0)
        assertEquals(Status.NEAR, ride(30, grade = 6.0, watts = 225.0).state.status)
        // Por encima de la banda, rojo al momento.
        assertEquals(Status.OVER, ride(1, grade = 6.0, watts = 240.0).state.status)
    }

    @Test
    fun `la tolerancia de repecho no vale en llano`() {
        assertEquals(Status.OVER, ride(1, watts = 205.0).state.status)
    }

    @Test
    fun `sin perfil no hay limites`() {
        model.profile = Profile()
        val state = ride(1).state
        assertNull(state.primary)
        assertEquals(Status.NO_DATA, state.status)
        assertEquals("Sin perfil · LLANO", state.headline())
    }

    @Test
    fun `los ajustes se aplican en caliente`() {
        assertEquals(Status.OVER, ride(1, watts = 205.0).state.status)
        model.config = model.config.copy(flatPowerPercent = 80)
        assertEquals(Status.NEAR, ride(1, watts = 205.0).state.status)
    }
}
