package com.example.trackpro.online

import com.example.trackpro.TrackProApp
import com.example.trackpro.managerClasses.timeAttackManagers.DeltaReference
import com.example.trackpro.managerClasses.utilities.AppLanguage
import com.example.trackpro.models.GpsProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [SettingsStore] over the app's live preferences. Restored values go through the same setters
 * Settings uses, so the screens pick them up at once rather than after a restart. A value this
 * build does not know - a GPS source or language added later - is skipped and the current one kept.
 */
class AppSettingsStore(private val app: TrackProApp, private val online: OnlineSettings) : SettingsStore {

    override fun read() = AppSettings(
        metricUnits = app.useMetricUnits.value,
        darkTheme = app.useDarkTheme.value,
        sunlightContrast = app.useSunlightContrast.value,
        deltaReference = app.deltaReference.value.name,
        language = app.appLanguage.value,
        gpsSource = app.gpsSource.value.name,
        gpsRateHz = app.selectedRateHz.value,
        leaderboardSharing = online.sharingEnabled.value,
    )

    override suspend fun apply(settings: AppSettings) = withContext(Dispatchers.Main) {
        val current = read()
        if (settings.metricUnits != current.metricUnits) app.setMetricUnits(settings.metricUnits)
        if (settings.darkTheme != current.darkTheme) app.setDarkTheme(settings.darkTheme)
        if (settings.sunlightContrast != current.sunlightContrast) app.setSunlightContrast(settings.sunlightContrast)
        enumOrNull<DeltaReference>(settings.deltaReference)
            ?.takeIf { it.name != current.deltaReference }
            ?.let(app::setDeltaReference)
        settings.language
            .takeIf { it in setOf(AppLanguage.SYSTEM, AppLanguage.ENGLISH, AppLanguage.HUNGARIAN) && it != current.language }
            ?.let(app::setAppLanguage)
        enumOrNull<GpsProviderType>(settings.gpsSource)
            ?.takeIf { it.name != current.gpsSource }
            ?.let(app::setGpsSource)
        if (settings.gpsRateHz != current.gpsRateHz && settings.gpsRateHz in setOf(5, 10, 20, 25)) app.setRateHz(settings.gpsRateHz)
        if (settings.leaderboardSharing != current.leaderboardSharing) online.setSharingEnabled(settings.leaderboardSharing)
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String): T? =
        enumValues<T>().firstOrNull { it.name == name }
}
