package com.sonus.core.audio

import com.sonus.core.common.AppResult

/**
 * Speaker output port (ARCHITECTURE.md §7). The implementation streams into an
 * [android.media.AudioTrack]; this interface keeps features testable (a fake can
 * record what would have been played) and lets the system TTS service bypass the
 * speaker entirely (it writes PCM to the framework callback instead).
 */
interface AudioPlayer {
    /** Feed one synthesized buffer (mono float [-1,1] at [sampleRate] Hz). Suspends until accepted. */
    suspend fun write(samples: FloatArray, sampleRate: Int, speechRate: Float = 1.0f): AppResult<Unit>

    /** Discard buffered audio and stop immediately (user pressed Stop / new job started). */
    fun flush()

    /** Release the underlying track. The player may recreate it on next [write]. */
    fun close()
}
