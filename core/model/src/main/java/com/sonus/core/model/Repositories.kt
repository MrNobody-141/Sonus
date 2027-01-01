package com.sonus.core.model

import com.sonus.core.common.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Domain-facing ports. Implementations live in `:core:data`; features depend only
 * on these interfaces, so persistence can change (Room today) without UI changes.
 * See ARCHITECTURE.md §4 (dependency rule) and §7 (persistence rules).
 */

/** Catalog of voices: bundled stock + user clones. The single read/write path for voices. */
interface VoiceRepository {
    /** All voices (stock first, then clones newest-first). Emits on every change. */
    fun voices(): Flow<List<Voice>>

    suspend fun voice(id: String): AppResult<Voice>

    /** Persist a newly cloned voice (file already written by [saveCloneFile] or the engine). */
    suspend fun insertClone(voice: Voice): AppResult<Unit>

    /** Collision-proof `.mtv` file name for a new clone. */
    fun newCloneFileName(): String

    /** Write the `.mtv` bytes for a clone into app-private storage; returns the stored file name. */
    suspend fun saveCloneFile(bytes: ByteArray, fileName: String): AppResult<String>

    /** Read a voice's `.mtv` bytes (for export/share or engine use). */
    suspend fun readVoiceBytes(voice: Voice): AppResult<ByteArray>

    /** Delete a custom voice (row + file). Stock voices cannot be deleted. */
    suspend fun deleteCustomVoice(id: String): AppResult<Unit>

    /** Import an `.mtv` (+ transcript) produced on this or another device. */
    suspend fun importVoice(displayName: String, language: Language, transcript: String, mtvBytes: ByteArray): AppResult<Voice>
}

/** User settings that must survive restarts. Implemented over DataStore in `:core:data`. */
interface SettingsRepository {
    val selectedVoiceId: Flow<String?>
    val speechRate: Flow<Float>
    suspend fun setSelectedVoiceId(id: String)
    suspend fun setSpeechRate(rate: Float)
}
