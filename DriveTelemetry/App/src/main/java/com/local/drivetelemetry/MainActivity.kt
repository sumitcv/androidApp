package com.local.drivetelemetry

import android.Manifest
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra that makes the app open on a tab, for example from the "Parking spot saved" notification. */
        const val EXTRA_OPEN_TAB = "openTab"
        const val TAB_SAVED_SPOTS = "spots"
        private const val MESSAGE_VISIBLE_MS = 5_000L
        private val SHORT_SCREEN_HEIGHT = 480.dp
    }

    private val viewModel: DriveViewModel by viewModels()

    private var locationProblem by mutableStateOf(LocationProblem.NONE)
    private var hasAskedForPermission = false
    private var requestedTab by mutableStateOf<DriveTab?>(null)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hasAskedForPermission = true
        refreshLocationProblem()
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            pendingActionAfterPermission?.let { LocationTrackingService.send(this, it) }
        }
        pendingActionAfterPermission = null
    }
    private var pendingActionAfterPermission: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()
        readRequestedTab(intent)
        setContent {
            DriveTelemetryTheme { AppRoot() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readRequestedTab(intent)
    }

    private fun readRequestedTab(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN_TAB) == TAB_SAVED_SPOTS) requestedTab = DriveTab.SAVED_SPOTS
    }

    override fun onStart() {
        super.onStart()
        TelemetryHub.isDashboardVisible = true
        refreshLocationProblem()
        // Show live speed as soon as the dashboard is visible (GPS on, no trip yet).
        sendWithPermission(LocationTrackingService.ACTION_START_MONITORING)
    }

    override fun onResume() {
        super.onResume()
        // The driver may have just switched location on, or allowed precise location, in Settings.
        refreshLocationProblem()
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

    /** Works out why there would be no GPS position, so the dashboard can say it. */
    private fun refreshLocationProblem() {
        locationProblem = when {
            !LocationTrackingService.hasLocationPermission(this) -> LocationProblem.PERMISSION
            getSystemService(LocationManager::class.java)?.isLocationEnabled == false -> LocationProblem.SERVICES_OFF
            else -> LocationProblem.NONE
        }
    }

    private fun fixLocationProblem() {
        when (locationProblem) {
            LocationProblem.SERVICES_OFF -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            LocationProblem.PERMISSION -> {
                // After "don't ask again" the system dialog no longer appears, so go to the app's settings instead.
                val isBlocked = hasAskedForPermission && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                if (isBlocked) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                } else {
                    sendWithPermission(LocationTrackingService.ACTION_START_MONITORING)
                }
            }
            LocationProblem.NONE -> Unit
        }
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
        val settings = viewModel.settings

        val snapshot by TelemetryHub.snapshot.collectAsStateWithLifecycle()
        val speedLimitKmh by settings.speedLimitKmh.collectAsStateWithLifecycle()
        val isAutoMode by settings.isAutoMode.collectAsStateWithLifecycle()
        val trips by viewModel.trips.collectAsStateWithLifecycle()
        val eventsByTrip by viewModel.eventsByTrip.collectAsStateWithLifecycle()
        val spots by viewModel.spots.collectAsStateWithLifecycle()

        var tab by rememberSaveable { mutableStateOf(DriveTab.DRIVE) }
        var message by remember { mutableStateOf<UiMessage?>(null) }
        var renameSpotId by remember { mutableStateOf<Long?>(null) }

        // A notification can ask for a tab to be opened.
        LaunchedEffect(requestedTab) {
            requestedTab?.let { tab = it }
            requestedTab = null
        }
        // Confirmations from the service ("Parking spot saved") and from the buttons ("Location saved").
        LaunchedEffect(Unit) {
            merge(viewModel.messages, TelemetryHub.messages.map { UiMessage(id = System.nanoTime(), text = it) })
                .collect { message = it }
        }
        LaunchedEffect(message?.id) {
            val shown = message ?: return@LaunchedEffect
            delay(MESSAGE_VISIBLE_MS)
            if (message?.id == shown.id) message = null
        }

        KeepScreenOn(isEnabled = snapshot.isTripActive)

        // What the selected tab shows, plus the message bar over it.
        val content: @Composable BoxScope.() -> Unit = {
            when (tab) {
                DriveTab.DRIVE -> DashboardScreen(
                    snapshot = snapshot,
                    locationProblem = locationProblem,
                    onFixLocationProblem = ::fixLocationProblem,
                    speedLimitKmh = speedLimitKmh,
                    isAutoMode = isAutoMode,
                    onStart = { sendWithPermission(LocationTrackingService.ACTION_START_TRIP) },
                    onPause = { LocationTrackingService.send(context, LocationTrackingService.ACTION_PAUSE_TRIP) },
                    onResume = { LocationTrackingService.send(context, LocationTrackingService.ACTION_RESUME_TRIP) },
                    onStop = { LocationTrackingService.send(context, LocationTrackingService.ACTION_STOP_TRIP) },
                    onSpeedLimitAdjust = settings::adjustSpeedLimit,
                    onAutoModeChange = { isEnabled ->
                        settings.setAutoMode(isEnabled)
                        if (isEnabled) sendWithPermission(LocationTrackingService.ACTION_START_MONITORING)
                    },
                    onOpenHistory = { tab = DriveTab.TRIPS },
                    onSaveLocation = viewModel::saveCurrentLocation,
                )
                DriveTab.TRIPS -> TripsScreen(
                    trips = trips,
                    eventsByTrip = eventsByTrip,
                    onExport = viewModel::exportTrip,
                    onDelete = viewModel::deleteTrip,
                )
                DriveTab.SAVED_SPOTS -> SavedSpotsScreen(
                    spots = spots,
                    actions = SpotActions(
                        onOpenInMaps = { viewModel.openInMaps(context, it) },
                        onRename = { renameSpotId = it.id },
                        onTogglePin = viewModel::togglePin,
                        onUpdateToHere = viewModel::updateSpotToCurrentLocation,
                        onDelete = { viewModel.deleteSpot(it.id) },
                    ),
                )
                DriveTab.SETTINGS -> AppSettingsScreen(settings)
            }

            val shown = message
            if (shown != null) {
                MessageBar(
                    message = shown,
                    onAction = {
                        shown.spotId?.let { renameSpotId = it }
                        message = null
                    },
                    onDismiss = { message = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        BoxWithConstraints(Modifier.fillMaxSize().background(AMOLED_BLACK).safeDrawingPadding()) {
            // A phone held sideways is about 360 dp tall: the tabs go down the left edge so the speed keeps its height.
            val isShortLandscape = maxWidth > maxHeight && maxHeight < SHORT_SCREEN_HEIGHT
            if (isShortLandscape) {
                Row(Modifier.fillMaxSize()) {
                    DrivingTabRail(selected = tab, onSelect = { tab = it })
                    Box(Modifier.weight(1f).fillMaxHeight()) { content() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    DrivingTabBar(selected = tab, onSelect = { tab = it })
                    Box(Modifier.weight(1f).fillMaxWidth()) { content() }
                }
            }
        }

        val renameId = renameSpotId
        val spotToRename = renameId?.let { id -> spots.firstOrNull { it.id == id } }
        if (spotToRename != null) {
            RenameSpotDialog(
                spot = spotToRename,
                onSave = { label, note ->
                    viewModel.renameSpot(spotToRename.id, label, note)
                    renameSpotId = null
                },
                onDismiss = { renameSpotId = null },
            )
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
