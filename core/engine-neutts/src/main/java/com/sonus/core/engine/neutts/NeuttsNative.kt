package com.sonus.core.engine.neutts

/**
 * JNI surface for `libneutts.so` (upstream Neuphonic runtime, `runtime/include/neutts.h`)
 * plus our `libsonus_jni.so` bridge (see `cpp/sonus_jni.c`).
 *
 * Signatures mirror the C API 1:1. Pointers cross as [Long] (0 = null) — the
 * *only* place raw pointers exist is this module; everything above sees
 * [com.sonus.core.engine.TtsEngine]. Status codes match `neutts_status`.
 */
object NeuttsNative {

    const val OK = 0
    const val ERR_INVALID_ARG = 1
    const val ERR_NOT_FOUND = 2
    const val ERR_INVALID_MODEL = 3
    const val ERR_INVALID_VOICE = 4
    const val ERR_UNSUPPORTED_LANGUAGE = 5
    const val ERR_OUT_OF_MEMORY = 6
    const val ERR_INTERNAL = 7

    // NEUTTS_VOICE_WARN_* bits (upstream neutts.h)
    const val WARN_SHORT = 1 shl 0
    const val WARN_LONG = 1 shl 1
    const val WARN_EDGE_NOISE = 1 shl 2
    const val WARN_TIMING = 1 shl 3
    const val WARN_TRANSCRIPT = 1 shl 4
    const val WARN_NOISY = 1 shl 5
    const val WARN_PHONE = 1 shl 6
    const val WARN_ECHO = 1 shl 7

    /** Called on the synthesis thread with each PCM block. Return false to stop streaming. */
    fun interface AudioStreamCallback {
        fun onAudio(pcm: FloatArray): Boolean
    }

    init {
        // Order matters: the bridge links against libneutts.
        System.loadLibrary("neutts")
        System.loadLibrary("sonus_jni")
    }

    @JvmStatic external fun nativeVersion(): String
    @JvmStatic external fun nativeLastError(): String
    @JvmStatic external fun nativeSampleRate(): Int

    @JvmStatic external fun nativeModelOpen(backbonePath: String, decoderPath: String, dataDir: String?, nThreads: Int): Long
    @JvmStatic external fun nativeModelClose(modelPtr: Long)
    @JvmStatic external fun nativeSupportsLanguage(modelPtr: Long, language: String): Boolean

    @JvmStatic external fun nativeVoiceOpen(modelPtr: Long, voicePath: String, transcript: String, language: String): Long
    @JvmStatic external fun nativeVoiceClose(voicePtr: Long)

    @JvmStatic external fun nativeVoiceCreateEx(
        modelPtr: Long, encoderPath: String, samples: FloatArray, sampleRate: Int,
        transcript: String, language: String, outPath: String, outWarnings: IntArray?,
    ): Int

    @JvmStatic external fun nativeSynthesizeStream(
        modelPtr: Long, voicePtr: Long, text: String, language: String, seed: Long,
        callback: AudioStreamCallback, outCutShort: BooleanArray?,
    ): Int

    fun statusName(status: Int): String = when (status) {
        OK -> "OK"; ERR_INVALID_ARG -> "INVALID_ARG"; ERR_NOT_FOUND -> "NOT_FOUND"
        ERR_INVALID_MODEL -> "INVALID_MODEL"; ERR_INVALID_VOICE -> "INVALID_VOICE"
        ERR_UNSUPPORTED_LANGUAGE -> "UNSUPPORTED_LANGUAGE"; ERR_OUT_OF_MEMORY -> "OUT_OF_MEMORY"
        ERR_INTERNAL -> "INTERNAL"; else -> "ERR_$status"
    }

    /** Human-readable clone-quality warnings for the UI (voice is still created). */
    fun formatWarnings(mask: Int): List<String> = buildList {
        if (mask and WARN_SHORT != 0) add("Recording is under 3 seconds — the clone may sound less like the speaker. Aim for 5–8 seconds.")
        if (mask and WARN_LONG != 0) add("Recording is over 15 seconds — speech will be slower to generate.")
        if (mask and WARN_EDGE_NOISE != 0) add("Noise detected just before/after the speech. Trim the recording edges.")
        if (mask and WARN_TIMING != 0) add("Some word timings may be slightly off.")
        if (mask and WARN_TRANSCRIPT != 0) add("Transcript doesn't seem to match the recording word-for-word.")
        if (mask and WARN_NOISY != 0) add("Steady background noise detected — it will carry into the clone.")
        if (mask and WARN_PHONE != 0) add("Audio sounds like a phone call (narrowband) — clone quality will be limited.")
        if (mask and WARN_ECHO != 0) add("Strong echo detected — record in a soft, quiet room for a cleaner clone.")
    }
}
