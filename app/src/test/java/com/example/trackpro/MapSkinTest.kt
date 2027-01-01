package com.example.trackpro

import com.example.trackpro.screens.livemap.MapSkin
import com.example.trackpro.screens.livemap.screenColors
import com.example.trackpro.screens.livemap.styleJson
import com.example.trackpro.theme.ThemeId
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
        for (skin in MapSkin.entries) {
            val style = Json.parseToJsonElement((skin.colors ?: continue).styleJson()).jsonObject
            val ids = style.getValue("layers").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
            assertTrue(skin.name, ids.isNotEmpty())
            assertEquals(skin.name, ids.size, ids.toSet().size)
        }
    }

    @Test
    fun `figures stay readable on every skin`() {
        for (skin in MapSkin.entries) {
            val c = (skin.colors ?: continue).screenColors(paletteFor(ThemeId.Default))
            for (text in listOf(c.textPrimary, c.textMuted, c.deltaGood, c.danger)) {
                assertTrue("${skin.name} on card", contrastRatio(text, c.bgCard) >= 4.5f)
                assertTrue("${skin.name} on ground", contrastRatio(text, c.bgDeep) >= 4.5f)
            }
            assertTrue("${skin.name} dial", contrastRatio(c.seriesPrimary, c.bgElevated) >= 2f)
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
