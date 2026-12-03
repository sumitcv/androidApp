package com.local.drivetelemetry

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private enum class AppScreen { DASHBOARD, HISTORY }

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            pendingActionAfterPermission?.let { LocationTrackingService.send(this, it) }
        }
        pendingActionAfterPermission = null
    }
    private var pendingActionAfterPermission: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()
        setContent {
            DriveTelemetryTheme { AppRoot() }
        }
    }

    override fun onStart() {
        super.onStart()
        TelemetryHub.isDashboardVisible = true
        // Show live speed as soon as the dashboard is visible (GPS on, no trip yet).
        sendWithPermission(LocationTrackingService.ACTION_START_MONITORING)
    }

    override fun onStop() {
        TelemetryHub.isDashboardVisible = false
        // Leaving the screen with no trip and Auto mode off: switch GPS off to save battery.
        LocationTrackingService.send(this, LocationTrackingService.ACTION_STOP_IF_IDLE)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    /** Runs a service action now, or after the user grants location permission. */
    fun sendWithPermission(action: String) {
        if (LocationTrackingService.hasLocationPermission(this)) {
            LocationTrackingService.send(this, action)
            return
        }
        pendingActionAfterPermission = action
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    /** Full-screen dashboard: hide status/navigation bars (swipe from an edge to show them briefly). */
    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    @Composable
    private fun AppRoot() {
        val context = LocalContext.current
        val settings = remember { TripSettings.get(context) }
        val dao = remember { TripDatabase.get(context).tripDao() }
        val scope = rememberCoroutineScope()

        val snapshot by TelemetryHub.snapshot.collectAsStateWithLifecycle()
        val speedLimitKmh by settings.speedLimitKmh.collectAsStateWithLifecycle()
        val isAutoMode by settings.isAutoMode.collectAsStateWithLifecycle()
        var screen by rememberSaveable { mutableStateOf(AppScreen.DASHBOARD) }

        KeepScreenOn(isEnabled = snapshot.isTripActive)

        when (screen) {
            AppScreen.DASHBOARD -> DashboardScreen(
                snapshot = snapshot,
                speedLimitKmh = speedLimitKmh,
                isAutoMode = isAutoMode,
                onStart = { sendWithPermission(LocationTrackingService.ACTION_START_TRIP) },
                onPause = { LocationTrackingService.send(context, LocationTrackingService.ACTION_PAUSE_TRIP) },
                onResume = { LocationTrackingService.send(context, LocationTrackingService.ACTION_RESUME_TRIP) },
                onStop = { LocationTrackingService.send(context, LocationTrackingService.ACTION_STOP_TRIP) },
                onSpeedLimitChange = settings::setSpeedLimitKmh,
                onAutoModeChange = { isEnabled ->
                    settings.setAutoMode(isEnabled)
                    if (isEnabled) sendWithPermission(LocationTrackingService.ACTION_START_MONITORING)
                },
                onOpenHistory = { screen = AppScreen.HISTORY },
            )
            AppScreen.HISTORY -> {
                val trips by remember { dao.observeAll() }.collectAsStateWithLifecycle(initialValue = emptyList())
                TripHistoryScreen(
                    trips = trips,
                    onBack = { screen = AppScreen.DASHBOARD },
                    onExport = { trip -> scope.launch { TripCSVExporter.share(context, trip) } },
                    onDelete = { trip -> TripDatabase.writeScope.launch { dao.delete(trip) } },
                )
            }
        }
    }
}

/** Keeps the display on while a trip is active (same as FLAG_KEEP_SCREEN_ON on this window). */
@Composable
private fun KeepScreenOn(isEnabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(isEnabled) {
        view.keepScreenOn = isEnabled
        onDispose { view.keepScreenOn = false }
    }
}
