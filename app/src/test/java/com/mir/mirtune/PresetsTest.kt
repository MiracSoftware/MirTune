package com.mir.mirtune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetsTest {
    private val own = Settings(bass = 0.4f, floorHz = 110f, smart = true, spatial = 1f, usage = Usage.FILM)

    @Test fun savedPresetKeepsAllSettings() {
        val list = emptyList<SavedPreset>().save("Akşam", own)
        val back = decodePresets(encodePresets(list))
        assertEquals(list, back)
        val applied = Settings(customBass = 0.7f).load(back[0])
        assertTrue(applied.matches(back[0]))
        assertEquals(0.7f, applied.customBass, 0f)
        assertEquals(110f, applied.floorHz, 0f)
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
