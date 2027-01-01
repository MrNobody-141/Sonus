package com.sonus.core.data

import android.content.Context
import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Owns voice files on disk (ARCHITECTURE.md §7):
 *  - `files/voices/<fileName>.mtv`   — the clonable/speakable voice pack (upstream format)
 *  - `files/voices/<fileName>.transcript.txt` — sidecar so a voice stays usable if
 *    the DB row is lost, and so export can ship "voice + what it says" together.
 *
 * Stock voices are extracted from assets into the same directory on first run, so
 * the engine always receives real paths (it cannot mmap inside the APK reliably).
 */
class VoiceFileStore(
    context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val voicesDir: File = File(context.filesDir, "voices").apply { mkdirs() }
    private val appContext = context.applicationContext

    fun dir(): File = voicesDir
    fun fileFor(fileName: String): File = File(voicesDir, fileName)
    fun transcriptFileFor(fileName: String): File =
        File(voicesDir, fileName.removeSuffix(".mtv") + ".transcript.txt")

    suspend fun writeMtv(bytes: ByteArray, fileName: String): AppResult<String> =
        withContext(dispatchers.io) {
            runCatching {
                fileFor(fileName).writeBytes(bytes)
                AppResult.Success(fileName)
            }.getOrElse { AppResult.Failure(AppError.StorageError(it.message ?: "write failed")) }
        }

    suspend fun read(fileName: String): AppResult<ByteArray> = withContext(dispatchers.io) {
        val f = fileFor(fileName)
        if (!f.exists()) AppResult.Failure(AppError.VoiceNotFound(fileName))
        else runCatching { AppResult.Success(f.readBytes()) }
            .getOrElse { AppResult.Failure(AppError.StorageError(it.message ?: "read failed")) }
    }

    suspend fun writeTranscript(fileName: String, transcript: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            runCatching {
                transcriptFileFor(fileName).writeText(transcript)
                AppResult.Success(Unit)
            }.getOrElse { AppResult.Failure(AppError.StorageError(it.message ?: "write failed")) }
        }

    suspend fun delete(fileName: String): AppResult<Unit> = withContext(dispatchers.io) {
        fileFor(fileName).delete()
        transcriptFileFor(fileName).delete()
        AppResult.Success(Unit)
    }

    /** Stable, collision-proof name for a new clone: `custom_<uuid>.mtv`. Display name lives in the DB row. */
    fun newCloneFileName(): String = "custom_${UUID.randomUUID()}.mtv"

    /** Assets accessor for first-run extraction (stock voices, models, neutts-data). */
    fun openAsset(path: String) = appContext.assets.open(path)
    fun assetExists(path: String): Boolean = runCatching { appContext.assets.open(path).close(); true }.getOrDefault(false)
}
