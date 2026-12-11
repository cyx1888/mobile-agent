package com.notiradar.app.ui

import com.notiradar.app.data.DigestTokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsDisplayTest {
    @Test
    fun estimatesCostsFromBothConfiguredRates() {
        val usage = DigestTokenUsage(prompt = 1_000_000L, completion = 500_000L)
        assertEquals("3.250000", estimatedCost(usage, prompt = 1.25, completion = 4.0))
        assertNull(estimatedCost(usage, prompt = null, completion = 4.0))
    }

    @Test
    fun choosesGuidanceUsingBrandAsWellAsManufacturer() {
        assertEquals("小米 / Redmi", deviceGuide("Xiaomi", "Redmi").name)
        assertEquals("华为 / 荣耀", deviceGuide("HONOR", "").name)
        assertEquals("OPPO / 一加 / realme", deviceGuide("OnePlus", "OPPO").name)
        assertEquals("vivo / iQOO", deviceGuide("VIVO", "iQOO").name)
    }
}
