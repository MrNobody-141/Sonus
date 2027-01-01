package com.sonus.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-math contract for the speaker path (no Android device needed). */
class AudioTrackPlayerMathTest {

    @Test fun `pcm16 conversion clamps and scales`() {
        val bytes = AudioTrackPlayer.toPcm16(floatArrayOf(0f, 1f, -1f, 2f))
        assertEquals(8, bytes.size)
        assertArrayEquals(0, bytes[1].toInt())                    // 0 -> 0x0000
        assertEquals(Short.MAX_VALUE, shortAt(bytes, 1).toInt())  // 1 -> 0x7FFF
        assertEquals(Short.MIN_VALUE.toInt() + 1, shortAt(bytes, 2).toInt()) // -1 -> -0x7FFF
        assertEquals(Short.MAX_VALUE, shortAt(bytes, 3).toInt())  // clamped
    }

    @Test fun `timeScale at 1x is identity`() {
        val input = floatArrayOf(0.1f, -0.2f, 0.3f)
        assertTrue(input.contentEquals(AudioTrackPlayer.timeScale(input, 1.0f)))
    }

    @Test fun `timeScale 2x halves length, 0_5x doubles it`() {
        val input = FloatArray(1000) { 0.5f }
        assertEquals(500, AudioTrackPlayer.timeScale(input, 2.0f).size)
        assertEquals(2000, AudioTrackPlayer.timeScale(input, 0.5f).size)
    }

    private fun shortAt(bytes: ByteArray, sampleIndex: Int): Short {
        val lo = bytes[sampleIndex * 2].toInt() and 0xFF
        val hi = bytes[sampleIndex * 2 + 1].toInt()
        return ((hi shl 8) or lo).toShort()
    }
}
