package com.example.trackpro.screens

import com.example.trackpro.components.LocalOnChrome
import com.example.trackpro.R
import androidx.compose.ui.res.stringResource
import com.example.trackpro.managerClasses.timeAttackManagers.DeltaReference
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.trackpro.components.InfoButton
import com.example.trackpro.components.InfoHintBox
import com.example.trackpro.components.pressableRow
import com.example.trackpro.screens.settings.themeVariantName
import com.example.trackpro.screens.settings.themeWorldName
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trackpro.TrackProApp
import com.example.trackpro.managerClasses.utilities.AppLanguage
import com.example.trackpro.managerClasses.utilities.findActivity
import com.example.trackpro.components.DashGroup
import com.example.trackpro.theme.markingDim
import com.example.trackpro.components.ScreenScaffold
import com.example.trackpro.components.isScrolledUnderChrome
import com.example.trackpro.components.ToggleChip
import com.example.trackpro.extrasForUI.AppDropdownField
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.models.GpsProviderType
import com.example.trackpro.online.ui.OnlineSettingsGroup
import com.example.trackpro.theme.atSize
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProType

@Composable
fun SettingsScreen(onBack: () -> Unit, onRequestBluetoothPermission: () -> Unit, onOpenTheme: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp
    val gpsSource by app.gpsSource.collectAsState()
    val selectedRateHz by app.selectedRateHz.collectAsState()
    val confirmedRateHz by app.gpsManager.confirmedRateHz.collectAsState(initial = null)
    val selectedBtDeviceMac by app.selectedBtDeviceMac.collectAsState()
    val useTestServer by app.useTestServer.collectAsState()
    val testServerAddress by app.testServerAddress.collectAsState()
    val sunlight by app.useSunlightContrast.collectAsState()
    val themeId by app.themeId.collectAsState()
    val coachVoice by app.coachVoice.collectAsState()
    val coachMap by app.coachMap.collectAsState()
    val appVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—"
    }
    val useMetric by app.useMetricUnits.collectAsState()
    val deltaReference by app.deltaReference.collectAsState()
    val language by app.appLanguage.collectAsState()

    val scrollState = rememberScrollState()
    val scrolled by scrollState.isScrolledUnderChrome()

    ScreenScaffold(
        title = stringResource(R.string.settings_title),
        accent = TrackProTheme.colors.textMuted,
        onBack = onBack,
        contentScrolled = scrolled
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .verticalScroll(scrollState)
                .padding(top = contentPadding.calculateTopPadding()),
        ) {
            // --- Section: Language ---
            DashGroup(stringResource(R.string.settings_language)) {
                LanguageRow(
                    selected = language,
                    onSelect = { tag ->
                        if (tag != language) {
                            app.setAppLanguage(tag)
                            // Every string on screen was read at composition; recreating is
                            // what re-reads them. The back stack is restored on the way.
                            context.findActivity()?.recreate()
                        }
                    }
                )
            }

            // --- Section: Hardware & GPS ---
            DashGroup(stringResource(R.string.settings_hardware)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    GpsSourceRow(
                        selected = gpsSource,
                        onSelect = { source ->
                            app.setGpsSource(source)
                            if (source == GpsProviderType.BLUETOOTH) onRequestBluetoothPermission()
                        }
                    )

                    if (gpsSource == GpsProviderType.BLUETOOTH) {
                        BluetoothDeviceRow(
                            devices = app.bluetoothClassicClient.getBondedDevices(),
                            selectedMac = selectedBtDeviceMac,
                            hasPermission = app.bluetoothClassicClient.hasBluetoothPermission(),
                            onSelect = { device -> app.setSelectedBtDevice(device.address) }
                        )
                    }

                    if (gpsSource == GpsProviderType.WIFI) {
                        EspTargetRow(
                            useTestServer = useTestServer,
                            testServerAddress = testServerAddress,
                            onToggle = { app.setUseTestServer(it) },
                            onAddressChange = { app.setTestServerAddress(it) }
                        )
                    }

                    if (gpsSource != GpsProviderType.PHONE_GPS) {
                        GpsRateRow(
                            selectedHz = selectedRateHz,
                            confirmedHz = confirmedRateHz,
                            onSelect = { hz -> app.setRateHz(hz) }
                        )
                    }
                }
            }

            // --- Section: Appearance ---
            DashGroup(stringResource(R.string.settings_appearance)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SettingLinkRow(
                        label = stringResource(R.string.settings_theme),
                        value = stringResource(R.string.theme_current, themeWorldName(themeId.world), themeVariantName(themeId)),
                        onClick = onOpenTheme
                    )
                    SettingSwitchRow(
                        label = stringResource(R.string.settings_sunlight),
                        hint = stringResource(R.string.settings_sunlight_hint),
                        checked = sunlight,
                        onCheckedChange = { app.setSunlightContrast(it) }
                    )
                }
            }

            // --- Section: Driving coach ---
            DashGroup(stringResource(R.string.settings_coach)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SettingSwitchRow(
                        label = stringResource(R.string.settings_coach_voice),
                        hint = stringResource(R.string.settings_coach_voice_hint),
                        checked = coachVoice,
                        onCheckedChange = { app.setCoachVoice(it) }
                    )
                    SettingSwitchRow(
                        label = stringResource(R.string.settings_coach_map),
                        hint = stringResource(R.string.settings_coach_map_hint),
                        checked = coachMap,
                        onCheckedChange = { app.setCoachMap(it) }
                    )
                }
            }

            // --- Section: Units ---
            DashGroup(stringResource(R.string.settings_units)) {
                SettingChoiceRow(
                    label = stringResource(R.string.settings_speed_distance),
                    options = listOf(
                        true to stringResource(R.string.settings_units_metric),
                        false to stringResource(R.string.settings_units_imperial),
                    ),
                    selected = useMetric,
                    onSelect = { app.setMetricUnits(it) }
                )
            }

            // --- Section: Timing ---
            DashGroup(stringResource(R.string.settings_timing)) {
                SettingChoiceRow(
                    label = stringResource(R.string.settings_live_delta),
                    hint = stringResource(R.string.settings_delta_hint),
                    options = listOf(
                        DeltaReference.SESSION_BEST to stringResource(R.string.hud_session_best),
                        DeltaReference.TRACK_BEST to stringResource(R.string.hud_track_best),
                    ),
                    selected = deltaReference,
                    onSelect = { app.setDeltaReference(it) }
                )
            }

            OnlineSettingsGroup()

            // --- Section: System ---
            DashGroup(stringResource(R.string.settings_application)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SettingsInfoRow(label = stringResource(R.string.settings_version), value = appVersion)
                    SettingsInfoRow(label = stringResource(R.string.settings_map_data), value = stringResource(R.string.settings_osm))
                }
            }

            Spacer(Modifier.height(Spacing.md))
        }
    }
}

@Composable
private fun LanguageRow(selected: String, onSelect: (String) -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            // Each language names itself, so it can be found from either.
            listOf(
                AppLanguage.SYSTEM to stringResource(R.string.settings_language_system),
                AppLanguage.ENGLISH to "English",
                AppLanguage.HUNGARIAN to "Magyar",
            ).forEach { (tag, label) ->
                ToggleChip(
                    text = label,
                    selected = selected == tag,
                    onClick = { onSelect(tag) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GpsSourceRow(selected: GpsProviderType, onSelect: (GpsProviderType) -> Unit) {
    Column {
        Text(stringResource(R.string.settings_gps_source), style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
        Spacer(Modifier.height(Spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            GpsProviderType.values().forEach { source ->
                ToggleChip(
                    text = gpsSourceLabel(source),
                    selected = selected == source,
                    onClick = { onSelect(source) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun gpsSourceLabel(source: GpsProviderType): String = when (source) {
    GpsProviderType.WIFI -> stringResource(R.string.gps_source_wifi)
    GpsProviderType.BLUETOOTH -> stringResource(R.string.gps_source_bluetooth)
    GpsProviderType.PHONE_GPS -> stringResource(R.string.gps_source_phone)
}

@SuppressLint("MissingPermission")
@Composable
private fun BluetoothDeviceRow(
    devices: List<BluetoothDevice>,
    selectedMac: String?,
    hasPermission: Boolean,
    onSelect: (BluetoothDevice) -> Unit
) {
    val selectedLabel = devices.find { it.address == selectedMac }?.let { it.name ?: it.address }
        ?: stringResource(R.string.settings_select_paired)
    AppDropdownField(
        label = stringResource(R.string.settings_bt_device),
        items = devices,
        selectedLabel = selectedLabel,
        itemLabel = { it.name ?: it.address },
        onSelect = onSelect,
        emptyMessage = if (hasPermission) {
            stringResource(R.string.settings_no_paired)
        } else {
            stringResource(R.string.settings_bt_permission)
        }
    )
}

@Composable
private fun EspTargetRow(
    useTestServer: Boolean,
    testServerAddress: String,
    onToggle: (Boolean) -> Unit,
    onAddressChange: (String) -> Unit
) {
    Column {
        SettingChoiceRow(
            label = stringResource(R.string.settings_esp_target),
            hint = stringResource(R.string.settings_esp_hint),
            options = listOf(
                false to stringResource(R.string.settings_esp_real),
                true to stringResource(R.string.settings_esp_sim),
            ),
            selected = useTestServer,
            onSelect = onToggle
        )

        if (useTestServer) {
            Spacer(Modifier.height(Spacing.sm))
            // Edited locally and applied on Done / focus loss: applying per keystroke would
            // reconnect to every partial address ("192.168.1.") and write prefs each time.
            var draft by remember(testServerAddress) { mutableStateOf(testServerAddress) }
            val apply = {
                val address = draft.trim()
                if (address.isNotEmpty() && address != testServerAddress) onAddressChange(address)
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text(stringResource(R.string.settings_sim_ip), color = TrackProTheme.colors.textMuted) },
                placeholder = { Text(stringResource(R.string.settings_sim_ip_hint), color = TrackProTheme.colors.markingDim) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { apply() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) apply() },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TrackProTheme.colors.textPrimary,
                    unfocusedTextColor = TrackProTheme.colors.textPrimary,
                    focusedBorderColor = TrackProTheme.colors.accent,
                    unfocusedBorderColor = TrackProTheme.colors.sectorLine
                )
            )
        }
    }
}

@Composable
private fun GpsRateRow(selectedHz: Int, confirmedHz: Int?, onSelect: (Int) -> Unit) {
    SettingChoiceRow(
        label = stringResource(R.string.settings_gps_rate),
        hint = stringResource(R.string.settings_rate_hint),
        options = listOf(5, 10, 20, 25).map { it to "$it Hz" },
        selected = selectedHz,
        onSelect = onSelect,
        status = {
            when {
                confirmedHz == null -> Unit
                // A mismatch between requested and confirmed rate is a real problem, so it
                // stays on screen; agreement is a quiet check mark.
                confirmedHz == selectedHz -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.settings_rate_ok),
                    tint = TrackProTheme.colors.deltaGood,
                    modifier = Modifier.size(18.dp)
                )
                else -> Text(
                    stringResource(R.string.settings_rate_device, confirmedHz),
                    style = TrackProType.label,
                    color = TrackProTheme.colors.deltaBad
                )
            }
        }
    )
}

/** A boolean setting: its name, an info button with the explanation, and a switch. */
@Composable
private fun SettingSwitchRow(label: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary, modifier = Modifier.weight(1f, fill = false))
                InfoButton(expanded = open, onToggle = { open = !open })
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange, colors = trackProSwitchColors())
        }
        InfoHintBox(visible = open, text = hint)
    }
}

/** A setting with a few named choices, set as chips under its name; the explanation behind an info button. */
@Composable
private fun <T> SettingChoiceRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    hint: String? = null,
    status: (@Composable () -> Unit)? = null,
) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
            if (hint != null) InfoButton(expanded = open, onToggle = { open = !open })
            Spacer(Modifier.weight(1f))
            status?.invoke()
        }
        if (hint != null) InfoHintBox(visible = open, text = hint)
        Spacer(Modifier.height(Spacing.sm))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            options.forEach { (value, text) ->
                ToggleChip(text = text, selected = value == selected, onClick = { onSelect(value) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A row that opens another screen, showing what is chosen there. */
@Composable
private fun SettingLinkRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressableRow(onClick = onClick)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = TrackProType.titleMedium, color = TrackProTheme.colors.textPrimary)
            Text(value, style = TrackProType.label, color = TrackProTheme.colors.textMuted, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TrackProTheme.colors.textMuted)
    }
}

/** Material's switch in the world's inks: the action colour when on, the raised ground when off. */
@Composable
internal fun trackProSwitchColors() = if (LocalOnChrome.current) {
    // On painted chrome the action colour can be the paint itself (Belgian yellow on yellow), so
    // the switch takes the chrome's own ink instead.
    SwitchDefaults.colors(
        checkedThumbColor = TrackProTheme.colors.shell,
        checkedTrackColor = TrackProTheme.colors.textPrimary,
        checkedBorderColor = TrackProTheme.colors.textPrimary,
        uncheckedThumbColor = TrackProTheme.colors.textMuted,
        uncheckedTrackColor = TrackProTheme.colors.bgElevated,
        uncheckedBorderColor = TrackProTheme.colors.textMuted,
    )
} else {
    SwitchDefaults.colors(
        checkedThumbColor = TrackProTheme.colors.onAccent,
        checkedTrackColor = TrackProTheme.colors.accent,
        checkedBorderColor = TrackProTheme.colors.accent,
        uncheckedThumbColor = TrackProTheme.colors.textMuted,
        uncheckedTrackColor = TrackProTheme.colors.bgElevated,
        uncheckedBorderColor = TrackProTheme.colors.sectorLine,
    )
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = TrackProType.body, color = TrackProTheme.colors.textMuted)
        Text(value, style = TrackProType.body, color = TrackProTheme.colors.textPrimary)
    }
}
