package com.sonus.feature.monitor

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.sonus.core.common.DispatcherProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.io.File

/**
 * Samples [DevicePerformanceSnapshot]s once per [intervalMs].
 *
 * Android-compliance notes:
 *  - **No permissions** are needed or requested: own-process stats
 *    (`/proc/self/stat`, `getProcessMemoryInfo(myPid)`), system-wide aggregates
 *    (`/proc/stat`, `MemoryInfo`, `TrafficStats` totals), the sticky battery
 *    intent, and the public thermal APIs are all permission-free for any app.
 *  - **Threads:** every read (including tiny `/proc` file reads) runs on the IO
 *    dispatcher via [flowOn]; the UI thread is never touched.
 *  - **Battery cost:** sampling only happens while the collector is active —
 *    the ViewModel starts/stops collection with screen visibility, and
 *    cancellation stops the loop immediately (checked each tick).
 *  - **Partial data is normal:** each metric group is read independently with
 *    `runCatching`; a blocked reading (thermal zones, CPU freq, energy counter
 *    on many OEM builds) becomes `null`, never an exception or a crash.
 *
 * CPU percentages are deltas between consecutive samples:
 *  - app CPU from `/proc/self/stat` utime+stime ticks (SC_CLK_TCK = 100 on Android);
 *  - system CPU from `/proc/stat` aggregate (1 − idle/total).
 * The first emission has null CPU values (no previous sample to diff against).
 */
class PerformanceSampler(
    context: Context,
    private val dispatchers: DispatcherProvider,
    private val intervalMs: Long = 1_000L,
) {
    private val appContext = context.applicationContext

    fun snapshots(): Flow<DevicePerformanceSnapshot> = flow {
        var prevProcTicks: Long? = null
        var prevSysTotal: Long = 0
        var prevSysIdle: Long = 0
        var prevTimeMs: Long = 0

        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            val procTicks = readProcTicks()
            val sys = readSystemCpu()
            val elapsedSec = if (prevTimeMs > 0) (now - prevTimeMs) / 1000f else 0f

            val appCpu = if (procTicks != null && prevProcTicks != null && elapsedSec > 0f) {
                ((procTicks - prevProcTicks) / TICKS_PER_SECOND) / elapsedSec * 100f
            } else null
            val systemCpu = if (sys != null && prevSysTotal > 0 && sys.total > prevSysTotal) {
                val totalDelta = (sys.total - prevSysTotal).toFloat()
                val idleDelta = (sys.idle - prevSysIdle).toFloat()
                (1f - idleDelta / totalDelta) * 100f
            } else null

            emit(sample(appCpu, systemCpu))

            prevProcTicks = procTicks; prevTimeMs = now
            if (sys != null) { prevSysTotal = sys.total; prevSysIdle = sys.idle }
            delay(intervalMs)
        }
    }.flowOn(dispatchers.io)

    private fun sample(appCpuPercent: Float?, systemCpuPercent: Float?): DevicePerformanceSnapshot {
        val am = appContext.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val procMem = am?.getProcessMemoryInfo(intArrayOf(Process.myPid()))?.firstOrNull()
        val runtime = Runtime.getRuntime()
        val battery = batterySnapshot()
        val thermalStatus = thermalStatusLabel()
        val headroom = thermalHeadroom()
        val storage = storageSnapshot()
        val internal = statFs(appContext.filesDir)
        val trafficOk = TrafficStats.getTotalRxBytes() != TrafficStats.UNSUPPORTED.toLong()

        return DevicePerformanceSnapshot(
            sampledAtEpochMs = System.currentTimeMillis(),
            totalRamBytes = memInfo.totalMem.takeIf { it > 0 },
            availableRamBytes = memInfo.availMem.takeIf { it > 0 },
            lowMemory = if (am != null) memInfo.lowMemory else null,
            appPssBytes = procMem?.let { it.totalPss.toLong() * 1024 },
            appPrivateDirtyBytes = procMem?.let { it.getTotalPrivateDirty().toLong() * 1024 },
            heapUsedBytes = runtime.totalMemory() - runtime.freeMemory(),
            heapMaxBytes = runtime.maxMemory().takeIf { it != Long.MAX_VALUE },
            appCpuPercent = appCpuPercent?.coerceIn(0f, 100f * Runtime.getRuntime().availableProcessors()),
            systemCpuPercent = systemCpuPercent?.coerceIn(0f, 100f),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            cpuFrequencyMhz = readCpuFrequencyMhz(),
            loadAverage1m = readLoadAverage(),
            batteryLevelPercent = battery.levelPercent,
            batteryStatus = battery.status,
            batteryHealth = battery.health,
            batteryTemperatureC = battery.temperatureC,
            batteryVoltageMv = battery.voltageMv,
            batteryPlugged = battery.plugged,
            batteryEnergyNowNwh = battery.energyNwh,
            thermalStatusLabel = thermalStatus,
            thermalHeadroom = headroom,
            thermalZonesC = readThermalZones(),
            storageTotalBytes = internal?.total,
            storageFreeBytes = internal?.free,
            appCacheBytes = storage,
            totalRxBytes = if (trafficOk) TrafficStats.getTotalRxBytes() else null,
            totalTxBytes = if (trafficOk) TrafficStats.getTotalTxBytes() else null,
            uptimeSeconds = SystemClock.elapsedRealtime() / 1000,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
        )
    }

    // --- Battery ---------------------------------------------------------------

    private data class BatteryData(
        val levelPercent: Int?, val status: String?, val health: String?,
        val temperatureC: Float?, val voltageMv: Int?, val plugged: String?,
        val energyNwh: Long?,
    )

    private fun batterySnapshot(): BatteryData {
        // Sticky intent query: registerReceiver(null, filter) returns the last
        // ACTION_BATTERY_CHANGED without registering a receiver (no flag needed).
        val sticky = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val bm = appContext.getSystemService(BatteryManager::class.java)
        val energy = runCatching { bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) }
            .getOrNull()?.takeIf { it > 0 }
        return BatteryData(
            levelPercent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)?.let { statusLabel(it) },
            health = sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)?.let { healthLabel(it) },
            temperatureC = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10f },
            voltageMv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 },
            plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.let { pluggedLabel(it) },
            energyNwh = energy,
        )
    }

    private fun statusLabel(s: Int) = when (s) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        else -> "Unknown"
    }

    private fun healthLabel(h: Int) = when (h) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
        else -> "Unknown"
    }

    private fun pluggedLabel(p: Int) = when (p) {
        0 -> "Battery"
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
        else -> "Unknown"
    }

    // --- Thermal ---------------------------------------------------------------

    private fun thermalStatusLabel(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val pm = appContext.getSystemService(PowerManager::class.java) ?: return null
        return runCatching {
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "None"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unknown"
            }
        }.getOrNull()
    }

    private fun thermalHeadroom(): Float? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val pm = appContext.getSystemService(PowerManager::class.java) ?: return null
        // API 31+: 0 = now, 1.0 = throttling imminent. May throw on some OEM builds.
        return runCatching { pm.getThermalHeadroom(0) }.getOrNull()
    }

    /** Best-effort: SELinux blocks thermal zones on most modern Android builds. Empty = not monitorable. */
    private fun readThermalZones(): List<ThermalZone> {
        val out = mutableListOf<ThermalZone>()
        val base = File("/sys/class/thermal")
        val zones = runCatching { base.listFiles() }.getOrNull() ?: return out
        for (dir in zones.sortedBy { it.name }.take(16)) {
            if (!dir.name.startsWith("thermal_zone")) continue
            val type = runCatching { File(dir, "type").readText().trim() }.getOrNull() ?: continue
            if (!type.contains("cpu", true) && !type.contains("gpu", true) &&
                !type.contains("battery", true) && !type.contains("soc", true) &&
                !type.contains("skin", true) && !type.contains("xo", true)
            ) continue
            val milli = runCatching { File(dir, "temp").readText().trim().toInt() }.getOrNull() ?: continue
            out += ThermalZone(type, milli / 1000f)
            if (out.size >= 4) break
        }
        return out
    }

    // --- CPU / load --------------------------------------------------------------

    private data class SysCpu(val total: Long, val idle: Long)

    /** utime+stime ticks from /proc/self/stat (fields 14+15; tokens after comm start at field 3). */
    private fun readProcTicks(): Long? = runCatching {
        val afterComm = File("/proc/self/stat").readText().substringAfterLast(')')
        val t = afterComm.trim().split(Regex("\\s+"))
        t[11].toLong() + t[12].toLong()
    }.getOrNull()

    private fun readSystemCpu(): SysCpu? = runCatching {
        val first = File("/proc/stat").readLines().firstOrNull { it.startsWith("cpu ") } ?: return null
        val v = first.split(Regex("\\s+")).drop(1).map { it.toLong() }
        // user nice system idle iowait irq softirq steal guest guest_nice
        SysCpu(total = v.sum(), idle = v[3] + v[4])
    }.getOrNull()

    private fun readLoadAverage(): Float? = runCatching {
        File("/proc/loadavg").readText().split(Regex("\\s+"))[0].toFloat()
    }.getOrNull()

    /** Often SELinux-blocked; null when unreadable. */
    private fun readCpuFrequencyMhz(): Int? =
        runCatching { File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq").readText().trim().toInt() / 1000 }
            .getOrNull()

    // --- Storage -------------------------------------------------------------------

    private data class Fs(val total: Long, val free: Long)

    private fun statFs(dir: File): Fs? = runCatching {
        val s = android.os.StatFs(dir.absolutePath)
        Fs(s.totalBytes, s.availableBytes)
    }.getOrNull()

    /** Bounded walk (≤5 000 entries) so sampling never stalls on a huge cache. */
    private fun storageSnapshot(): Long? = runCatching {
        var total = 0L
        var count = 0
        fun walk(f: File) {
            if (count++ > 5_000) return
            if (f.isDirectory) f.listFiles()?.forEach(::walk) else total += f.length()
        }
        appContext.cacheDir?.let(::walk)
        total
    }.getOrNull()

    private companion object {
        const val TICKS_PER_SECOND = 100f // SC_CLK_TCK on Android
    }
}
