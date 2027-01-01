package com.sonus.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Dispatcher seam (ARCHITECTURE.md §6). Production uses the real dispatchers;
 * tests inject `Unconfined`/`StandardTestDispatcher`. Inference work MUST run on
 * [inference] — never on Main — and file IO on [io].
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val inference: CoroutineDispatcher
    val default: CoroutineDispatcher
}

object DefaultDispatcherProvider : DispatcherProvider {
    override val main = Dispatchers.Main
    override val io = Dispatchers.IO
    override val inference = Dispatchers.Default
    override val default = Dispatchers.Default
}
