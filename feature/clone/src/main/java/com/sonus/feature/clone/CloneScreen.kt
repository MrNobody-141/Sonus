package com.sonus.feature.clone

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sonus.core.model.Language

/**
 * Clone screen: name + language + transcript, then record (3–20 s, 5–8 s ideal)
 * or import a WAV, then create. Quality warnings from the engine are shown, not hidden.
 */
@Composable
fun CloneScreen(
    viewModel: CloneViewModel,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var langMenuOpen by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.startRecording()
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let {
            context.contentResolver.openInputStream(it)?.let { stream -> viewModel.importWav(stream) }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Clone a voice", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Record 5–8 seconds of one person speaking clearly, in a quiet room, " +
                "then type exactly what was said. The voice is created entirely on this device " +
                "and saved in Voice Manager for reuse.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = state.name,
            onValueChange = viewModel::onNameChange,
            label = { Text("Voice name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Language", style = MaterialTheme.typography.labelLarge)
            Column {
                TextButton(onClick = { langMenuOpen = true }) { Text(state.language.displayName) }
                DropdownMenu(expanded = langMenuOpen, onDismissRequest = { langMenuOpen = false }) {
                    Language.entries.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang.displayName) },
                            onClick = { viewModel.onLanguageChange(lang); langMenuOpen = false },
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.transcript,
            onValueChange = viewModel::onTranscriptChange,
            label = { Text("Transcript — exactly what is said") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.isRecording) {
                FilledTonalButton(onClick = { viewModel.stopRecording(save = true) }) {
                    Icon(Icons.Filled.Stop, contentDescription = null); Text("Stop")
                }
            } else {
                Button(onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.startRecording() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Icon(Icons.Filled.Mic, contentDescription = null); Text("Record")
                }
            }
            TextButton(onClick = { importLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) }) {
                Text("Import WAV")
            }
        }

        if (state.isRecording || state.hasRecording) {
            LinearProgressIndicator(
                progress = { (state.level).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "${"%.1f".format(state.durationSeconds)} s recorded" +
                    if (state.hasRecording) " — ready" else " — keep speaking…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Button(
            onClick = viewModel::createVoice,
            enabled = !state.isCreating && !state.isRecording,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.isCreating) "Creating voice…" else "Create voice")
        }

        state.warnings.forEach { warning ->
            Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        state.createdVoice?.let { voice ->
            Text(
                "\"${voice.displayName}\" is saved. Find it in Voice Manager.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            TextButton(onClick = onDone) { Text("Open Voice Manager") }
        }
    }
}
