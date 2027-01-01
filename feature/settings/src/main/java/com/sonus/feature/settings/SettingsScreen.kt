package com.sonus.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Settings + engine diagnostics + licence attribution.
 * Speech is 100% on-device; nothing here sends data anywhere.
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Text("Default speech rate: ${"%.1f".format(state.speechRate)}×", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = state.speechRate,
            onValueChange = viewModel::onRateChange,
            valueRange = 0.5f..2.0f,
            steps = 14,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Engine", style = MaterialTheme.typography.titleMedium)
        Text(
            if (state.engineReady) "Speech engine ready (NeuTTS Mini 1, ${state.sampleRate} Hz, on-device)."
            else "Speech engine loading…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("System voice", style = MaterialTheme.typography.titleMedium)
        Text(
            "Project Sonus can be selected as the system text-to-speech engine in " +
                "Android Settings › Accessibility › Text-to-speech output. It then speaks " +
                "with your active voice in any app (readers, TalkBack, …). " +
                "Tip: set battery usage to Unrestricted so long passages keep speaking with the screen off.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Privacy", style = MaterialTheme.typography.titleMedium)
        Text(
            "Everything runs on this device. Recordings, cloned voices and text never leave the phone " +
                "unless you explicitly share/export a voice file.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Licences & credits", style = MaterialTheme.typography.titleMedium)
        Text(
            "Speech engine and models: NeuTTS / NeuTTS Mini 1 by Neuphonic (see LICENSE_NEUTTS.txt " +
                "shipped with the app). Android runtime build: based on the open NeuTTS runtime " +
                "(ggml/KleidiAI/ICU — notices in THIRD_PARTY_NOTICES.md). Project Sonus UI and " +
                "integration code: Apache-2.0. Engine libraries are built from pristine upstream " +
                "sources; see docs in the repository (ARCHITECTURE.md §6).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
