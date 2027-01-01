package com.sonus.core.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A captured/imported recording, normalised to mono float samples for the voice encoder. */
data class Recording(val samples: FloatArray, val sampleRate: Int) {
    val durationSeconds: Float get() = if (sampleRate > 0) samples.size.toFloat() / sampleRate else 0f
    override fun equals(other: Any?): Boolean =
        other is Recording && sampleRate == other.sampleRate && samples.contentEquals(other.samples)
    override fun hashCode(): Int = 31 * sampleRate + samples.contentHashCode()
}

/**
 * Microphone + file-input port for cloning (ARCHITECTURE.md §7). Two sources feed
 * the same [Recording] type so the clone flow has one code path:
 *  - [record] — live mic capture as a [Flow] of level-metered buffers + final result
 *    is not used; the flow emits buffers and the collector keeps them (streaming UI).
 *  - [decodeWav] — imported WAV (PCM16/PCM8/float32, mono or stereo-downmixed).
 */
interface AudioCapture {
    fun record(sampleRate: Int = 24_000): Flow<FloatArray>
    suspend fun decodeWav(input: InputStream): AppResult<Recording>
}

/** [AudioRecord]-backed capture. Requires RECORD_AUDIO (checked by the caller/feature). */
class MicrophoneCapture(private val dispatchers: DispatcherProvider) : AudioCapture {

    override fun record(sampleRate: Int): Flow<FloatArray> = flow {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT,
        )
        require(minBuf > 0) { "Unsupported recording format" }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC, sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, minBuf * 2,
        )
        try {
            val buf = FloatArray(sampleRate / 10) // 100 ms blocks: smooth meter + low latency
            recorder.startRecording()
            while (currentCoroutineContext().isActive) {
                val n = recorder.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (n > 0) emit(if (n == buf.size) buf.copyOf() else buf.copyOf(n))
                else break
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
    }.flowOn(dispatchers.io)

    override suspend fun decodeWav(input: InputStream): AppResult<Recording> =
        WavDecoder.decode(input)
}

/**
 * Minimal WAV reader (PCM16 / PCM8 / float32 / PCM24, mono or stereo).
 * Deliberately dependency-free; MP3/other codecs are NOT decoded here — import UI
 * restricts to WAV, and anything else fails with a clear [com.sonus.core.common.AppError].
 * (A MediaCodec path can be added behind [AudioCapture] later without UI changes.)
 */
internal object WavDecoder {

    suspend fun decode(input: InputStream): AppResult<Recording> {
        val bytes = input.readBytes()
        if (bytes.size < 44 || bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) != "RIFF") {
            return AppResult.Failure(com.sonus.core.common.AppError.InvalidAudio("Not a WAV file"))
        }
        var channels = 1; var sampleRate = 24_000; var bits = 16; var format = 1
        var dataStart = -1; var dataLen = 0
        var i = 12
        while (i + 8 <= bytes.size) {
            val id = bytes.copyOfRange(i, i + 4).toString(Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            when (id) {
                "fmt " -> {
                    format = ByteBuffer.wrap(bytes, i + 8, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                    channels = ByteBuffer.wrap(bytes, i + 10, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceAtLeast(1)
                    sampleRate = ByteBuffer.wrap(bytes, i + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    bits = ByteBuffer.wrap(bytes, i + 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
                }
                "data" -> { dataStart = i + 8; dataLen = minOf(size, bytes.size - dataStart) }
            }
            i += 8 + size + (size % 2)
        }
        if (dataStart < 0 || dataLen <= 0) {
            return AppResult.Failure(com.sonus.core.common.AppError.InvalidAudio("WAV has no audio data"))
        }
        val bytesPerSample = (bits + 7) / 8
        val frames = dataLen / (bytesPerSample * channels)
        val out = FloatArray(frames)
        val bb = ByteBuffer.wrap(bytes, dataStart, dataLen).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until frames) {
            var sum = 0f
            for (ch in 0 until channels) {
                sum += when {
                    format == 3 && bits == 32 -> bb.getFloat(f * bytesPerSample * channels + ch * 4)
                    bits == 16 -> bb.getShort(f * bytesPerSample * channels + ch * 2) / 32768f
                    bits == 24 -> {
                        val o = f * bytesPerSample * channels + ch * 3
                        val v = (bytes[dataStart + o].toInt() and 0xFF) or
                            ((bytes[dataStart + o + 1].toInt() and 0xFF) shl 8) or
                            (bytes[dataStart + o + 2].toInt() shl 16)
                        v / 8388608f
                    }
                    bits == 8 -> (bytes[dataStart + f * channels + ch].toInt() and 0xFF).let { (it - 128) / 128f }
                    else -> return AppResult.Failure(
                        com.sonus.core.common.AppError.InvalidAudio("Unsupported WAV bits-per-sample: $bits"))
                }
            }
            out[f] = sum / channels
        }
        return AppResult.Success(Recording(out, sampleRate))
    }
}
