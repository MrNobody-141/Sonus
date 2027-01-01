package com.sonus.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SpeakerNotes
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sonus.app.ui.SonusTheme
import com.sonus.core.model.Voice
import com.sonus.feature.clone.CloneScreen
import com.sonus.feature.clone.CloneViewModel
import com.sonus.feature.monitor.MonitorScreen
import com.sonus.feature.monitor.MonitorViewModel
import com.sonus.feature.monitor.PerformanceSampler
import com.sonus.feature.settings.SettingsScreen
import com.sonus.feature.settings.SettingsViewModel
import com.sonus.feature.speak.SpeakScreen
import com.sonus.feature.speak.SpeakViewModel
import com.sonus.feature.voices.VoicesScreen
import com.sonus.feature.voices.VoicesViewModel
import kotlinx.coroutines.launch

private enum class Destination(val label: String, val icon: ImageVector) {
    SPEAK("Speak", Icons.Filled.VolumeUp),
    VOICES("Voice Manager", Icons.Filled.SpeakerNotes),
    CLONE("Clone a voice", Icons.Filled.Mic),
    PERFORMANCE("Performance", Icons.Filled.Speed),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/**
 * App shell (ARCHITECTURE.md §10): a [ModalNavigationDrawer] hamburger menu is the
 * primary navigation; Voice Manager is a first-class drawer entry. Destinations
 * are simple state (no nav-graph library) so modules stay decoupled — deepen to
 * Navigation 3 later without touching feature modules (ADR in ARCHITECTURE.md §11).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SonusApp
        setContent {
            SonusTheme {
                val containerState by produceState<AppContainer?>(initialValue = null) {
                    value = app.containerDeferred.await()
                }
                val container = containerState
                if (container == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text("Preparing Project Sonus…", modifier = Modifier.padding(top = 16.dp))
                        }
                    }
                } else {
                    SonusShell(container)
                }
            }
        }
    }
}

@Composable
private fun SonusShell(container: AppContainer) {
    var destination by remember { mutableStateOf(Destination.SPEAK) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    BackHandler(enabled = destination != Destination.SPEAK) { destination = Destination.SPEAK }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.padding(20.dp)) {
                    Text("Project Sonus", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "On-device voice cloning",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                Destination.entries.forEach { dest ->
                    NavigationDrawerItem(
                        label = { Text(dest.label) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        selected = destination == dest,
                        onClick = {
                            destination = dest
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.size(24.dp))
                HorizontalDivider()
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "Cloned voices stay on this device until you share them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) {
        Scaffold(
            topBar = {
                @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
                TopAppBar(
                    title = { Text(destination.label) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    },
                )
            },
        ) { padding ->
            val contentModifier = Modifier.fillMaxSize().padding(padding)
            when (destination) {
                Destination.SPEAK -> {
                    val vm: SpeakViewModel = viewModel(factory = factory { modelClass ->
                        SpeakViewModel(container.voiceRepository, container.settingsRepository, container.engine, container.audioPlayer, container.dispatchers)
                    })
                    SpeakScreen(vm, contentModifier)
                }
                Destination.VOICES -> {
                    val vm: VoicesViewModel = viewModel(factory = factory { modelClass ->
                        VoicesViewModel(container.voiceRepository, container.settingsRepository, container.engine, container.audioPlayer)
                    })
                    VoicesScreen(
                        viewModel = vm,
                        onCloneClick = { destination = Destination.CLONE },
                        onShareVoice = { voice -> shareVoice(context, container, voice) },
                        modifier = contentModifier,
                    )
                }
                Destination.CLONE -> {
                    val vm: CloneViewModel = viewModel(factory = factory { modelClass ->
                        CloneViewModel(container.audioCapture, container.engine, container.voiceRepository, container.dispatchers)
                    })
                    CloneScreen(vm, onDone = { destination = Destination.VOICES }, modifier = contentModifier)
                }
                Destination.PERFORMANCE -> {
                    val vm: MonitorViewModel = viewModel(factory = factory { modelClass ->
                        MonitorViewModel(PerformanceSampler(context, container.dispatchers))
                    })
                    MonitorScreen(vm, contentModifier)
                }
                Destination.SETTINGS -> {
                    val vm: SettingsViewModel = viewModel(factory = factory { modelClass ->
                        SettingsViewModel(container.settingsRepository, container.engine)
                    })
                    SettingsScreen(vm, contentModifier)
                }
            }
        }
    }
}

/** Minimal [ViewModelProvider.Factory] helper: builds [T] from [create]. */
private fun <T : ViewModel> factory(create: (Class<T>) -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <M : ViewModel> create(modelClass: Class<M>): M = create(modelClass as Class<T>) as M
    }

/**
 * Share/export a voice: `.mtv` + transcript sidecar, transcript also to clipboard
 * (same contract as the reference ecosystem, so voices move between devices).
 */
private fun shareVoice(context: Context, container: AppContainer, voice: Voice) {
    val mtv = container.voiceFiles.fileFor(voice.fileName)
    val transcriptFile = container.voiceFiles.transcriptFileFor(voice.fileName)
    if (!mtv.exists()) return
    val uris = ArrayList<Uri>().apply {
        add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", mtv))
        if (transcriptFile.exists()) {
            add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", transcriptFile))
        }
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("voice transcript", voice.transcript))
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        putExtra(Intent.EXTRA_SUBJECT, voice.displayName)
        putExtra(Intent.EXTRA_TEXT, voice.transcript)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share voice"))
}
