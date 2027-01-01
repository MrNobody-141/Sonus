package com.sonus.core.engine.neutts

import android.content.Context
import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.model.SpeechConfig
import kotlinx.coroutines.withContext
import java.io.File

/** Absolute paths the native engine needs, resolved once by [AssetExtractor]. */
data class EnginePaths(
    val backbone: File,
    val decoder: File,
    val voiceEncoder: File,
    val dataDir: File,
    val voicesDir: File,
)

/**
 * First-run extraction (ARCHITECTURE.md §7): copies `assets/models/*.gguf` and
 * `assets/neutts-data/**` into app-private storage so the engine gets real paths.
 * A marker file keyed by model file names+sizes triggers re-extraction when the
 * bundled models change (app update), and is a no-op otherwise.
 */
class AssetExtractor(
    context: Context,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, "engine").apply { mkdirs() }

    suspend fun extract(config: SpeechConfig): AppResult<EnginePaths> = withContext(dispatchers.io) {
        runCatching {
            val modelsDir = File(rootDir, "models").apply { mkdirs() }
            val dataDir = File(rootDir, "neutts-data").apply { mkdirs() }
            val voicesDir = File(appContext.filesDir, "voices").apply { mkdirs() }

            val backbone = File(modelsDir, config.backboneFile)
            val decoder = File(modelsDir, config.decoderFile)
            val encoder = File(modelsDir, config.voiceEncoderFile)
            val marker = File(rootDir, "extracted.marker")
            val expected = listOf(config.backboneFile, config.decoderFile, config.voiceEncoderFile)
                .joinToString("|") { name ->
                    val assetSize = appContext.assets.openFd("models/$name").use { it.length }
                    "$name:$assetSize"
                }

            if (!marker.exists() || marker.readText() != expected ||
                !backbone.exists() || !decoder.exists() || !encoder.exists()
            ) {
                copyAsset("models/${config.backboneFile}", backbone)
                copyAsset("models/${config.decoderFile}", decoder)
                copyAsset("models/${config.voiceEncoderFile}", encoder)
                copyAssetTree("neutts-data", dataDir)
                marker.writeText(expected)
            }
            AppResult.Success(EnginePaths(backbone, decoder, encoder, dataDir, voicesDir))
        }.getOrElse { AppResult.Failure(AppError.StorageError("Model extraction failed: ${it.message}")) }
    }

    private fun copyAsset(assetPath: String, dest: File) {
        dest.parentFile?.mkdirs()
        appContext.assets.open(assetPath).use { input ->
            dest.outputStream().use { input.copyTo(it) }
        }
    }

    private fun copyAssetTree(assetDir: String, destDir: File) {
        destDir.mkdirs()
        for (name in appContext.assets.list(assetDir).orEmpty()) {
            val assetPath = "$assetDir/$name"
            val children = appContext.assets.list(assetPath)
            if (children != null && children.isNotEmpty()) {
                copyAssetTree(assetPath, File(destDir, name))
            } else {
                copyAsset(assetPath, File(destDir, name))
            }
        }
    }
}
