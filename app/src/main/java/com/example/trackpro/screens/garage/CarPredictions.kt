package com.example.trackpro.screens.garage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.trackpro.R
import com.example.trackpro.TrackProApp
import com.example.trackpro.ai.CarPerformanceModel
import com.example.trackpro.ai.Confidence
import com.example.trackpro.ai.PerformanceHistory
import com.example.trackpro.ai.Prediction
import com.example.trackpro.components.Bezel
import com.example.trackpro.components.PaddockCard
import com.example.trackpro.components.SectionTitle
import com.example.trackpro.components.pluralResource
import com.example.trackpro.dataClasses.VehicleInformationData
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.managerClasses.calculationClasses.DragBoardMetric
import com.example.trackpro.managerClasses.utilities.toLapTimeString
import com.example.trackpro.theme.Spacing
import com.example.trackpro.theme.TrackProType
import com.example.trackpro.theme.marking
import com.example.trackpro.theme.markingDim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * What this car is expected to do, learned from what it has done: drag times first, then a lap
 * time for each track it has driven. Computed on the phone from the car's own sessions.
 */
@Composable
fun CarPredictions(vehicle: VehicleInformationData) {
    val context = LocalContext.current
    val app = context.applicationContext as TrackProApp
    var model by remember(vehicle.vehicleId) { mutableStateOf<CarPerformanceModel?>(null) }
    var trackNames by remember(vehicle.vehicleId) { mutableStateOf<Map<Long, String>>(emptyMap()) }

    // Re-learned when the car's specs change, as they are the starting point.
    LaunchedEffect(vehicle) {
        withContext(Dispatchers.Default) {
            val learned = PerformanceHistory.modelFor(app.database, vehicle)
            val names = app.database.careerDao().observeTracks().first().associate { it.trackId to it.trackName }
            model = learned
            trackNames = names
        }
    }

    val current = model ?: return
    val drag = listOf(
        R.string.pred_zero_to_hundred to DragBoardMetric.ZeroToHundred,
        R.string.pred_hundred_to_two_hundred to DragBoardMetric.HundredToTwoHundred,
        R.string.pred_quarter_mile to DragBoardMetric.QuarterMile,
    ).mapNotNull { (label, metric) -> current.predictDrag(metric)?.let { label to it } }
    val laps = current.knownTracks
        .mapNotNull { id -> current.predictLap(id)?.let { Triple(id, trackNames[id].orEmpty(), it) } }
        .sortedBy { it.second.lowercase() }

    SectionTitle(stringResource(R.string.car_predictions))
    Column(Modifier.padding(horizontal = Spacing.gutter)) {
        PaddockCard(padding = 0.dp) {
            Text(
                stringResource(R.string.car_predictions_hint),
                style = TrackProType.label,
                color = TrackProTheme.colors.markingDim,
                modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            )
            if (drag.isEmpty() && laps.isEmpty()) {
                Bezel(Modifier.padding(horizontal = Spacing.lg))
                Text(
                    stringResource(R.string.pred_unavailable),
                    style = TrackProType.body,
                    color = TrackProTheme.colors.markingDim,
                    modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                )
            }
            drag.forEach { (label, prediction) ->
                Bezel(Modifier.padding(horizontal = Spacing.lg))
                PredictionRow(
                    title = stringResource(label),
                    value = stringResource(R.string.pred_value, seconds(prediction.seconds)),
                    range = stringResource(R.string.pred_range, seconds(prediction.lowSeconds), seconds(prediction.highSeconds)),
                    prediction = prediction,
                )
            }
        }
    }

    if (laps.isNotEmpty()) {
        SectionTitle(stringResource(R.string.car_predictions_laps))
        Column(Modifier.padding(horizontal = Spacing.gutter)) {
            PaddockCard(padding = 0.dp) {
                laps.forEachIndexed { i, (_, name, prediction) ->
                    if (i > 0) Bezel(Modifier.padding(horizontal = Spacing.lg))
                    PredictionRow(
                        title = name,
                        value = millis(prediction.seconds).toLapTimeString(),
                        range = stringResource(
                            R.string.pred_range_lap,
                            millis(prediction.lowSeconds).toLapTimeString(),
                            millis(prediction.highSeconds).toLapTimeString(),
                        ),
                        prediction = prediction,
                    )
                }
            }
        }
    }
}

@Composable
private fun PredictionRow(title: String, value: String, range: String, prediction: Prediction) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TrackProType.titleMedium, color = TrackProTheme.colors.marking, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (prediction.sessions == 0) confidenceLabel(prediction.confidence)
                else confidenceLabel(prediction.confidence) + " · " + pluralResource(R.plurals.count_sessions, prediction.sessions),
                style = TrackProType.label,
                color = TrackProTheme.colors.markingDim,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(value, style = TrackProType.titleMedium, color = TrackProTheme.colors.marking)
            Text(range, style = TrackProType.label, color = TrackProTheme.colors.markingDim)
        }
    }
}

@Composable
private fun confidenceLabel(confidence: Confidence) = stringResource(
    when (confidence) {
        Confidence.PRIOR -> R.string.pred_confidence_prior
        Confidence.LOW -> R.string.pred_confidence_low
        Confidence.MEDIUM -> R.string.pred_confidence_medium
        Confidence.HIGH -> R.string.pred_confidence_high
    }
)

private fun seconds(value: Double) = String.format(Locale.getDefault(), "%.2f", value)

private fun millis(seconds: Double) = Math.round(seconds * 1000.0)
