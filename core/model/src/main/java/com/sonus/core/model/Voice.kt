package com.sonus.core.model

/**
 * A speakable voice — the unit every feature exchanges.
 *
 * Two kinds exist:
 *  - [Origin.STOCK]: bundled `.mtv` + transcript from upstream `voices.json`.
 *  - [Origin.CUSTOM]: created on-device by cloning; the `.mtv` lives in app-private
 *    storage and its metadata/transcript are persisted by `:core:data`.
 *
 * [fileName] is resolved to an absolute path by the data layer before the engine
 * sees it — features never handle paths.
 */
data class Voice(
    val id: String,
    val displayName: String,
    val language: Language,
    val transcript: String,
    val origin: Origin,
    val fileName: String,
    val createdAtEpochMs: Long = 0L,
) {
    enum class Origin { STOCK, CUSTOM }
}

/**
 * Everything needed to create a cloned voice (ARCHITECTURE.md §7, clone flow).
 * [samples] are mono float samples in [-1, 1] at [sampleRate] Hz (engine accepts
 * 8–192 kHz; 24 kHz is what the recorder produces). Domain rule from upstream:
 * 3–20 s of speech, 5–8 s sounds most like the speaker — enforced/ warned in the
 * clone feature, not here.
 */
data class CloneRequest(
    val displayName: String,
    val language: Language,
    val transcript: String,
    val samples: FloatArray,
    val sampleRate: Int,
) {
    // FloatArray needs explicit equality; data-class default would be referential.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CloneRequest) return false
        return displayName == other.displayName && language == other.language &&
            transcript == other.transcript && sampleRate == other.sampleRate &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var r = displayName.hashCode()
        r = 31 * r + language.hashCode()
        r = 31 * r + transcript.hashCode()
        r = 31 * r + sampleRate
        r = 31 * r + samples.contentHashCode()
        return r
    }
}

/** Parameters of one synthesis job. [seed] 0 = engine default; same seed is reproducible per upstream docs. */
data class SynthesisRequest(
    val voice: Voice,
    val text: String,
    val language: Language = voice.language,
    val speechRate: Float = 1.0f,
    val seed: Long = 0L,
)
