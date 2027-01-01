package com.sonus.core.data

import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.model.Language
import com.sonus.core.model.SettingsRepository
import com.sonus.core.model.Voice
import com.sonus.core.model.VoiceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/**
 * [VoiceRepository] over Room + [VoiceFileStore].
 * Invariants (ARCHITECTURE.md §7):
 *  - stock voices are seeded once from `assets/voices/voices.json` and cannot be deleted;
 *  - every custom voice has both a DB row and an `.mtv` (+ transcript sidecar) on disk;
 *  - deleting a custom voice removes row and files together.
 */
class VoiceRepositoryImpl(
    private val dao: VoiceDao,
    private val files: VoiceFileStore,
    private val dispatchers: DispatcherProvider,
) : VoiceRepository {

    override fun voices(): Flow<List<Voice>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun voice(id: String): AppResult<Voice> =
        dao.byId(id)?.let { AppResult.Success(it.toDomain()) }
            ?: AppResult.Failure(AppError.VoiceNotFound(id))

    override fun newCloneFileName(): String = files.newCloneFileName()

    override suspend fun insertClone(voice: Voice): AppResult<Unit> = withContext(dispatchers.io) {
        dao.insert(VoiceEntity.fromDomain(voice))
        files.writeTranscript(voice.fileName, voice.transcript)
        AppResult.Success(Unit)
    }

    override suspend fun saveCloneFile(bytes: ByteArray, fileName: String): AppResult<String> =
        files.writeMtv(bytes, fileName)

    override suspend fun readVoiceBytes(voice: Voice): AppResult<ByteArray> = files.read(voice.fileName)

    override suspend fun deleteCustomVoice(id: String): AppResult<Unit> {
        val row = dao.byId(id) ?: return AppResult.Failure(AppError.VoiceNotFound(id))
        if (row.origin == Voice.Origin.STOCK.name) {
            return AppResult.Failure(AppError.InvalidVoice("Stock voices cannot be deleted"))
        }
        dao.delete(id)
        files.delete(row.fileName)
        return AppResult.Success(Unit)
    }

    override suspend fun importVoice(
        displayName: String, language: Language, transcript: String, mtvBytes: ByteArray,
    ): AppResult<Voice> {
        if (mtvBytes.isEmpty()) return AppResult.Failure(AppError.InvalidVoice("Empty .mtv file"))
        val fileName = files.newCloneFileName()
        return when (val saved = files.writeMtv(mtvBytes, fileName)) {
            is AppResult.Failure -> saved
            is AppResult.Success -> {
                val voice = Voice(
                    id = "custom:${UUID.randomUUID()}",
                    displayName = displayName.ifBlank { "Imported voice" },
                    language = language,
                    transcript = transcript,
                    origin = Voice.Origin.CUSTOM,
                    fileName = saved.value,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
                when (val inserted = insertClone(voice)) {
                    is AppResult.Failure -> inserted
                    is AppResult.Success -> AppResult.Success(voice)
                }
            }
        }
    }

    /**
     * First-run seeding: parse `assets/voices/voices.json`
     * (`{ "<id>": { "language": "en", "transcript": "…" } }`), copy each `.mtv`
     * into app storage (skipping `replaced_by` entries), and insert rows.
     * Idempotent — safe to call on every start; only missing rows are added.
     */
    suspend fun seedStockVoicesIfNeeded(): AppResult<Unit> = withContext(dispatchers.io) {
        runCatching {
            val jsonText = files.openAsset("voices/voices.json").bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)
            val toInsert = mutableListOf<VoiceEntity>()
            for (id in root.keys()) {
                val info = root.optJSONObject(id) ?: continue
                if (info.has("replaced_by")) continue
                if (dao.byId("stock:$id") != null) continue
                val fileName = "$id.mtv"
                val assetPath = "voices/$fileName"
                if (!files.assetExists(assetPath)) continue
                if (!files.fileFor(fileName).exists()) {
                    files.openAsset(assetPath).use { input ->
                        files.fileFor(fileName).outputStream().use { input.copyTo(it) }
                    }
                }
                val transcript = info.optString("transcript")
                val languageCode = info.optString("language", "en")
                files.writeTranscript(fileName, transcript)
                toInsert += VoiceEntity(
                    id = "stock:$id",
                    displayName = id.replaceFirstChar { it.uppercase() },
                    languageCode = languageCode,
                    transcript = transcript,
                    origin = Voice.Origin.STOCK.name,
                    fileName = fileName,
                    createdAtEpochMs = 0L,
                )
            }
            if (toInsert.isNotEmpty()) dao.insertAll(toInsert)
            AppResult.Success(Unit)
        }.getOrElse { AppResult.Failure(AppError.StorageError(it.message ?: "seeding failed")) }
    }
}
