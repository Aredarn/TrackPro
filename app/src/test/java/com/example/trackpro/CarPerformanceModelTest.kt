package com.example.trackpro

import com.example.trackpro.ai.CarPerformanceModel
import com.example.trackpro.ai.Conditions
import com.example.trackpro.ai.Confidence
import com.example.trackpro.ai.DragObservation
import com.example.trackpro.ai.LapObservation
import com.example.trackpro.dataClasses.VehicleInformationData
import com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric.HundredToTwoHundred
import com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric.QuarterMile
import com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric.ZeroToHundred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPerformanceModelTest {

    private fun car(
        horsepower: Int = 300,
        weight: Double = 1500.0,
        acceleration: Double? = null,
        drivetrain: String = "RWD",
    ) = VehicleInformationData(
        manufacturer = "Test", model = "Car", year = 2020, engineType = "I4",
        horsepower = horsepower, torque = null, weight = weight, topSpeed = null,
        acceleration = acceleration, drivetrain = drivetrain, fuelType = "Petrol",
        tireType = "Street", fuelCapacity = null, transmission = "Manual", suspensionType = null,
    )

    private fun drag(seconds: Double, day: Int, c: Conditions = Conditions(), metric: com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric = ZeroToHundred) =
        DragObservation(metric, seconds, c, timeMs = day * 86_400_000L)

    @Test
    fun `a car with nothing driven is predicted from its spec sheet alone`() {
        val p = CarPerformanceModel.fit(car()).predictDrag(ZeroToHundred)
        assertNotNull(p)
        assertEquals(Confidence.PRIOR, p!!.confidence)
        assertEquals(0, p.sessions)
        assertTrue("0-100 of a 300 hp, 1500 kg car should be around 5-7 s, was ${p.seconds}", p.seconds in 5.0..7.0)
        assertTrue(p.lowSeconds < p.seconds && p.seconds < p.highSeconds)
    }

    @Test
    fun `more power per kilo is predicted faster and the metrics stay in order`() {
        val slow = CarPerformanceModel.fit(car(horsepower = 100))
        val fast = CarPerformanceModel.fit(car(horsepower = 500))
        for (metric in listOf(ZeroToHundred, HundredToTwoHundred, QuarterMile)) {
            assertTrue(fast.predictDrag(metric)!!.seconds < slow.predictDrag(metric)!!.seconds)
        }
        val m = fast
        assertTrue(m.predictDrag(ZeroToHundred)!!.seconds < m.predictDrag(QuarterMile)!!.seconds)
        assertTrue(m.predictDrag(QuarterMile)!!.seconds < m.predictDrag(HundredToTwoHundred)!!.seconds)
    }

    @Test
    fun `a spec 0-100 is used when the car has one`() {
        val p = CarPerformanceModel.fit(car(acceleration = 4.0)).predictDrag(ZeroToHundred)!!
        assertEquals(4.0 * 1.03, p.seconds, 0.01)
    }

    @Test
    fun `a car without power or weight cannot be predicted`() {
        assertNull(CarPerformanceModel.fit(car(horsepower = 0)).predictDrag(ZeroToHundred))
        assertNull(CarPerformanceModel.fit(car(weight = 0.0)).predictDrag(QuarterMile))
    }

    @Test
    fun `sessions pull the prediction toward what the car really does`() {
        val prior = CarPerformanceModel.fit(car()).predictDrag(ZeroToHundred)!!.seconds
        val real = prior * 1.2
        val model = CarPerformanceModel.fit(car(), (1..8).map { drag(real, it) })
        val p = model.predictDrag(ZeroToHundred)!!
        assertEquals(Confidence.HIGH, p.confidence)
        assertEquals(8, p.sessions)
        assertEquals(real, p.seconds, real * 0.05)
        assertTrue("the learned figure is closer than the spec's", kotlin.math.abs(p.seconds - real) < kotlin.math.abs(prior - real))
    }

    @Test
    fun `confidence grows with sessions`() {
        fun confidence(n: Int) = CarPerformanceModel.fit(car(), (1..n).map { drag(6.0, it) })
            .predictDrag(ZeroToHundred)!!.confidence
        assertEquals(Confidence.LOW, confidence(1))
        assertEquals(Confidence.MEDIUM, confidence(3))
        assertEquals(Confidence.HIGH, confidence(6))
    }

    @Test
    fun `a slower 0-100 than the spec also moves the quarter mile it has not seen`() {
        val base = CarPerformanceModel.fit(car())
        val priorQuarter = base.predictDrag(QuarterMile)!!.seconds
        val slowZero = base.predictDrag(ZeroToHundred)!!.seconds * 1.25
        val learned = CarPerformanceModel.fit(car(), (1..6).map { drag(slowZero, it) })
        assertEquals(0, learned.predictDrag(QuarterMile)!!.sessions)
        assertTrue(learned.predictDrag(QuarterMile)!!.seconds > priorQuarter * 1.05)
    }

    @Test
    fun `hot thin air is predicted slower than cold dense air`() {
        val model = CarPerformanceModel.fit(car())
        val hot = model.predictDrag(ZeroToHundred, Conditions(tempC = 38.0, pressureHpa = 1000.0))!!.seconds
        val cold = model.predictDrag(ZeroToHundred, Conditions(tempC = 5.0, pressureHpa = 1025.0))!!.seconds
        assertTrue(hot > cold)
    }

    @Test
    fun `a wet surface is predicted slower`() {
        val model = CarPerformanceModel.fit(car())
        val dry = model.predictDrag(ZeroToHundred)!!.seconds
        val wet = model.predictDrag(ZeroToHundred, Conditions(precipitationMm = 1.5))!!.seconds
        assertTrue(wet > dry)
    }

    @Test
    fun `the cost of heat is learned from the car's own sessions`() {
        // A car that loses 4x what the textbook says to heat: 0.2 s per 1% of density here.
        val density = { c: Double -> kotlin.math.ln(293.15 / (c + 273.15)) }
        val truth = { c: Double -> 6.0 * kotlin.math.exp(-4.0 / 3.0 * density(c)) }
        val temps = listOf(2.0, 8.0, 14.0, 20.0, 26.0, 32.0, 36.0, 28.0, 10.0, 18.0)
        val obs = temps.mapIndexed { i, t -> drag(truth(t), i + 1, Conditions(tempC = t)) }
        val textbook = CarPerformanceModel.fit(car(), obs.map { it.copy(conditions = Conditions()) })
        val learned = CarPerformanceModel.fit(car(), obs)

        val hot = Conditions(tempC = 36.0)
        val cold = Conditions(tempC = 2.0)
        val learnedSpread = learned.predictDrag(ZeroToHundred, hot)!!.seconds - learned.predictDrag(ZeroToHundred, cold)!!.seconds
        val textbookSpread = CarPerformanceModel.fit(car()).predictDrag(ZeroToHundred, hot)!!.seconds -
            CarPerformanceModel.fit(car()).predictDrag(ZeroToHundred, cold)!!.seconds
        assertTrue("learned spread $learnedSpread should exceed textbook $textbookSpread", learnedSpread > textbookSpread * 2)
        // And it fits the history better than a model that was never told the weather.
        val err = { m: CarPerformanceModel, c: (Double) -> Conditions ->
            temps.sumOf { kotlin.math.abs(m.predictDrag(ZeroToHundred, c(it))!!.seconds - truth(it)) }
        }
        assertTrue(err(learned) { Conditions(tempC = it) } < err(textbook) { Conditions() })
    }

    @Test
    fun `recent sessions count for more`() {
        val older = (1..5).map { drag(7.0, it) }
        val recent = (10..14).map { drag(6.0, it) }
        val p = CarPerformanceModel.fit(car(), older + recent).predictDrag(ZeroToHundred)!!
        assertTrue("expected nearer 6 than 7, was ${p.seconds}", p.seconds < 6.5)
    }

    // ---- laps ----

    private fun lapsOn(track: Long, session: Long, day: Int, vararg ms: Long, c: Conditions = Conditions()) =
        ms.map { LapObservation(track, session, it, c, day * 86_400_000L) }

    @Test
    fun `a track never driven has no lap prediction`() {
        val model = CarPerformanceModel.fit(car(), lapObservations = lapsOn(1, 1, 1, 60_000))
        assertNull(model.predictLap(2))
        assertEquals(setOf(1L), model.knownTracks)
    }

    @Test
    fun `a lap is predicted from the session's best laps, not its slow ones`() {
        // Out-lap and a mistake are ignored: only the best three count.
        val laps = lapsOn(1, 1, 1, 90_000, 61_000, 60_000, 60_500, 75_000)
        val p = CarPerformanceModel.fit(car(), lapObservations = laps).predictLap(1)!!
        assertEquals(60.5, p.seconds, 0.2)
        assertEquals(Confidence.LOW, p.confidence)
        assertEquals(1, p.sessions)
    }

    @Test
    fun `lap predictions are per track and follow improvement`() {
        val laps = lapsOn(1, 1, 1, 62_000) + lapsOn(1, 2, 8, 61_000) + lapsOn(1, 3, 15, 60_000) +
            lapsOn(2, 4, 3, 100_000)
        val model = CarPerformanceModel.fit(car(), lapObservations = laps)
        val one = model.predictLap(1)!!
        assertTrue("weighted toward the newest, was ${one.seconds}", one.seconds < 61.0)
        assertEquals(100.0, model.predictLap(2)!!.seconds, 0.1)
    }

    @Test
    fun `a wet day is predicted slower on a track the car has driven`() {
        val laps = lapsOn(1, 1, 1, 60_000) + lapsOn(1, 2, 2, 60_200)
        val model = CarPerformanceModel.fit(car(), lapObservations = laps)
        assertTrue(model.predictLap(1, Conditions(precipitationMm = 2.0))!!.seconds > model.predictLap(1)!!.seconds)
    }

    @Test
    fun `the range widens when sessions disagree`() {
        fun width(second: Long): Double {
            val laps = lapsOn(1, 1, 1, 60_000) + lapsOn(1, 2, 2, second) + lapsOn(1, 3, 3, 60_000)
            val p = CarPerformanceModel.fit(car(), lapObservations = laps).predictLap(1)!!
            return p.highSeconds - p.lowSeconds
        }
        assertTrue(width(66_000) > width(60_100))
    }
}
