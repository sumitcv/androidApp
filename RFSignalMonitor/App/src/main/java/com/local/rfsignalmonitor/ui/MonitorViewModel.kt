package com.local.rfsignalmonitor.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.local.rfsignalmonitor.AppContainer
import com.local.rfsignalmonitor.domain.PingRepository
import com.local.rfsignalmonitor.domain.PingSample
import com.local.rfsignalmonitor.domain.PingStats
import com.local.rfsignalmonitor.domain.RadioMenuResult
import com.local.rfsignalmonitor.domain.RadioToolsRepository
import com.local.rfsignalmonitor.domain.RefreshLogEntry
import com.local.rfsignalmonitor.domain.SignalMath
import com.local.rfsignalmonitor.domain.SignalSample
import com.local.rfsignalmonitor.domain.SimSnapshot
import com.local.rfsignalmonitor.domain.TelephonyRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PingUiState(
    val isRunning: Boolean = false,
    val host: String = MonitorViewModel.PING_HOSTS.first(),
    val stats: PingStats? = null,
    val recent: List<PingSample> = emptyList(),
)

data class RefreshUiState(
    /** Slot waiting for the user to come back from the airplane-mode screen. */
    val pendingSlot: Int? = null,
    val isMeasuring: Boolean = false,
    val log: List<RefreshLogEntry> = emptyList(),
)

data class DashboardUiState(
    val isMonitoring: Boolean = false,
    val sims: List<SimSnapshot> = emptyList(),
    val selectedSlot: Int = 0,
    /** Last 60 s of RSRP/SINR per SIM slot (one point every 2 s). */
    val history: Map<Int, List<SignalSample>> = emptyMap(),
    val ping: PingUiState = PingUiState(),
    val refresh: RefreshUiState = RefreshUiState(),
    /** One-off message for a snackbar (radio menu result, refresh hints). */
    val message: String? = null,
) {
    val selectedSim: SimSnapshot? get() = sims.firstOrNull { it.slotIndex == selectedSlot } ?: sims.firstOrNull()
}

class MonitorViewModel(
    private val telephonyRepository: TelephonyRepository,
    private val pingRepository: PingRepository,
    private val radioToolsRepository: RadioToolsRepository,
) : ViewModel() {

    companion object {
        const val UPDATE_INTERVAL_MS = 2_000L
        const val HISTORY_WINDOW_MS = 60_000L
        const val PING_INTERVAL_MS = 1_000L
        const val PING_WINDOW = 30
        /** Time to let the radio re-attach after airplane mode before taking the "after" reading. */
        const val REFRESH_SETTLE_MS = 8_000L
        const val REFRESH_MAX_WAIT_MS = 25_000L
        val PING_HOSTS = listOf("8.8.8.8", "1.1.1.1", "google.com")

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MonitorViewModel(container.telephonyRepository, container.pingRepository, container.radioToolsRepository)
            }
        }
    }

    private val mutableState = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = mutableState.asStateFlow()

    private var monitorJob: Job? = null
    private var pingJob: Job? = null
    private var refreshBefore: SimSnapshot? = null

    // ---- live monitoring --------------------------------------------------------------------

    /** Safe to call repeatedly (e.g. every time permissions are confirmed). */
    fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        mutableState.update { it.copy(isMonitoring = true) }
        monitorJob = viewModelScope.launch {
            telephonyRepository.observeSims(UPDATE_INTERVAL_MS).collect { sims -> onSims(sims) }
        }
    }

    private fun onSims(sims: List<SimSnapshot>) {
        val now = System.currentTimeMillis()
        mutableState.update { current ->
            val history = current.history.toMutableMap()
            sims.forEach { sim ->
                val points = history[sim.slotIndex].orEmpty()
                // Callbacks can fire many times a second; keep one point per ~2 s for the graph.
                val isDue = points.isEmpty() || now - points.last().timestampMillis >= UPDATE_INTERVAL_MS - 100
                if (isDue) {
                    history[sim.slotIndex] = (points + SignalSample(now, sim.primaryRsrp, sim.primarySinr))
                        .filter { now - it.timestampMillis <= HISTORY_WINDOW_MS }
                }
            }
            val selected = if (sims.any { it.slotIndex == current.selectedSlot }) current.selectedSlot else sims.firstOrNull()?.slotIndex ?: 0
            current.copy(sims = sims, history = history, selectedSlot = selected)
        }
    }

    fun selectSlot(slotIndex: Int) = mutableState.update { it.copy(selectedSlot = slotIndex) }

    fun consumeMessage() = mutableState.update { it.copy(message = null) }

    // ---- ping & jitter ----------------------------------------------------------------------

    fun selectPingHost(host: String) {
        val wasRunning = pingJob?.isActive == true
        stopPing()
        mutableState.update { it.copy(ping = PingUiState(host = host)) }
        if (wasRunning) startPing()
    }

    fun togglePing() = if (pingJob?.isActive == true) stopPing() else startPing()

    private fun startPing() {
        val host = mutableState.value.ping.host
        mutableState.update { it.copy(ping = it.ping.copy(isRunning = true, recent = emptyList(), stats = null)) }
        pingJob = viewModelScope.launch {
            pingRepository.pingStream(host, PING_INTERVAL_MS).collect { sample ->
                mutableState.update { current ->
                    val recent = (current.ping.recent + sample).takeLast(PING_WINDOW)
                    current.copy(ping = current.ping.copy(recent = recent, stats = SignalMath.pingStats(recent)))
                }
            }
        }
    }

    private fun stopPing() {
        pingJob?.cancel()
        pingJob = null
        mutableState.update { it.copy(ping = it.ping.copy(isRunning = false)) }
    }

    // ---- tools ------------------------------------------------------------------------------

    fun openRadioMenu() {
        val message = when (val result = radioToolsRepository.openHiddenRadioMenu()) {
            is RadioMenuResult.Opened -> "Opened ${result.via}. Use \"Set preferred network type\" to pick NR only / LTE only."
            RadioMenuResult.DialerCodeOpened -> "Dialer opened with *#*#4636#*#*. Press call (or it opens by itself) → Phone information."
            RadioMenuResult.NotAvailable -> "This phone hides the radio menu. Try dialling *#*#4636#*#* manually."
        }
        mutableState.update { it.copy(message = message) }
    }

    /** Step 1: remember the current cell, then send the user to toggle airplane mode / mobile data. */
    fun beginSmartRefresh() {
        val sim = mutableState.value.selectedSim ?: run {
            mutableState.update { it.copy(message = "No active SIM to refresh.") }
            return
        }
        refreshBefore = sim
        mutableState.update { it.copy(refresh = it.refresh.copy(pendingSlot = sim.slotIndex, isMeasuring = false)) }
        if (!radioToolsRepository.openNetworkResetScreen()) {
            mutableState.update {
                it.copy(message = "Could not open network settings. Toggle airplane mode from Quick Settings, then come back.")
            }
        }
    }

    /** Step 2 (called from Activity.onResume): wait for the radio to settle, then log before vs after. */
    fun onAppResumed() {
        val pendingSlot = mutableState.value.refresh.pendingSlot ?: return
        if (mutableState.value.refresh.isMeasuring) return
        val before = refreshBefore ?: return
        mutableState.update { it.copy(refresh = it.refresh.copy(isMeasuring = true)) }
        viewModelScope.launch {
            delay(REFRESH_SETTLE_MS)
            var waited = REFRESH_SETTLE_MS
            while (waited < REFRESH_MAX_WAIT_MS && simFor(pendingSlot)?.isInService != true) {
                delay(1_000)
                waited += 1_000
            }
            val after = simFor(pendingSlot)
            val entry = RefreshLogEntry(
                timestampMillis = System.currentTimeMillis(),
                slotIndex = pendingSlot,
                beforePci = before.servingPci,
                afterPci = after?.servingPci,
                beforeRsrp = before.primaryRsrp,
                afterRsrp = after?.primaryRsrp,
                beforeSinr = before.primarySinr,
                afterSinr = after?.primarySinr,
                beforeMode = before.mode,
                afterMode = after?.mode ?: before.mode,
            )
            refreshBefore = null
            mutableState.update {
                it.copy(refresh = RefreshUiState(pendingSlot = null, isMeasuring = false, log = listOf(entry) + it.refresh.log))
            }
        }
    }

    fun cancelSmartRefresh() {
        refreshBefore = null
        mutableState.update { it.copy(refresh = it.refresh.copy(pendingSlot = null, isMeasuring = false)) }
    }

    fun openAppSettings() = radioToolsRepository.openAppSettings()

    private fun simFor(slotIndex: Int): SimSnapshot? = mutableState.value.sims.firstOrNull { it.slotIndex == slotIndex }
}
