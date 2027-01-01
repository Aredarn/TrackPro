package com.example.trackpro

import com.example.trackpro.screens.livemap.MapSkin
import com.example.trackpro.screens.livemap.miniStyleJson
import com.example.trackpro.screens.livemap.screenColors
import com.example.trackpro.screens.livemap.styleJson
import com.example.trackpro.theme.ThemeId
import com.example.trackpro.theme.ThemePalettes
import com.example.trackpro.theme.contrastRatio
import com.example.trackpro.theme.paletteFor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A skin's style is text built by hand, and MapLibre only says so at runtime when it is broken. */
class MapSkinTest {

    @Test
    fun `every skin is a well formed style with its own layer ids`() {
        val colors = MapSkin.entries.map { it.colorsIn(paletteFor(ThemeId.Default)) }
        for (json in colors.flatMap { listOf(it.styleJson(), it.miniStyleJson()) }) {
            val style = Json.parseToJsonElement(json).jsonObject
            val ids = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
            assertTrue(ids.isNotEmpty())
            assertEquals(ids.toString(), ids.size, ids.toSet().size)
        }
    }

    @Test
    fun `figures stay readable on every skin`() {
        // Standard is built from whichever theme is on, so it is checked in all of them.
        val looks = MapSkin.entries.filter { it != MapSkin.THEME }.map { it to ThemeId.Default } +
            ThemePalettes.keys.map { MapSkin.THEME to it }
        for ((skin, theme) in looks) {
            val name = "${skin.name} ${theme.key}"
            val palette = paletteFor(theme)
            val c = skin.colorsIn(palette).screenColors(palette)
            for (text in listOf(c.textPrimary, c.textMuted, c.danger)) {
                assertTrue("$name on card", contrastRatio(text, c.bgCard) >= 4.5f)
            }
            assertTrue("$name on ground", contrastRatio(c.textPrimary, c.bgDeep) >= 4.5f)
            assertTrue("$name needle", contrastRatio(c.accent, c.bgDeep) >= 3f)
        }
    }

    @Test
    fun `stepping through the skins visits each and comes back`() {
        val seen = generateSequence(MapSkin.THEME) { it.next() }.take(MapSkin.entries.size).toList()
        assertEquals(MapSkin.entries.toList(), seen)
        assertEquals(MapSkin.THEME, seen.last().next())
    }

    @Test
    fun `an unknown stored skin falls back to the theme's map`() {
        assertEquals(MapSkin.NEON, MapSkin.parse("NEON"))
        assertEquals(MapSkin.THEME, MapSkin.parse("GONE"))
        assertEquals(MapSkin.THEME, MapSkin.parse(null))
    }
}
