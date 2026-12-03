package com.local.rfsignalmonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.rfsignalmonitor.ui.DashboardScreen
import com.local.rfsignalmonitor.ui.MonitorViewModel
import com.local.rfsignalmonitor.ui.PermissionGate
import com.local.rfsignalmonitor.ui.RFTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MonitorViewModel by viewModels {
        MonitorViewModel.factory((application as RFMonitorApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RFTheme {
                PermissionGate(onOpenAppSettings = viewModel::openAppSettings) {
                    // Only reached once permissions are granted.
                    LaunchedEffect(Unit) { viewModel.startMonitoring() }
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    DashboardScreen(
                        state = state,
                        onSelectSlot = viewModel::selectSlot,
                        onOpenRadioMenu = viewModel::openRadioMenu,
                        onSmartRefresh = viewModel::beginSmartRefresh,
                        onCancelRefresh = viewModel::cancelSmartRefresh,
                        onTogglePing = viewModel::togglePing,
                        onSelectPingHost = viewModel::selectPingHost,
                        onMessageShown = viewModel::consumeMessage,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Completes a Smart Network Refresh when the user returns from the airplane-mode screen.
        viewModel.onAppResumed()
    }
}
