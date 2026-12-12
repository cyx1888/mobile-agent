package com.notiradar.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDisplayTest {
    @Test
    fun choosesGuidanceUsingBrandAsWellAsManufacturer() {
        assertEquals("小米 / Redmi", deviceGuide("Xiaomi", "Redmi").name)
        assertEquals("华为 / 荣耀", deviceGuide("HONOR", "").name)
        assertEquals("OPPO / 一加 / realme", deviceGuide("OnePlus", "OPPO").name)
        assertEquals("vivo / iQOO", deviceGuide("VIVO", "iQOO").name)
    }
}
