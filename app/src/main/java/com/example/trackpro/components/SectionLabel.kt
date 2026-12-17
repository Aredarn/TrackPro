package com.example.trackpro.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.trackpro.extrasForUI.TrackProTheme
import com.example.trackpro.theme.TrackProType

/**
 * A section heading inside a screen: small tracked capitals on the printed-form worlds, sentence
 * case in the usual world. [color] overrides the world's heading ink.
 */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color? = null
) {
    val caps = TrackProTheme.style.capsHeadings
    Text(
        text = worldCaps(text),
        style = if (caps) TrackProType.label.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp) else TrackProType.titleMedium,
        color = color ?: if (caps) TrackProTheme.colors.textMuted else TrackProTheme.colors.textPrimary,
        modifier = modifier
    )
}
