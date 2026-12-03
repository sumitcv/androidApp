package com.local.rfsignalmonitor.domain

import kotlinx.coroutines.flow.Flow

/** Live cellular telemetry for every active SIM. */
interface TelephonyRepository {
    /** Emits the current state of all active SIMs, at least every [intervalMillis] and on every radio callback. */
    fun observeSims(intervalMillis: Long): Flow<List<SimSnapshot>>
}

/** Latency / jitter probe. */
interface PingRepository {
    /** Emits one sample per [intervalMillis]; null latency means the probe timed out or failed. */
    fun pingStream(host: String, intervalMillis: Long): Flow<PingSample>
}

/** Launchers for system screens the app is not allowed to drive itself. */
interface RadioToolsRepository {
    fun openHiddenRadioMenu(): RadioMenuResult
    /** Opens the best available screen for toggling airplane mode / mobile data. Returns false if none exists. */
    fun openNetworkResetScreen(): Boolean
    fun openAppSettings()
}
