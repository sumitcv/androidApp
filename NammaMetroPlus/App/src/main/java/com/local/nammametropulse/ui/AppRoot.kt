package com.local.nammametropulse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.domain.Direction
import com.local.nammametropulse.domain.MetroLine
import com.local.nammametropulse.domain.ParkingCrowd
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.service.CommutePhase
import kotlinx.coroutines.launch

/** The six drawer sections, then Settings below a divider. */
private enum class DrawerSection(val title: String, val icon: String) {
    TRACKER("Live Commute Tracker", "🚇"),
    TIMETABLE("Metro Timetable", "🕒"),
    MAP("Namma Metro Map", "🗺"),
    PARKING("Station Parking Guide", "🅿"),
    WALLET("Metro Card Wallet", "💳"),
    HISTORY("Commute History & Insights", "📊"),
    SETTINGS("Settings", "⚙"),
}

/** Everything the screens can ask the app to do. Built once in the activity from the view model. */
class AppActions(
    val onSelectStation: (code: String, line: MetroLine?) -> Unit,
    val onUseGps: () -> Unit,
    val onSelectLine: (MetroLine) -> Unit,
    val onSelectDirection: (Direction) -> Unit,
    val onHolidayChange: (Boolean) -> Unit,
    val onStartCountdown: () -> Unit,
    val onTravelMode: (com.local.nammametropulse.domain.TravelMode) -> Unit,
    val onGateBuffer: (Int) -> Unit,
    val onLock: (Boolean) -> Unit,
    val onNudge: (Int) -> Unit,
    val onResetOffset: () -> Unit,
    val onSaveOffset: () -> Unit,
    val onSwitchNext: () -> Unit,
    val onLaunchSavedRoute: (Long) -> Unit,
    val onDeleteSavedRoute: (Long) -> Unit,
    val onSaveRoute: (String) -> Unit,
    val onDismissNotice: () -> Unit,
    val onFeedback: (Boolean) -> Unit,
    val onCaught: () -> Unit,
    val onMissed: () -> Unit,
    val onStopCommute: () -> Unit,
    val onChooseDestination: (String) -> Unit,
    val onSkipDestination: () -> Unit,
    val onFinishJourney: () -> Unit,
    val onThreshold: (Int) -> Unit,
    val onSwitchMode: (com.local.nammametropulse.domain.SwitchMode) -> Unit,
    val onTransferBuffer: (Int) -> Unit,
    val onApplySuggestion: (com.local.nammametropulse.domain.ThresholdSuggestion) -> Unit,
    val onClearOverride: (String) -> Unit,
    val onClearHistory: () -> Unit,
    val onRequestPermissions: () -> Unit,
    val onOpenAppSettings: () -> Unit,
    val onOpenLocationSettings: () -> Unit,
)

/** Everything the drawer modules can ask for. Built once in the activity from the pro view model. */
class ProActions(
    val onSetEndpoint: (String) -> Unit,
    val onSyncNow: () -> Unit,
    val onSetCrowd: (String, ParkingCrowd) -> Unit,
    val onClearCrowd: (String) -> Unit,
    val onSaveParking: (ParkingInfo) -> Unit,
    val onResetParking: (String) -> Unit,
    val wallet: WalletActions,
)

/** Picks the screen from the commute phase; while idle it shows the drawer with its sections. */
@Composable
fun AppRoot(state: MainUiState, pro: ProUiState, permissions: PermissionSnapshot, actions: AppActions, proActions: ProActions) {
    when (state.commute.phase) {
        CommutePhase.PRE_BOARDING -> PreBoardingScreen(
            state = state,
            onFeedback = actions.onFeedback,
            onCaught = actions.onCaught,
            onMissed = actions.onMissed,
            onStop = actions.onStopCommute,
            onLock = actions.onLock,
            onSwitchNext = actions.onSwitchNext,
            onTravelMode = actions.onTravelMode,
            onNudge = actions.onNudge,
            onResetOffset = actions.onResetOffset,
            onSaveOffset = actions.onSaveOffset,
        )
        CommutePhase.SELECT_DESTINATION -> DestinationPickerScreen(
            state = state,
            onChoose = actions.onChooseDestination,
            onSkip = actions.onSkipDestination,
        )
        CommutePhase.ON_BOARD, CommutePhase.ARRIVED -> JourneyScreen(
            state = state,
            onFinish = actions.onFinishJourney,
            onStop = actions.onStopCommute,
        )
        CommutePhase.IDLE -> DrawerHome(state, pro, permissions, actions, proActions)
    }
}

/** The stations to ring on the map: the one the commuter is at or has chosen. */
private fun mapHighlight(state: MainUiState): MapHighlight {
    val commute = state.commute
    val boarding = commute.preBoarding?.plan?.station?.code
        ?: commute.boarding?.station?.code
        ?: commute.journey?.timeline?.route?.origin?.code
        ?: state.station?.code
    return MapHighlight(boarding, commute.journey?.timeline?.route?.destination?.code)
}

@Composable
private fun DrawerHome(state: MainUiState, pro: ProUiState, permissions: PermissionSnapshot, actions: AppActions, proActions: ProActions) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var section by rememberSaveable { mutableStateOf(DrawerSection.TRACKER) }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = section != DrawerSection.TRACKER && drawerState.isClosed) { section = DrawerSection.TRACKER }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Text("Namma Metro Pulse Pro", fontSize = 22.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                    Text("Offline-first metro companion", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DrawerSection.entries.forEach { item ->
                    if (item == DrawerSection.SETTINGS) HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 16.dp))
                    NavigationDrawerItem(
                        label = { Text(item.title, fontWeight = FontWeight.SemiBold) },
                        icon = { Text(item.icon, fontSize = 18.sp) },
                        selected = item == section,
                        onClick = {
                            section = item
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰", fontSize = 22.sp) }
                    Text(section.title, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                }
            }
            // The top bar already takes the status bar space, so the screens below must not add it again.
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .consumeWindowInsets(WindowInsets.statusBars)
                    .navigationBarsPadding(),
            ) {
                when (section) {
                    DrawerSection.TRACKER -> HomeScreen(
                        state = state,
                        permissions = permissions,
                        onSelectStation = actions.onSelectStation,
                        onUseGps = actions.onUseGps,
                        onSelectLine = actions.onSelectLine,
                        onSelectDirection = actions.onSelectDirection,
                        onHolidayChange = actions.onHolidayChange,
                        onStartCountdown = actions.onStartCountdown,
                        onTravelMode = actions.onTravelMode,
                        onGateBuffer = actions.onGateBuffer,
                        onLaunchSavedRoute = actions.onLaunchSavedRoute,
                        onDeleteSavedRoute = actions.onDeleteSavedRoute,
                        onSaveRoute = actions.onSaveRoute,
                        onDismissNotice = actions.onDismissNotice,
                        onRequestPermissions = actions.onRequestPermissions,
                        onOpenAppSettings = actions.onOpenAppSettings,
                        onOpenLocationSettings = actions.onOpenLocationSettings,
                    )
                    DrawerSection.TIMETABLE -> TimetableScreen(pro, proActions.onSetEndpoint, proActions.onSyncNow)
                    DrawerSection.MAP -> MetroMapScreen(
                        model = pro.mapModel,
                        highlight = mapHighlight(state),
                        onUseStation = { code ->
                            actions.onSelectStation(code, null)
                            section = DrawerSection.TRACKER
                        },
                    )
                    DrawerSection.PARKING -> ParkingScreen(
                        pro = pro,
                        onSetCrowd = proActions.onSetCrowd,
                        onClearCrowd = proActions.onClearCrowd,
                        onSaveParking = proActions.onSaveParking,
                        onResetParking = proActions.onResetParking,
                    )
                    DrawerSection.WALLET -> WalletScreen(pro, proActions.wallet)
                    DrawerSection.HISTORY -> HistoryScreen(state, actions.onApplySuggestion, actions.onClearHistory)
                    DrawerSection.SETTINGS -> SettingsScreen(
                        state = state,
                        onThreshold = actions.onThreshold,
                        onSwitchMode = actions.onSwitchMode,
                        onTransferBuffer = actions.onTransferBuffer,
                        onClearOverride = actions.onClearOverride,
                    )
                }
            }
        }
    }
}
