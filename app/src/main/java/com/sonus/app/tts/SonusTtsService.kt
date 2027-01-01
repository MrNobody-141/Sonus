package com.sonus.app.tts

import android.os.Bundle
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import com.sonus.app.SonusApp
import com.sonus.core.audio.AudioTrackPlayer
import com.sonus.core.common.AppResult
import com.sonus.core.model.Language
import com.sonus.core.model.SynthesisRequest as DomainSynthesisRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * System text-to-speech engine (ARCHITECTURE.md §8): when the user picks
 * Project Sonus in Android Settings › Text-to-speech output, every app's TTS
 * requests are spoken here with the *active voice* (a clone, unless they pick
 * a stock voice in Voice Manager). The framework calls are blocking by design,
 * so container/engine access is bridged with [runBlocking] on IO — the actual
 * synthesis work itself is the same streaming flow the in-app Speak screen uses.
 *
 * Voice naming: each catalog voice is exposed as a framework [Voice] whose name
 * is the domain voice id (`stock:nora`, `custom:<uuid>`), so Android's own
 * per-app voice choice resolves back to the right `.mtv`.
 */
class SonusTtsService : TextToSpeechService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var synthJob: Job? = null

    private val container by lazy { runBlocking { (application as SonusApp).containerDeferred.await() } }

    override fun onIsLanguageAvailable(lang: String, country: String, variant: String): Int {
        val code = lang.substringBefore("-").lowercase()
        if (Language.fromCode(code) == null) return TextToSpeech.LANG_NOT_SUPPORTED
        val supported = runBlocking {
            (container.engine.supportsLanguage(code) as? AppResult.Success)?.value ?: false
        }
        return if (supported) TextToSpeech.LANG_AVAILABLE else TextToSpeech.LANG_NOT_SUPPORTED
    }

    override fun onGetLanguage(): Array<String> =
        arrayOf(Language.ENGLISH.code, "US", "")

    override fun onLoadLanguage(lang: String, country: String, variant: String): Int =
        onIsLanguageAvailable(lang, country, variant)

    override fun onGetVoices(): MutableList<Voice> {
        val voices = runBlocking { container.voiceRepository.voices().first() }
        return voices.map { v ->
            Voice(
                v.id,
                java.util.Locale(v.language.code),
                Voice.QUALITY_HIGH,
                Voice.LATENCY_NORMAL,
                false,
                emptySet(),
            )
        }.toMutableList()
    }

    override fun onStop() {
        synthJob?.cancel()
        synthJob = null
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        val text = request.charSequenceText?.toString().orEmpty()
        if (text.isBlank()) { callback.done(); return }

        val rate = (request.speechRate / 100f).coerceIn(0.5f, 2.0f)
        val language = Language.fromCode(request.language.lowercase().substringBefore("-"))
            ?: Language.ENGLISH

        val jobDone = java.util.concurrent.CountDownLatch(1)
        var synthError = false

        synthJob = scope.launch {
            try {
                val all = container.voiceRepository.voices().first()
                val byName = request.voiceName?.let { name -> all.firstOrNull { it.id == name } }
                val selectedId = container.settingsRepository.selectedVoiceId.first()
                val voice = byName
                    ?: all.firstOrNull { it.id == selectedId }
                    ?: all.firstOrNull { it.language == language }
                    ?: all.firstOrNull()
                if (voice == null) { synthError = true; return@launch }

                if (callback.start(container.engine.sampleRate, android.media.AudioFormat.ENCODING_PCM_16BIT, 1) != 0) {
                    synthError = true; return@launch
                }
                val domainRequest = DomainSynthesisRequest(
                    voice = voice, text = text, language = language, speechRate = rate,
                )
                container.engine.synthesize(domainRequest).collect { result ->
                    when (result) {
                        is AppResult.Success -> {
                            val scaled = AudioTrackPlayer.timeScale(result.value, rate)
                            val pcm = AudioTrackPlayer.toPcm16(scaled)
                            callback.audioAvailable(pcm, 0, pcm.size)
                        }
                        is AppResult.Failure -> synthError = true
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // onStop() cancelled us — framework expects a quiet abort.
            } catch (e: Throwable) {
                synthError = true
            } finally {
                jobDone.countDown()
            }
        }

        jobDone.await()
        synthJob = null
        if (synthError) callback.error(TextToSpeech.ERROR_SYNTHESIS) else callback.done()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // SynthesisRequest extras we accept (utterance id passthrough is handled by the framework).
    internal fun extrasIgnored(bundle: Bundle?) = bundle
}
