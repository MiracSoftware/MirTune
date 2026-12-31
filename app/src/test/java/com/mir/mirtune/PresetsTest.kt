package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetsTest {
    private val own = Settings(bass = 0.4f, floorHz = 110f, sources = 3, spatial = 1f, usage = Usage.FILM)

    @Test fun savedPresetKeepsAllSettings() {
        val list = emptyList<SavedPreset>().save("Akşam", own)
        val back = decodePresets(encodePresets(list))
        assertEquals(list, back)
        val applied = Settings(musicMode = "808").load(back[0])
        assertTrue(applied.matches(back[0]))
        assertEquals("808", applied.musicMode)
        assertEquals(110f, applied.floorHz, 0f)
    }

    @Test fun oldSavedLinesAndModesAreRead() {
        val old = "a|" + encodeGains(List(10) { 1f }) + "|0.5|75|100|-2|false|false|MUZIK|false|0"
        assertTrue(decodePresets(old).single().settings.isCustom())
        val list = emptyList<SavedPreset>().save("m", own.copy(mode = "Sinema", kickStyle = 2, subLo = 38f, subHi = 50f))
        assertEquals(list, decodePresets(encodePresets(list)))
        // 2.2 kaydı: akıllı bas atlanır, kick ve 808 kaynaklara çevrilir.
        val v22 = old.replace("|false|false|MUZIK|false|0", "|true|false|MUZIK|false|0|808|1.0|0.5|0.9|2|40|1|500|0.3")
        val s = decodePresets(v22).single().settings
        assertEquals(Source.KICK.bit or Source.SUB.bit, s.sources)
        assertEquals("808", s.mode)
        assertEquals(0.9f, s.vibe, 0f)
        assertEquals(2, s.kickStyle)
    }

    @Test fun saveRenameAndDelete() {
        var list = emptyList<SavedPreset>().save("a|b", own).save("İki", own)
        assertEquals("a b", list[0].name)
        list = list.save("İki", Settings())
        assertEquals(2, list.size)
        assertEquals(0f, list[1].settings.bass, 0f)
        assertEquals(list, list.rename("İki", "a b"))
        assertEquals("Üç", list.rename("İki", "Üç")[1].name)
        assertEquals(1, list.delete("İki").size)
        assertEquals(list, list.save("  ", own))
        assertTrue(decodePresets("bozuk\n").isEmpty())
    }

    @Test fun spatialOnlySplitsChannelsAboveTheBass() {
        val off = engineParams(Settings(bass = 0.8f))
        assertEquals(off.bandGainsDb, off.rightGainsDb)
        val on = engineParams(Settings(bass = 0.8f, spatial = 1f))
        BAND_EDGES.indices.forEach {
            if (BAND_EDGES[it] <= 420f) assertEquals(on.bandGainsDb[it], on.rightGainsDb[it], 0f)
            else assertTrue(on.bandGainsDb[it] != on.rightGainsDb[it])
        }
        assertEquals(off.limiterDb, on.limiterDb, 0f)
    }
}
