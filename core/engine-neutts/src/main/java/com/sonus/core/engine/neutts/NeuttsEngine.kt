package com.sonus.core.engine.neutts

import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.engine.CloneVoiceResult
import com.sonus.core.engine.TtsEngine
import com.sonus.core.model.CloneRequest
import com.sonus.core.model.SpeechConfig
import com.sonus.core.model.SynthesisRequest
import com.sonus.core.text.TextChunker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [TtsEngine] backed by the upstream NeuTTS runtime via JNI (ARCHITECTURE.md §6–7).
 *
 *  - Serialized native calls: upstream allows one call at a time per model, so a
 *    [Mutex] guards every native invocation.
 *  - Long text: chunked with [TextChunker] (one native call speaks ≤ ~30 s) and
 *    streamed block-by-block to the collector.
 *  - Cancellation: the JNI callback checks an [AtomicBoolean]; on cancel it
 *    returns false, which tells the native side to stop producing audio.
 *  - Voice handles are opened per job and closed after (close order: voice, then
 *    model). Caching the active voice is a contained optimisation in this class.
 */
class NeuttsEngine(
    private val config: SpeechConfig,
    private val extractor: AssetExtractor,
    private val dispatchers: DispatcherProvider,
) : TtsEngine {

    override val sampleRate: Int get() = config.sampleRate

    private val _ready = MutableStateFlow(false)
    override val isReady: StateFlow<Boolean> = _ready

    private val callMutex = Mutex()
    @Volatile private var paths: EnginePaths? = null
    @Volatile private var modelPtr: Long = 0L

    override suspend fun ensureLoaded(): AppResult<Unit> {
        if (modelPtr != 0L) return AppResult.Success(Unit)
        return withContext(dispatchers.inference) {
            callMutex.withLock {
                if (modelPtr != 0L) return@withLock AppResult.Success(Unit)
                val p = when (val r = extractor.extract(config)) {
                    is AppResult.Failure -> return@withLock r
                    is AppResult.Success -> r.value
                }
                paths = p
                val ptr = NeuttsNative.nativeModelOpen(
                    p.backbone.absolutePath, p.decoder.absolutePath, p.dataDir.absolutePath, 0,
                )
                if (ptr == 0L) {
                    AppResult.Failure(AppError.EngineUnavailable("Model failed to open: ${NeuttsNative.nativeLastError()}"))
                } else {
                    modelPtr = ptr
                    _ready.value = true
                    AppResult.Success(Unit)
                }
            }
        }
    }

    override suspend fun supportsLanguage(languageCode: String): AppResult<Boolean> =
        when (val r = ensureLoaded()) {
            is AppResult.Failure -> r
            is AppResult.Success -> withContext(dispatchers.inference) {
                callMutex.withLock {
                    AppResult.Success(NeuttsNative.nativeSupportsLanguage(modelPtr, languageCode))
                }
            }
        }

    override fun synthesize(request: SynthesisRequest): Flow<AppResult<FloatArray>> = flow {
        val loaded = ensureLoaded()
        if (loaded is AppResult.Failure) { emit(loaded); return@flow }
        val p = paths ?: run { emit(AppResult.Failure(AppError.EngineNotReady())); return@flow }
        val voiceFile = File(p.voicesDir, request.voice.fileName)
        if (!voiceFile.exists()) {
            emit(AppResult.Failure(AppError.VoiceNotFound(request.voice.fileName))); return@flow
        }

        callMutex.withLock {
            var voicePtr = 0L
            try {
                voicePtr = NeuttsNative.nativeVoiceOpen(
                    modelPtr, voiceFile.absolutePath, request.voice.transcript, request.language.code,
                )
                if (voicePtr == 0L) {
                    emit(AppResult.Failure(AppError.InvalidVoice(NeuttsNative.nativeLastError())))
                    return@withLock
                }
                for (chunk in TextChunker.chunk(request.text)) {
                    if (!currentCoroutineContext().isActive) break
                    val failure = synthesizeChunk(chunk, request, voicePtr) { emit(it) }
                    if (failure != null) { emit(failure); break }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emit(AppResult.Failure(AppError.Unknown(e.message ?: "synthesis failed")))
            } finally {
                if (voicePtr != 0L) NeuttsNative.nativeVoiceClose(voicePtr)
            }
        }
    }.flowOn(dispatchers.inference)

    /**
     * One native streaming call for [text]. Blocks arrive on the native thread and
     * are forwarded through a channel to [emit] on the collecting coroutine.
     * Returns a failure to emit, or null on success.
     */
    private suspend fun synthesizeChunk(
        text: String,
        request: SynthesisRequest,
        voicePtr: Long,
        emit: suspend (AppResult<FloatArray>) -> Unit,
    ): AppResult.Failure? {
        val stopped = AtomicBoolean(false)
        val channel = Channel<FloatArray>(capacity = 64)
        val callback = NeuttsNative.AudioStreamCallback { pcm ->
            if (stopped.get()) false else channel.trySend(pcm.copyOf()).isSuccess
        }
        var status = NeuttsNative.ERR_INTERNAL
        try {
            kotlinx.coroutines.coroutineScope {
                val nativeCall = async {
                    NeuttsNative.nativeSynthesizeStream(
                        modelPtr, voicePtr, text, request.language.code, request.seed, callback, null,
                    )
                }
                try {
                    for (block in channel) {
                        emit(AppResult.Success(block))
                        if (!currentCoroutineContext().isActive) stopped.set(true)
                    }
                } catch (e: CancellationException) {
                    stopped.set(true)
                    throw e
                } finally {
                    // Native finishes promptly once the callback returns false;
                    // if it already finished, await() returns immediately.
                    status = runCatching { nativeCall.await() }.getOrDefault(status)
                    channel.close()
                }
            }
        } catch (e: CancellationException) {
            stopped.set(true)
            channel.close()
            throw e
        }
        return if (status == NeuttsNative.OK) null else AppResult.Failure(
            if (status == NeuttsNative.ERR_UNSUPPORTED_LANGUAGE) {
                AppError.UnsupportedLanguage(request.language.code)
            } else {
                AppError.EngineUnavailable("${NeuttsNative.statusName(status)}: ${NeuttsNative.nativeLastError()}")
            },
        )
    }

    override suspend fun createVoice(request: CloneRequest, outputFileName: String): AppResult<CloneVoiceResult> {
        val loaded = ensureLoaded()
        if (loaded is AppResult.Failure) return loaded
        val p = paths ?: return AppResult.Failure(AppError.EngineNotReady())
        if (!p.voiceEncoder.exists()) {
            return AppResult.Failure(AppError.EngineUnavailable("Voice encoder missing: ${p.voiceEncoder.name}"))
        }
        return withContext(dispatchers.inference) {
            callMutex.withLock {
                val outFile = File(p.voicesDir, outputFileName)
                val warnings = IntArray(1)
                val status = NeuttsNative.nativeVoiceCreateEx(
                    modelPtr, p.voiceEncoder.absolutePath, request.samples, request.sampleRate,
                    request.transcript, request.language.code, outFile.absolutePath, warnings,
                )
                if (status != NeuttsNative.OK) {
                    AppResult.Failure(
                        AppError.InvalidVoice("${NeuttsNative.statusName(status)}: ${NeuttsNative.nativeLastError()}"),
                    )
                } else {
                    AppResult.Success(CloneVoiceResult(outputFileName, NeuttsNative.formatWarnings(warnings[0])))
                }
            }
        }
    }
}
