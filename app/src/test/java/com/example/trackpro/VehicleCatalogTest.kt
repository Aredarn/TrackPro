package com.example.trackpro

import com.example.trackpro.managerClasses.JsonReader
import com.example.trackpro.managerClasses.VehicleCatalog
import com.example.trackpro.screens.vehicleScreens.SpecPrefill
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The bundled catalogue (res/raw/vehicle_catalog.json) is hand-written, so this is what keeps
 * it honest: every value it names exists in the form's options, and the numbers are plausible.
 */
class VehicleCatalogTest {

    private val catalog = VehicleCatalog.parse(File("src/main/res/raw/vehicle_catalog.json").readText())
    private val options = Json.decodeFromString(
        JsonReader.VehicleOptions.serializer(),
        File("src/main/res/raw/vehicle_options.json").readText()
    )
    private val all = (catalog.cars + catalog.bikes).flatMap { make -> make.models.flatMap { it.versions } }

    @Test
    fun `every option a version names is one the form can show`() {
        all.forEach { v ->
            val where = "${v.make} ${v.model} ${v.name}"
            v.engine?.let { assertTrue("$where engine $it", it in options.engineTypes) }
            v.drivetrain?.let { assertTrue("$where drive $it", it in options.drivetrains) }
            v.fuel?.let { assertTrue("$where fuel $it", it in options.fuelTypes) }
            v.transmission?.let { assertTrue("$where gear $it", it in options.transmissions) }
            v.suspension?.let { assertTrue("$where suspension $it", it in options.suspensionTypes) }
        }
    }

    @Test
    fun `every version carries what the form needs and plausible numbers`() {
        all.forEach { v ->
            val where = "${v.make} ${v.model} ${v.name}"
            assertTrue(where, v.make.isNotBlank() && v.model.isNotBlank() && v.name.isNotBlank())
            val from = requireNotNull(v.yearFrom) { "$where has no first year" }
            assertTrue(where, from in 1950..2030)
            v.yearTo?.let { assertTrue(where, it >= from) }
            assertTrue(where, v.drivetrain != null && v.fuel != null && v.transmission != null)
            v.powerHp?.let { assertTrue(where, it in 20..1500) }
            v.torqueNm?.let { assertTrue(where, it in 20..2000) }
            v.weightKg?.let { assertTrue(where, it in 100.0..3500.0) }
            v.topSpeedKmh?.let { assertTrue(where, it in 80.0..420.0) }
            v.zeroToHundredSeconds?.let { assertTrue(where, it in 1.5..25.0) }
        }
    }

    @Test
    fun `makes and models are listed alphabetically, each once`() {
        listOf(catalog.cars, catalog.bikes).forEach { makes ->
            assertEquals(makes.map { it.name }.distinct(), makes.map { it.name })
            assertEquals(makes.map { it.name }.sortedBy { it.lowercase() }, makes.map { it.name })
            makes.forEach { make -> assertEquals(make.name, make.models.map { it.name }.distinct(), make.models.map { it.name }) }
        }
    }

    @Test
    fun `the Lexus IS 200 fills the whole form`() {
        val is200 = catalog.cars.first { it.name == "Lexus" }.models.first { it.name == "IS" }
            .versions.first { it.name.startsWith("IS 200") }

        val fill = SpecPrefill.from(is200, options, motorcycle = false, year = 2002)

        assertEquals(2002, fill.year)
        assertEquals(155, fill.horsepower)
        assertEquals("Inline-6", fill.engineType)
        assertEquals("RWD", fill.drivetrain)
        assertEquals("Petrol", fill.fuelType)
        assertEquals("Manual", fill.transmission)
        assertEquals((1998..2005).toList(), is200.years(currentYear = 2026))
    }

    @Test
    fun `a model's drive, fuel and gear apply unless a version says otherwise`() {
        val octavia = catalog.cars.first { it.name == "Škoda" }.models.first { it.name == "Octavia" }.versions
        val tdi = octavia.first { it.name == "2.0 TDI" && it.generation == "1Z" }
        val rs = octavia.first { it.name == "RS 2.0 TFSI" }

        assertEquals("Diesel", tdi.fuel)
        assertEquals("Petrol", rs.fuel)
        assertEquals("FWD", tdi.drivetrain)
    }

    @Test
    fun `electric versions name the electric options and carry their battery`() {
        val evs = all.filter { it.fuel == "Electric" }

        assertTrue(evs.size >= 20)
        evs.forEach { v ->
            assertEquals("${v.make} ${v.model} ${v.name}", "Electric", v.engine)
            assertTrue("${v.make} ${v.model} ${v.name}", (v.fuelCapacityLitres ?: 0.0) in 10.0..120.0)
        }
    }

    @Test
    fun `an open-ended version runs to the current year`() {
        val gr = catalog.cars.first { it.name == "Toyota" }.models.first { it.name == "GR Yaris" }.versions.single()

        assertEquals(2026, gr.years(currentYear = 2026).last())
    }
}
