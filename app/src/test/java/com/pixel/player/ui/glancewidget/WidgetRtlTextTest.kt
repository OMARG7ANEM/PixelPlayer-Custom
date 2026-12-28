package com.pixel.player.ui.glancewidget

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WidgetRtlTextTest {

    @Test
    fun `detects Arabic, diacritics, and mixed RTL strings cleanly`() {
        assertTrue(containsRtlScript("إِنَّ اللَّهَ لَا يُغَيِّرُ مَا بِقَوْمٍ حَتَّىٰ يُغَيِّرُوا مَا بِأَنْفُسِهِمْ"))
        assertTrue(containsRtlScript("Sawt ul Irfaan | صَوْتُ العِرْفَان"))
        assertTrue(containsRtlScript("شريط المشغل"))
        assertTrue(containsRtlScript("שלום"))
    }

    @Test
    fun `leaves pure Latin, numeric, and symbol strings on native Glance Text`() {
        assertFalse(containsRtlScript("PixelPlayer"))
        assertFalse(containsRtlScript("Sawt ul Irfaan"))
        assertFalse(containsRtlScript("♪ 123 - Track 01"))
        assertFalse(containsRtlScript(""))
    }
}
