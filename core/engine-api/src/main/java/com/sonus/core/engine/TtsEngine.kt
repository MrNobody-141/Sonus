package com.sonus.core.engine

import com.sonus.core.common.AppResult
import com.sonus.core.model.CloneRequest
import com.sonus.core.model.SynthesisRequest
import com.sonus.core.model.Voice
import kotlinx.coroutines.flow.Flow

/**
 * The speech-engine port (ARCHITECTURE.md §4). Features and the system TTS service
 * talk only to this interface; the NeuTTS implementation lives in `:core:engine-neutts`
 * and can be swapped (another model/runtime) without touching UI or features.
 *
 * Threading contract: implementations serialize calls internally (upstream speaks
 * one call at a time per model), stream audio as a [Flow] of 24 kHz mono float
 * samples in [-1, 1], and honour coroutine cancellation between chunks.
 */
interface TtsEngine {
    /** True once model files are loaded and synthesis/cloning can run. */
    val isReady: Flow<Boolean>

    /** Sample rate of streamed audio (from config; 24000 for NeuTTS Mini 1). */
    val sampleRate: Int

    /** Load model files if needed. Idempotent; safe to call from every screen entry point. */
    suspend fun ensureLoaded(): AppResult<Unit>

    /** Whether the loaded model build speaks [languageCode] (ISO 639-1, e.g. "en", "en-GB"). */
    suspend fun supportsLanguage(languageCode: String): AppResult<Boolean>

    /**
     * Synthesize [SynthesisRequest.text] in the request's voice, streaming PCM.
     * Implementations chunk long text themselves (see `:core:text`); the Flow
     * completes when the last chunk is emitted. Cancelling collection stops speech.
     */
    fun synthesize(request: SynthesisRequest): Flow<AppResult<FloatArray>>

    /**
     * Create a cloned voice from a recording: runs the voice encoder and writes
     * the `.mtv` into app-private storage via the data layer's file contract.
     * Returns the stored file name + human-readable quality warnings (short/long/
     * noisy/echo…) so the clone UI can explain, not just fail.
     */
    suspend fun createVoice(request: CloneRequest, outputFileName: String): AppResult<CloneVoiceResult>
}

/** Outcome of [TtsEngine.createVoice]: where the `.mtv` went and what the user should know. */
data class CloneVoiceResult(
    val fileName: String,
    val warnings: List<String>,
)
