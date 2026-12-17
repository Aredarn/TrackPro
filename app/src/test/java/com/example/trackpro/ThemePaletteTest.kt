package com.example.trackpro

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.trackpro.theme.ThemeCatalogue
import com.example.trackpro.theme.ThemeId
import com.example.trackpro.theme.ThemeWorld
import com.example.trackpro.theme.TrackProColorScheme
import com.example.trackpro.theme.contrastRatio
import com.example.trackpro.theme.paletteFor
import com.example.trackpro.theme.readableOn
import com.example.trackpro.theme.sunlit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The theme palettes as both apps see them. The Kotlin table and shared/themes/themes.json come
 * from one generator; this fails the moment either is edited alone, and holds every variant to the
 * contrast its screens rely on, in both its normal and sunlight form.
 */
class ThemePaletteTest {

    private val json by lazy {
        val dir = System.getProperty("trackpro.themes") ?: "../shared/themes"
        Json.parseToJsonElement(File(dir, "themes.json").readText()).jsonObject
    }

    private fun TrackProColorScheme.roles(): Map<String, Color> = mapOf(
        "bgDeep" to bgDeep, "bgCard" to bgCard, "bgElevated" to bgElevated,
        "shell" to shell, "onShell" to onShell, "onShellMuted" to onShellMuted,
        "accent" to accent, "onAccent" to onAccent, "accentMuted" to accentMuted,
        "textPrimary" to textPrimary, "textMuted" to textMuted, "textFaint" to textFaint,
        "plate" to plate, "onPlate" to onPlate, "plateEdge" to plateEdge, "signature" to signature,
        "deltaGood" to deltaGood, "deltaBad" to deltaBad, "danger" to danger,
        "sectorLine" to sectorLine, "gridMinor" to gridMinor, "gridMajor" to gridMajor,
        "seriesPrimary" to seriesPrimary, "seriesCompare" to seriesCompare,
        "mapTrack" to mapTrack, "mapBoundary" to mapBoundary, "mapMarkerOutline" to mapMarkerOutline,
    )

    private fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

    @Test
    fun kotlinPalettesMatchTheSharedJson() {
        val worlds = json["worlds"]!!.jsonArray
        var seen = 0
        for (w in worlds) {
            val world = ThemeWorld.valueOf(w.jsonObject["id"]!!.jsonPrimitive.content.uppercase())
            val variants = w.jsonObject["variants"]!!.jsonArray
            assertEquals("variant order for $world", ThemeCatalogue.getValue(world).map { it.variant },
                variants.map { it.jsonObject["id"]!!.jsonPrimitive.content })
            for (v in variants) {
                val o = v.jsonObject
                val id = ThemeId(world, o["id"]!!.jsonPrimitive.content)
                val palette = paletteFor(id)
                assertEquals("light flag of ${id.key}", o["light"]!!.jsonPrimitive.boolean, palette.isLight)
                val colors = o["colors"]!!.jsonObject
                for ((role, color) in palette.roles()) {
                    assertEquals("${id.key}.$role", colors[role]!!.jsonPrimitive.content.uppercase(), color.hex())
                }
                seen++
            }
        }
        assertEquals(ThemeCatalogue.values.sumOf { it.size }, seen)
    }

    private fun assertContrast(id: ThemeId, label: String, fg: Color, bg: Color, min: Float) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("${id.key} $label is $ratio, needs $min", ratio >= min)
    }

    @Test
    fun everyVariantKeepsItsContrastInBothLuminances() {
        for (id in ThemeCatalogue.values.flatten()) {
            for (p in listOf(paletteFor(id), paletteFor(id).sunlit())) {
                assertContrast(id, "text on ground", p.textPrimary, p.bgDeep, 7f)
                assertContrast(id, "text on card", p.textPrimary, p.bgCard, 7f)
                assertContrast(id, "muted on card", p.textMuted, p.bgCard, 4.5f)
                assertContrast(id, "faint on card", p.textFaint, p.bgCard, 4.5f)
                assertContrast(id, "button label", p.onAccent, p.accent, 4.5f)
                assertContrast(id, "bar title", p.onShell, p.shell, 4.5f)
                assertContrast(id, "key figure", p.onPlate, p.plate, 7f)
                assertContrast(id, "fault text", p.danger, p.bgCard, 4.5f)
            }
        }
    }

    @Test
    fun aStateColourStaysReadableOnAPlate() {
        val white = Color(0xFFF7F5EF)
        val black = Color(0xFF141210)
        val green = Color(0xFF3DDC84)
        assertTrue(contrastRatio(green.readableOn(white), white) >= 4.5f)
        assertTrue(contrastRatio(green.readableOn(black), black) >= 4.5f)
    }

    @Test
    fun storedKeysParseAndUnknownOnesFallBack() {
        assertEquals(ThemeId(ThemeWorld.RACING, "hu"), ThemeId.parse("racing/hu"))
        assertEquals(ThemeId(ThemeWorld.SHEET, "night"), ThemeId.parse("SHEET/night"))
        assertNull(ThemeId.parse("racing/xx"))
        assertNull(ThemeId.parse("paddock"))
        assertNull(ThemeId.parse(null))
        assertEquals("racing/it", ThemeId.Default.key)
    }
}

class CalloutCaptionTest {
    @Test
    fun splitsAtTheSeparatorOrAtTheBalancedWordBreak() {
        org.junit.Assert.assertEquals("BEST LAP\nPANNONIA-RING", com.example.trackpro.components.calloutCaption("BEST LAP · PANNONIA-RING"))
        org.junit.Assert.assertEquals("DELTA TO\nSESSION BEST", com.example.trackpro.components.calloutCaption("DELTA TO SESSION BEST"))
        org.junit.Assert.assertEquals("BEST LAP", com.example.trackpro.components.calloutCaption("BEST LAP"))
    }
}
