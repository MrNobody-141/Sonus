package com.sonus.app

import android.content.Context
import androidx.room.Room
import com.sonus.core.audio.AudioCapture
import com.sonus.core.audio.AudioPlayer
import com.sonus.core.audio.AudioTrackPlayer
import com.sonus.core.audio.MicrophoneCapture
import com.sonus.core.common.AppResult
import com.sonus.core.common.DefaultDispatcherProvider
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.data.ConfigLoader
import com.sonus.core.data.SettingsRepositoryImpl
import com.sonus.core.data.VoiceDatabase
import com.sonus.core.data.VoiceFileStore
import com.sonus.core.data.VoiceRepositoryImpl
import com.sonus.core.engine.TtsEngine
import com.sonus.core.engine.neutts.AssetExtractor
import com.sonus.core.engine.neutts.NeuttsEngine
import com.sonus.core.model.SettingsRepository
import com.sonus.core.model.SpeechConfig
import com.sonus.core.model.VoiceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * Composition root (ARCHITECTURE.md §4): the ONLY place concrete implementations
 * are wired together. Features receive interfaces; swapping an implementation
 * (another engine, another DB) is a change here and nowhere else.
 *
 * Construction is async because config loading + stock seeding are IO; the
 * 122 MB model extraction stays lazy inside the engine's `ensureLoaded()`.
 * [SonusApp] starts [buildAsync] in `onCreate`; UI and the TTS service await it.
 */
class AppContainer private constructor(
    val dispatchers: DispatcherProvider,
    val config: SpeechConfig,
    val voiceRepository: VoiceRepository,
    val settingsRepository: SettingsRepository,
    val engine: TtsEngine,
    val audioPlayer: AudioPlayer,
    val audioCapture: AudioCapture,
    val voiceFiles: VoiceFileStore,
) {
    companion object {
        fun buildAsync(context: Context, scope: CoroutineScope): Deferred<AppContainer> =
            scope.async(Dispatchers.IO) { build(context.applicationContext) }

        suspend fun build(context: Context): AppContainer {
            val dispatchers: DispatcherProvider = DefaultDispatcherProvider
            val config = when (val r = ConfigLoader(context, dispatchers).load()) {
                is AppResult.Success -> r.value
                is AppResult.Failure -> throw IllegalStateException("config.json unreadable: ${r.error.message}")
            }
            val db = Room.databaseBuilder(context, VoiceDatabase::class.java, "sonus.db")
                .fallbackToDestructiveMigration()
                .build()
            val files = VoiceFileStore(context, dispatchers)
            val voices = VoiceRepositoryImpl(db.voiceDao(), files, dispatchers)
            withContext(dispatchers.io) { voices.seedStockVoicesIfNeeded() }
            val engine = NeuttsEngine(config, AssetExtractor(context, dispatchers), dispatchers)
            return AppContainer(
                dispatchers = dispatchers,
                config = config,
                voiceRepository = voices,
                settingsRepository = SettingsRepositoryImpl(context),
                engine = engine,
                audioPlayer = AudioTrackPlayer(dispatchers),
                audioCapture = MicrophoneCapture(dispatchers),
                voiceFiles = files,
            )
        }
    }
}

/** Application: owns the process-wide [AppContainer] build job. */
class SonusApp : android.app.Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var containerDeferred: Deferred<AppContainer>
        private set

    override fun onCreate() {
        super.onCreate()
        containerDeferred = AppContainer.buildAsync(this, appScope)
    }
}
