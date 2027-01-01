package com.sonus.feature.speak

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sonus.core.model.Voice

/**
 * Speak screen: unbounded text input, voice picker, rate, one primary action.
 * Long text is fine — the ViewModel streams it chunk-by-chunk (no length cap here).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeakScreen(viewModel: SpeakViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    val text by viewModel.text.collectAsState()
    val speaking by viewModel.isSpeaking.collectAsState()
    val error by viewModel.error.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Speak", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Type or paste any amount of text. It is spoken in the selected voice, " +
                "streamed sentence by sentence.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        VoicePickerRow(
            voices = state.voices,
            selected = state.selectedVoice,
            menuOpen = menuOpen,
            onMenuChange = { menuOpen = it },
            onSelect = { viewModel.onVoiceSelected(it); menuOpen = false },
        )

        OutlinedTextField(
            value = text,
            onValueChange = viewModel::onTextChange,
            label = { Text("Text to speak") },
            placeholder = { Text("Paste a chapter, an essay, anything…") },
            modifier = Modifier.fillMaxWidth().height(220.dp),
            minLines = 6,
        )

        Text("Speech rate: ${"%.1f".format(state.speechRate)}×", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = state.speechRate,
            onValueChange = viewModel::onRateChange,
            valueRange = 0.5f..2.0f,
            steps = 14,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = viewModel::speak,
                enabled = text.isNotBlank() && state.selectedVoice != null,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.VolumeUp, contentDescription = null)
                Text(if (speaking) "Speaking…" else "Speak")
            }
            if (speaking) {
                FilledTonalButton(onClick = viewModel::stop) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Text("Stop")
                }
            }
        }

        when {
            !state.isEngineReady -> Text(
                "Loading speech engine…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.voices.isEmpty() -> Text(
                "No voices yet. Open Voice Manager and clone one, or pick a stock voice.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${text.trim().length} characters",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VoicePickerRow(
    voices: List<Voice>,
    selected: Voice?,
    menuOpen: Boolean,
    onMenuChange: (Boolean) -> Unit,
    onSelect: (Voice) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Voice", style = MaterialTheme.typography.labelLarge)
        Column {
            TextButton(onClick = { onMenuChange(true) }) {
                Text(selected?.let { "${it.displayName} · ${it.language.displayName}" } ?: "Select a voice…")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuChange(false) }) {
                voices.forEach { voice ->
                    DropdownMenuItem(
                        text = { Text("${voice.displayName} · ${voice.language.displayName}") },
                        onClick = { onSelect(voice) },
                    )
                }
            }
        }
    }
}
