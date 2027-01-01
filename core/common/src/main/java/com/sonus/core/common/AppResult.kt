package com.sonus.core.common

/**
 * Result type used across module boundaries (ARCHITECTURE.md §5).
 * Domain/data/engine layers return [AppResult] instead of throwing, so features
 * can render errors without try/catch plumbing. Cancellation is never wrapped:
 * coroutines that are cancelled rethrow [kotlinx.coroutines.CancellationException].
 */
sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

/** Typed, user-presentable errors. Add a case here — never throw raw exceptions across layers. */
sealed class AppError(open val message: String) {
    data class EngineNotReady(override val message: String = "Speech engine is still loading") : AppError(message)
    data class EngineUnavailable(override val message: String) : AppError(message)
    data class UnsupportedLanguage(val code: String) : AppError("Language '$code' is not supported by this model build")
    data class VoiceNotFound(val id: String) : AppError("Voice '$id' was not found")
    data class InvalidVoice(val reason: String) : AppError("Invalid voice: $reason")
    data class InvalidAudio(val reason: String) : AppError("Invalid audio: $reason")
    data class PermissionDenied(val permission: String) : AppError("Permission denied: $permission")
    data class StorageError(override val message: String) : AppError(message)
    data class Unknown(override val message: String) : AppError(message)
}

inline fun <T> AppResult<T>.onSuccess(block: (T) -> Unit): AppResult<T> =
    also { if (this is AppResult.Success) block(value) }

inline fun <T> AppResult<T>.onFailure(block: (AppError) -> Unit): AppResult<T> =
    also { if (this is AppResult.Failure) block(error) }
