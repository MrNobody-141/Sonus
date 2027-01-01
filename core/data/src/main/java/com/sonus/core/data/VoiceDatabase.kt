package com.sonus.core.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.sonus.core.model.Language
import com.sonus.core.model.Voice

/**
 * Room persistence for voices (ARCHITECTURE.md §7). Only metadata lives here;
 * the `.mtv` bytes live in app-private files (see [VoiceFileStore]) because they
 * can be large-ish and must be handed to the native engine by path.
 *
 * Stock voices are seeded from `assets/voices/voices.json` at first run and are
 * read-only (deleting one is refused by the repository, not the schema).
 */
@Entity(tableName = "voices")
data class VoiceEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val languageCode: String,
    val transcript: String,
    val origin: String, // Voice.Origin.name
    val fileName: String,
    val createdAtEpochMs: Long,
) {
    fun toDomain(): Voice = Voice(
        id = id,
        displayName = displayName,
        language = Language.fromCode(languageCode) ?: Language.ENGLISH,
        transcript = transcript,
        origin = runCatching { Voice.Origin.valueOf(origin) }.getOrDefault(Voice.Origin.CUSTOM),
        fileName = fileName,
        createdAtEpochMs = createdAtEpochMs,
    )

    companion object {
        fun fromDomain(v: Voice) = VoiceEntity(
            id = v.id, displayName = v.displayName, languageCode = v.language.code,
            transcript = v.transcript, origin = v.origin.name, fileName = v.fileName,
            createdAtEpochMs = v.createdAtEpochMs,
        )
    }
}

@Dao
interface VoiceDao {
    @Query("SELECT * FROM voices ORDER BY origin ASC, createdAtEpochMs DESC, displayName ASC")
    suspend fun all(): List<VoiceEntity>

    @Query("SELECT * FROM voices")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<VoiceEntity>>

    @Query("SELECT * FROM voices WHERE id = :id")
    suspend fun byId(id: String): VoiceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(voices: List<VoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(voice: VoiceEntity)

    @Query("DELETE FROM voices WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [VoiceEntity::class], version = 1, exportSchema = false)
abstract class VoiceDatabase : RoomDatabase() {
    abstract fun voiceDao(): VoiceDao
}
