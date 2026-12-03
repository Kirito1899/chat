package dev.securemessenger.data.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceWaveformTest {
    @Test
    fun waveform_preserves_peaks_and_limits_bar_count() {
        val waveform = downsampleWaveform((0 until 96).map { if (it == 47) 100 else 10 }, 48)

        assertEquals(48, waveform.size)
        assertEquals(100, waveform.max())
        assertTrue(waveform.all { it in 4..100 })
    }

    @Test
    fun empty_waveform_has_visible_neutral_bars() {
        assertEquals(List(48) { 4 }, downsampleWaveform(emptyList()))
    }
}
