package com.example.trackpro.managerClasses

import android.content.Context
import com.example.trackpro.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * One version of a vehicle: what the car form can be pre-filled with. Everything but the names
 * is optional. Drivetrain, fuel and transmission use the app's own option values ("RWD",
 * "Petrol", "Manual"); [engine] and [suspension] are an option value too where the catalogue
 * knows it, and otherwise a description SpecPrefill reads.
 */
data class VehicleSpecVariant(
    val name: String,
    val make: String,
    val model: String,
    val generation: String? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val engine: String? = null,
    val cylinders: Int? = null,
    val powerHp: Int? = null,
    val torqueNm: Int? = null,
    val weightKg: Double? = null,
    val topSpeedKmh: Double? = null,
    val zeroToHundredSeconds: Double? = null,
    val fuelCapacityLitres: Double? = null,
    val drivetrain: String? = null,
    val fuel: String? = null,
    val transmission: String? = null,
    val suspension: String? = null,
) {
    /** The model years this version can be, newest last. Open-ended versions run to [currentYear]. */
    fun years(currentYear: Int): List<Int> {
        val from = yearFrom ?: return emptyList()
        return (from..(yearTo ?: currentYear).coerceAtLeast(from)).toList()
    }
}

/** A make with its models, each with its versions. */
data class CatalogMake(val name: String, val models: List<CatalogModel>)

data class CatalogModel(val name: String, val versions: List<VehicleSpecVariant>)

/**
 * The vehicle catalogue the car form picks from, bundled with the app (res/raw/vehicle_catalog.json).
 *
 * Built in rather than looked up: it works signed out and offline, and it can't break because a
 * server or a third-party quota did. The figures are approximate factory numbers; picking a
 * version only pre-fills the form, and everything stays editable.
 */
class VehicleCatalog(val cars: List<CatalogMake>, val bikes: List<CatalogMake>) {

    fun makes(motorcycle: Boolean): List<CatalogMake> = if (motorcycle) bikes else cars

    companion object {
        @Volatile
        private var loaded: VehicleCatalog? = null

        fun get(context: Context): VehicleCatalog = loaded ?: synchronized(this) {
            loaded ?: parse(
                context.resources.openRawResource(R.raw.vehicle_catalog).bufferedReader().use { it.readText() }
            ).also { loaded = it }
        }

        private val json = Json { ignoreUnknownKeys = true }

        /** Reads the bundled file. Model-level drive, fuel and gear apply to versions that leave them out. */
        fun parse(text: String): VehicleCatalog {
            val file = json.decodeFromString(CatalogFile.serializer(), text)
            fun makes(list: List<MakeEntry>) = list
                .map { make ->
                    CatalogMake(
                        name = make.make,
                        models = make.models.map { model ->
                            CatalogModel(model.model, model.versions.map { it.toVariant(make.make, model) })
                        }.sortedBy { it.name.lowercase() }
                    )
                }
                .sortedBy { it.name.lowercase() }
            return VehicleCatalog(makes(file.cars), makes(file.bikes))
        }

        private fun VersionEntry.toVariant(make: String, model: ModelEntry) = VehicleSpecVariant(
            name = v,
            make = make,
            model = model.model,
            generation = gen,
            yearFrom = from,
            yearTo = to,
            engine = eng,
            cylinders = cyl,
            powerHp = hp,
            torqueNm = nm?.roundToInt(),
            weightKg = kg,
            topSpeedKmh = vmax,
            zeroToHundredSeconds = acc,
            fuelCapacityLitres = tank,
            drivetrain = drive ?: model.drive,
            fuel = fuel ?: model.fuel,
            transmission = gear ?: model.gear,
            suspension = susp,
        )
    }

    @Serializable
    private data class CatalogFile(val cars: List<MakeEntry> = emptyList(), val bikes: List<MakeEntry> = emptyList())

    @Serializable
    private data class MakeEntry(val make: String, val models: List<ModelEntry>)

    @Serializable
    private data class ModelEntry(
        val model: String,
        val versions: List<VersionEntry>,
        val drive: String? = null,
        val fuel: String? = null,
        val gear: String? = null,
    )

    @Serializable
    private data class VersionEntry(
        val v: String,
        val gen: String? = null,
        val from: Int? = null,
        val to: Int? = null,
        val eng: String? = null,
        val cyl: Int? = null,
        val hp: Int? = null,
        val nm: Double? = null,
        val kg: Double? = null,
        val vmax: Double? = null,
        val acc: Double? = null,
        val tank: Double? = null,
        val drive: String? = null,
        val fuel: String? = null,
        val gear: String? = null,
        val susp: String? = null,
    )
}
