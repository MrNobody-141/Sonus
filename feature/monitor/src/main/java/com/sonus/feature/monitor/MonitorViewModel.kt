package com.sonus.feature.monitor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the sampling job for the Performance screen.
 *
 * Sampling is explicit ([startSampling]/[stopSampling], called from the screen's
 * lifecycle) rather than init-time: the sampler reads `/proc` every second, so it
 * must only run while the monitor is actually visible — the Android-friendly
 * pattern for any periodic work (no wake locks, no background job, no permission).
 */
class MonitorViewModel(
    private val sampler: PerformanceSampler,
) : ViewModel() {

    private val _snapshot = MutableStateFlow<DevicePerformanceSnapshot?>(null)
    val snapshot: StateFlow<DevicePerformanceSnapshot?> = _snapshot.asStateFlow()

    private var job: Job? = null

    fun startSampling() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            sampler.snapshots().collect { _snapshot.value = it }
        }
    }

    fun stopSampling() {
        job?.cancel()
        job = null
    }

    override fun onCleared() {
        stopSampling()
        super.onCleared()
    }
}
