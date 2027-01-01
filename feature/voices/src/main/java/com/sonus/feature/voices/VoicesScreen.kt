package com.sonus.feature.voices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sonus.core.model.Voice

/**
 * Voice Manager (reached from the hamburger drawer): every stock and cloned voice
 * with preview / set-active / share-export / delete actions.
 * Empty and error states are first-class (loading the engine takes a moment).
 */
@Composable
fun VoicesScreen(
    viewModel: VoicesViewModel,
    onCloneClick: () -> Unit,
    onShareVoice: (Voice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val previewing by viewModel.previewingVoiceId.collectAsState()
    val error by viewModel.error.collectAsState()
    var pendingDelete by remember { mutableStateOf<Voice?>(null) }

    Column(modifier = modifier.fillMaxSize().padding(20.dp)) {
        Text("Voice Manager", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Stock voices and your clones. The active voice is used everywhere — here and as the system voice.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(0.dp).padding(top = 12.dp))
        TextButton(onClick = onCloneClick) { Text("Clone a new voice") }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

        if (state.voices.isEmpty()) {
            Text(
                "Loading voices…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(state.voices, key = { it.id }) { voice ->
                val isActive = voice.id == state.selectedVoiceId
                val isCustom = voice.origin == Voice.Origin.CUSTOM
                ListItem(
                    headlineContent = { Text(voice.displayName) },
                    supportingContent = {
                        Text(
                            buildString {
                                append(voice.language.displayName)
                                append(" · ")
                                append(if (isCustom) "Cloned by you" else "Stock voice")
                                if (isActive) append(" · Active")
                            },
                        )
                    },
                    leadingContent = {
                        if (isActive) Icon(Icons.Filled.Check, contentDescription = "Active voice")
                    },
                    trailingContent = {
                        Row {
                            IconButton(
                                onClick = {
                                    if (previewing == voice.id) viewModel.stopPreview() else viewModel.preview(voice)
                                },
                            ) {
                                Icon(
                                    if (previewing == voice.id) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = if (previewing == voice.id) "Stop preview" else "Preview voice",
                                )
                            }
                            if (!isActive) {
                                TextButton(onClick = { viewModel.select(voice) }) { Text("Use") }
                            }
                            IconButton(onClick = { onShareVoice(voice) }) {
                                Icon(Icons.Filled.Share, contentDescription = "Share / export voice")
                            }
                            if (isCustom) {
                                IconButton(onClick = { pendingDelete = voice }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete voice")
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    pendingDelete?.let { voice ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this voice?") },
            text = { Text("\"${voice.displayName}\" and its file will be permanently removed.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(voice); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}
