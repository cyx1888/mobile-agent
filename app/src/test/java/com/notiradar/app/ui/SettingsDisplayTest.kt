package com.notiradar.app.ui

import com.notiradar.app.domain.DigestProvider
import com.notiradar.app.domain.DigestSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDisplayTest {
    @Test
    fun recognizesCustomEndpointsEvenWhenTheModelMatchesAPreset() {
        val provider = DigestProvider.DEEPSEEK
        val settings = DigestSettings(baseUrl = provider.baseUrl + "/", model = provider.model)
        assertEquals(provider, DigestProvider.matching(settings))
        assertEquals(DigestProvider.CUSTOM, DigestProvider.matching(settings.copy(baseUrl = "https://example.org/v1")))
        assertEquals(DigestProvider.CUSTOM, DigestProvider.matching(settings.copy(model = "another-model")))
    }

    @Test
    fun choosesGuidanceUsingBrandAsWellAsManufacturer() {
        assertEquals("小米 / Redmi", deviceGuide("Xiaomi", "Redmi").name)
        assertEquals("华为 / 荣耀", deviceGuide("HONOR", "").name)
        assertEquals("OPPO / 一加 / realme", deviceGuide("OnePlus", "OPPO").name)
        assertEquals("vivo / iQOO", deviceGuide("VIVO", "iQOO").name)
    }
}
