package com.local.nammametropulse

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.local.nammametropulse.data.UserPreferences
import com.local.nammametropulse.ui.AppActions
import com.local.nammametropulse.ui.AppRoot
import com.local.nammametropulse.ui.ProActions
import com.local.nammametropulse.ui.ProViewModel
import com.local.nammametropulse.ui.WalletActions
import com.local.nammametropulse.ui.MainViewModel
import com.local.nammametropulse.ui.NammaMetroTheme
import com.local.nammametropulse.ui.PermissionRationaleDialog
import com.local.nammametropulse.ui.PermissionSnapshot

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val proViewModel: ProViewModel by viewModels()
    private lateinit var preferences: UserPreferences

    private var permissions by mutableStateOf(PermissionSnapshot())
    private var isRationaleVisible by mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            preferences.hasRequestedPermissions = true
            refreshPermissions()
            viewModel.refreshLocation()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preferences = UserPreferences(this)
        refreshPermissions()
        // First launch without location: explain before the system dialog appears.
        isRationaleVisible = !permissions.hasLocation && !preferences.hasRequestedPermissions

        setContent {
            NammaMetroTheme {
                AppContent()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onScreenVisible(true)
    }

    override fun onResume() {
        super.onResume()
        // The user may have changed permissions or the GPS switch in Settings.
        refreshPermissions()
        viewModel.refreshLocation()
    }

    override fun onStop() {
        viewModel.onScreenVisible(false)
        super.onStop()
    }

    @Composable
    private fun AppContent() {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val pro by proViewModel.uiState.collectAsStateWithLifecycle()

        AppRoot(
            state = state,
            pro = pro,
            permissions = permissions,
            actions = remember { buildActions() },
            proActions = remember { buildProActions() },
        )

        if (isRationaleVisible) {
            PermissionRationaleDialog(
                onContinue = {
                    isRationaleVisible = false
                    requestPermissions()
                },
                onDismiss = { isRationaleVisible = false },
            )
        }
    }

    private fun buildProActions() = ProActions(
        onSetEndpoint = proViewModel::setDataEndpoint,
        onSyncNow = proViewModel::syncNow,
        onSetCrowd = proViewModel::setCrowd,
        onClearCrowd = proViewModel::clearCrowd,
        onSaveParking = proViewModel::saveParking,
        onResetParking = proViewModel::resetParking,
        wallet = WalletActions(
            onSelectCard = proViewModel::selectCard,
            onAddCard = proViewModel::addCard,
            onUpdateCard = proViewModel::updateCard,
            onDeleteCard = proViewModel::deleteCard,
            onTopUp = proViewModel::topUp,
            onEditBalance = proViewModel::editBalance,
            onSetActive = proViewModel::setActiveCard,
            onSetAutoDeduct = proViewModel::setAutoDeduct,
            onSetPortalUrl = proViewModel::setBalancePortalUrl,
            newCameraFile = proViewModel::newCameraFile,
            cameraUri = proViewModel::cameraUri,
            finishCamera = proViewModel::finishCameraPhoto,
            importPhoto = proViewModel::importPhoto,
            discardPhoto = proViewModel::discardPhoto,
        ),
    )

    private fun buildActions() = AppActions(
        onSelectStation = viewModel::selectStation,
        onUseGps = viewModel::useGps,
        onSelectLine = viewModel::selectLine,
        onSelectDirection = viewModel::selectDirection,
        onHolidayChange = viewModel::setHolidayToday,
        onStartCountdown = viewModel::startCountdown,
        onTravelMode = viewModel::setTravelMode,
        onGateBuffer = viewModel::setGateBuffer,
        onLock = viewModel::setLocked,
        onNudge = viewModel::nudgeCountdown,
        onResetOffset = viewModel::resetOffset,
        onSaveOffset = viewModel::saveOffset,
        onSwitchNext = viewModel::switchToNext,
        onLaunchSavedRoute = viewModel::launchSavedRoute,
        onDeleteSavedRoute = viewModel::deleteRoute,
        onSaveRoute = viewModel::saveRouteFromCurrentStation,
        onDismissNotice = viewModel::dismissNotice,
        onFeedback = viewModel::answerFeedback,
        onCaught = viewModel::caughtTheTrain,
        onMissed = viewModel::missedIt,
        onStopCommute = viewModel::stopCommute,
        onChooseDestination = viewModel::chooseDestination,
        onSkipDestination = viewModel::skipDestination,
        onFinishJourney = viewModel::finishJourney,
        onThreshold = viewModel::setThreshold,
        onSwitchMode = viewModel::setSwitchMode,
        onTransferBuffer = viewModel::setTransferBuffer,
        onApplySuggestion = viewModel::applySuggestion,
        onClearOverride = viewModel::clearStationOverride,
        onClearHistory = viewModel::clearHistory,
        onRequestPermissions = ::requestPermissions,
        onOpenAppSettings = ::openAppSettings,
        onOpenLocationSettings = ::openLocationSettings,
    )

    // ---- permissions ----------------------------------------------------------------------

    private fun requestPermissions() {
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(wanted.toTypedArray())
    }

    private fun refreshPermissions() {
        val hasFine = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        val hasLocation = hasFine || isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
        val hasNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || isGranted(Manifest.permission.POST_NOTIFICATIONS)
        val isGpsOn = getSystemService(LocationManager::class.java)?.isLocationEnabled ?: true
        val hasRequested = preferences.hasRequestedPermissions
        // After a request, "no rationale" + still denied means the system will not show the dialog again.
        val isPermanentlyDenied = !hasLocation && hasRequested &&
            !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
        permissions = PermissionSnapshot(
            hasLocation = hasLocation,
            hasPreciseLocation = hasFine,
            hasNotifications = hasNotifications,
            isGpsOn = isGpsOn,
            isLocationPermanentlyDenied = isPermanentlyDenied,
            hasRequestedBefore = hasRequested,
        )
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun openLocationSettings() {
        startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }
}
