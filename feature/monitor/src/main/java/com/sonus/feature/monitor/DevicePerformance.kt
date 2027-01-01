package com.sonus.feature.monitor

/**
 * One sample of everything Android lets an ordinary app measure about the device
 * and about itself — no permissions required for any field here.
 *
 * Platform reality encoded in the nullability: some readings (SoC thermal zones,
 * CPU frequency, battery energy counter) are blocked by SELinux / OEM policy on
 * many devices. Those fields stay `null` and the UI renders "Not available"
 * instead of pretending. Everything else comes from public, permission-free APIs:
 * ActivityManager, Debug.MemoryInfo, /proc/self/stat, /proc/stat, BatteryManager
 * sticky intent, PowerManager thermal APIs, StatFs, TrafficStats.
 */
data class DevicePerformanceSnapshot(
    val sampledAtEpochMs: Long,
    // Memory
    val totalRamBytes: Long?,
    val availableRamBytes: Long?,
    val lowMemory: Boolean?,
    val appPssBytes: Long?,
    val appPrivateDirtyBytes: Long?,
    val heapUsedBytes: Long?,
    val heapMaxBytes: Long?,
    // CPU
    val appCpuPercent: Float?,
    val systemCpuPercent: Float?,
    val cpuCores: Int,
    val cpuFrequencyMhz: Int?,
    val loadAverage1m: Float?,
    // Battery (from the sticky ACTION_BATTERY_CHANGED intent + BatteryManager)
    val batteryLevelPercent: Int?,
    val batteryStatus: String?,
    val batteryHealth: String?,
    val batteryTemperatureC: Float?,
    val batteryVoltageMv: Int?,
    val batteryPlugged: String?,
    val batteryEnergyNowNwh: Long?,
    // Thermal (PowerManager)
    val thermalStatusLabel: String?,
    val thermalHeadroom: Float?,
    val thermalZonesC: List<ThermalZone>,
    // Storage (app data volume)
    val storageTotalBytes: Long?,
    val storageFreeBytes: Long?,
    val appCacheBytes: Long?,
    // Network (cumulative since boot)
    val totalRxBytes: Long?,
    val totalTxBytes: Long?,
    // Device / uptime
    val uptimeSeconds: Long,
    val deviceModel: String,
    val androidVersion: String,
    val abi: String,
)

/** One readable thermal zone (battery/CPU/GPU…) that Android didn't block. */
data class ThermalZone(val type: String, val temperatureC: Float)
