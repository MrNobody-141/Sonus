package com.sonus.core.data

import android.content.Context
import androidx.room.Room

/**
 * Builds the [VoiceDatabase]. Kept in `:core:data` so Room types never leak into
 * `:app` (composition root wires ports, not persistence frameworks — ARCHITECTURE.md §3).
 */
object VoiceDatabaseFactory {
    fun create(context: Context): VoiceDatabase =
        Room.databaseBuilder(context.applicationContext, VoiceDatabase::class.java, "sonus.db")
            .fallbackToDestructiveMigration()
            .build()
}
