package com.sonus.app.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.sonus.app.R
import com.sonus.app.SonusApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Framework handshake activities for the system TTS engine (ARCHITECTURE.md §8).
 * `CHECK_TTS_DATA` tells Android which locales have voice data; `GET_SAMPLE_TEXT`
 * supplies the "listen to an example" line. Both are fire-and-finish, no UI.
 */
class CheckVoiceDataActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread {
            val result = runBlocking {
                val container = (application as SonusApp).containerDeferred.await()
                val voices = container.voiceRepository.voices().first()
                val locales = voices.map { Locale.forLanguageTag(it.language.code).toString() }.distinct()
                Intent().apply {
                    putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, ArrayList(locales))
                    putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, arrayListOf())
                }
            }
            setResult(RESULT_OK, result)
            finish()
        }.start()
    }
}

class GetSampleTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent().putExtra(
            TextToSpeech.Engine.EXTRA_SAMPLE_TEXT,
            getString(R.string.sample_text),
        )
        setResult(RESULT_OK, intent)
        finish()
    }
}
