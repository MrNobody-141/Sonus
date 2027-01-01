package com.sonus.feature.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Performance screen: live device resource usage.
 *
 * Sampling runs only while this screen is composed (started in [LaunchedEffect],
 * stopped in [DisposableEffect]) — leaving the tab stops all `/proc` reads.
 * Any metric Android doesn't expose to apps renders as "Not available".
 */
@Composable
fun MonitorScreen(viewModel: MonitorViewModel, modifier: Modifier = Modifier) {
    val snapshot by viewModel.snapshot.collectAsState()

    LaunchedEffect(Unit) { viewModel.startSampling() }
    DisposableEffect(Unit) { onDispose { viewModel.stopSampling() } }

    val s = snapshot
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Performance", style = MaterialTheme.typography.headlineMedium)
                Text(
                    if (s == null) "Sampling device…"
                    else "Live · updates every second · ${s.deviceModel} · ${s.androidVersion} · ${s.abi}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (s != null) {
            item { MemoryCard(s) }
            item { CpuCard(s) }
            item { BatteryCard(s) }
            item { ThermalCard(s) }
            item { StorageCard(s) }
            item { SystemCard(s) }
        }
    }
}

@Composable
private fun SectionCard(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun Row2(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun na(v: Any?) = v?.toString() ?: "Not available"
private fun naFloat(v: Float?, unit: String, digits: Int = 0): String =
    v?.let { ("%.${digits}f").format(it) + unit } ?: "Not available"
private fun bytes(v: Long?): String {
    if (v == null) return "Not available"
    val kb = v / 1024.0; val mb = kb / 1024.0; val gb = mb / 1024.0
    return when {
        gb >= 1 -> "%.2f GB".format(gb)
        mb >= 1 -> "%.1f MB".format(mb)
        kb >= 1 -> "%.0f KB".format(kb)
        else -> "$v B"
    }
}

@Composable
private fun MemoryCard(s: DevicePerformanceSnapshot) {
    SectionCard("Memory (RAM)", Icons.Filled.Memory) {
        val total = s.totalRamBytes; val avail = s.availableRamBytes
        if (total != null && avail != null) {
            LinearProgressIndicator(
                progress = { (((total - avail).toFloat() / total).coerceIn(0f, 1f)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row2("Total RAM", bytes(total))
        Row2("Available", bytes(avail))
        Row2("Used by system & apps", if (total != null && avail != null) bytes(total - avail) else "Not available")
        Row2("Running low", na(s.lowMemory))
        Row2("This app (PSS)", bytes(s.appPssBytes))
        Row2("This app (private dirty)", bytes(s.appPrivateDirtyBytes))
        Row2("Java heap used", bytes(s.heapUsedBytes))
        Row2("Java heap max", bytes(s.heapMaxBytes))
    }
}

@Composable
private fun CpuCard(s: DevicePerformanceSnapshot) {
    SectionCard("CPU", Icons.Filled.Speed) {
        Row2("This app", naFloat(s.appCpuPercent, "%", 1))
        Row2("System (all cores)", naFloat(s.systemCpuPercent, "%", 1))
        Row2("Cores", s.cpuCores.toString())
        Row2("CPU 0 frequency", s.cpuFrequencyMhz?.let { "$it MHz" } ?: "Not available")
        Row2("Load average (1 min)", naFloat(s.loadAverage1m, "", 2))
    }
}

@Composable
private fun BatteryCard(s: DevicePerformanceSnapshot) {
    SectionCard("Battery", Icons.Filled.BatteryFull) {
        val lvl = s.batteryLevelPercent
        if (lvl != null) {
            LinearProgressIndicator(progress = { lvl.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
        }
        Row2("Level", lvl?.let { "$it%" } ?: "Not available")
        Row2("Status", na(s.batteryStatus))
        Row2("Health", na(s.batteryHealth))
        Row2("Temperature", naFloat(s.batteryTemperatureC, " °C", 1))
        Row2("Voltage", s.batteryVoltageMv?.let { "$it mV" } ?: "Not available")
        Row2("Power source", na(s.batteryPlugged))
        Row2("Remaining energy", s.batteryEnergyNowNwh?.let { "%.2f Wh".format(it / 1e9) } ?: "Not available")
    }
}

@Composable
private fun ThermalCard(s: DevicePerformanceSnapshot) {
    SectionCard("Thermal", Icons.Filled.Thermostat) {
        Row2("Thermal status", na(s.thermalStatusLabel))
        Row2("Headroom (1.0 = throttling)", naFloat(s.thermalHeadroom, "", 2))
        if (s.thermalZonesC.isEmpty()) {
            Row2("SoC / GPU zones", "Not available on this device")
        } else {
            s.thermalZonesC.forEach { Row2(it.type, naFloat(it.temperatureC, " °C", 1)) }
        }
    }
}

@Composable
private fun StorageCard(s: DevicePerformanceSnapshot) {
    SectionCard("Storage", Icons.Filled.Storage) {
        val total = s.storageTotalBytes; val free = s.storageFreeBytes
        if (total != null && free != null && total > 0) {
            LinearProgressIndicator(
                progress = { (((total - free).toFloat() / total).coerceIn(0f, 1f)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row2("Data volume total", bytes(total))
        Row2("Data volume free", bytes(free))
        Row2("This app's cache", bytes(s.appCacheBytes))
    }
}

@Composable
private fun SystemCard(s: DevicePerformanceSnapshot) {
    SectionCard("System", Icons.Filled.Speed) {
        Row2("Uptime", formatUptime(s.uptimeSeconds))
        Row2("Data received (since boot)", bytes(s.totalRxBytes))
        Row2("Data sent (since boot)", bytes(s.totalTxBytes))
        Row2("Device", s.deviceModel)
        Row2("Android", s.androidVersion)
        Row2("CPU architecture", s.abi)
    }
}

private fun formatUptime(seconds: Long): String {
    val h = seconds / 3600; val m = (seconds % 3600) / 60; val sec = seconds % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m ${sec}s"
}
