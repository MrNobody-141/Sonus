package com.sonus.core.model

/**
 * Parsed form of `assets/config.json` (the file supplied with the models).
 *
 * This is the single source of truth for model wiring: file names, sample rate and
 * the supported-language set are read from config, never hard-coded in the engine.
 * Adding a language later = ship its front-end data + list it here (ARCHITECTURE.md §9).
 *
 * `voiceEncoder` is only needed while *creating* a cloned voice; synthesis needs
 * backbone + decoder only (upstream `neutts.h`).
 */
data class SpeechConfig(
    val modelName: String,
    val backboneFile: String,
    val decoderFile: String,
    val voiceEncoderFile: String,
    val sampleRate: Int,
    val languages: List<Language>,
) {
    fun language(code: String): Language? = languages.firstOrNull { it.code == code }
}

/** ISO 639-1 language supported by the model build. [displayName] is for UI; [code] goes to the engine. */
enum class Language(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    FRENCH("fr", "French"),
    GERMAN("de", "German"),
    SPANISH("es", "Spanish"),
    PORTUGUESE("pt", "Portuguese"),
    ITALIAN("it", "Italian"),
    KOREAN("ko", "Korean"),
    CHINESE("zh", "Chinese"),
    JAPANESE("ja", "Japanese");

    companion object {
        fun fromCode(code: String): Language? = entries.firstOrNull { it.code == code }
    }
}
