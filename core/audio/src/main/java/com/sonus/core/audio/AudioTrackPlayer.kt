package com.sonus.core.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * [AudioPlayer] over [AudioTrack] in streaming mode: audio starts on the first
 * chunk instead of waiting for a whole utterance (ARCHITECTURE.md §7).
 *
 * `speechRate` is applied with a simple pitch-preserving linear-interpolation
 * time-scale so 0.5x–2x sounds like tempo, not chipmunk pitch. Buffer sizes are
 * the platform minimums — the track, not us, is the jitter buffer.
 */
class AudioTrackPlayer(
    private val dispatchers: DispatcherProvider,
) : AudioPlayer {

    private val mutex = Mutex()
    private var track: AudioTrack? = null
    private var trackRate = -1

    override suspend fun write(samples: FloatArray, sampleRate: Int, speechRate: Float): AppResult<Unit> =
        withContext(dispatchers.inference) {
            mutex.withLock {
                val t = ensureTrack(sampleRate)
                    ?: return@withContext AppResult.Failure(AppError.StorageError("Could not open audio output"))
                val pcm = toPcm16(timeScale(samples, speechRate.coerceIn(0.5f, 2.0f)))
                val written = t.write(pcm, 0, pcm.size, AudioTrack.WRITE_MODE_STREAM)
                if (written < 0) AppResult.Failure(AppError.StorageError("AudioTrack write failed ($written)"))
                else AppResult.Success(Unit)
            }
        }

    override fun flush() {
        track?.run { pause(); flush(); play() }
    }

    override fun close() {
        track?.release(); track = null; trackRate = -1
    }

    private fun ensureTrack(sampleRate: Int): AudioTrack? {
        track?.let { if (trackRate == sampleRate && it.playState == AudioTrack.PLAYSTATE_PLAYING) return it }
        track?.release()
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return null
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setLegacyStreamType(AudioManager.STREAM_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .also { it.play(); track = it; trackRate = sampleRate }
    }

    companion object {
        /** Float [-1,1] -> little-endian PCM16 bytes. Pure function — unit-testable without Android. */
        fun toPcm16(samples: FloatArray): ByteArray {
            val out = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                val v = (s.coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort()
                out.putShort(v)
            }
            return out.array()
        }

        /**
         * Pitch-preserving tempo change by linear interpolation (resample).
         * rate > 1 => shorter/faster. Quality is adequate for speech at 0.5x–2x and
         * keeps this module dependency-free; a WSOLA upgrade is contained here.
         */
        fun timeScale(samples: FloatArray, rate: Float): FloatArray {
            if (samples.isEmpty() || rate == 1.0f) return samples
            val outSize = (samples.size / rate).toInt().coerceAtLeast(1)
            val out = FloatArray(outSize)
            for (i in 0 until outSize) {
                val pos = i * rate
                val i0 = pos.toInt().coerceAtMost(samples.size - 1)
                val i1 = (i0 + 1).coerceAtMost(samples.size - 1)
                val frac = pos - i0
                out[i] = samples[i0] * (1f - frac) + samples[i1] * frac
            }
            return out
        }
    }
}
