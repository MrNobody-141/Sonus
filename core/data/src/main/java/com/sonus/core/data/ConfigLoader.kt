package com.sonus.core.data

import android.content.Context
import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.model.Language
import com.sonus.core.model.SpeechConfig
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Loads `assets/config.json` into [SpeechConfig].
 *
 * The expected shape is the user's supplied file:
 * ```json
 * { "name": "NeuTTS Mini 1", "backbone": "…gguf", "decoder": "…gguf",
 *   "voice_encoder": "…gguf", "sample_rate": 24000,
 *   "languages": ["en", "fr", …] }
 * ```
 * `voice_encoder` is added to the repo copy of the file because the on-disk
 * encoder file exists and cloning needs its name; everything else is verbatim.
 * Unknown language codes are ignored with a log-free drop (config is authoritative
 * for the build it ships with — see ARCHITECTURE.md §9).
 */
class ConfigLoader(
    context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext

    suspend fun load(assetName: String = "config.json"): AppResult<SpeechConfig> =
        withContext(dispatchers.io) {
            runCatching {
                val json = JSONObject(appContext.assets.open(assetName).bufferedReader().use { it.readText() })
                val languages = mutableListOf<Language>()
                val arr = json.optJSONArray("languages")
                if (arr != null) for (i in 0 until arr.length()) {
                    Language.fromCode(arr.optString(i))?.let { languages += it }
                }
                AppResult.Success(
                    SpeechConfig(
                        modelName = json.optString("name", "NeuTTS Mini 1"),
                        backboneFile = json.getString("backbone"),
                        decoderFile = json.getString("decoder"),
                        voiceEncoderFile = json.optString("voice_encoder", "neutts-voice-encoder-q8_0.gguf"),
                        sampleRate = json.optInt("sample_rate", 24000),
                        languages = languages.ifEmpty { listOf(Language.ENGLISH) },
                    ),
                )
            }.getOrElse {
                AppResult.Failure(AppError.StorageError("config.json unreadable: ${it.message}"))
            }
        }
}
