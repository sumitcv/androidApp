package com.paperaqi.UI

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import com.paperaqi.Domain.WeatherText
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paperaqi.UI.Theme.LABEL_STYLE
import com.paperaqi.UI.Theme.PaperColors
import kotlinx.coroutines.delay

private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)
private const val CLOCK_TICK_MS = 30_000L
private val SYNC_BAR_HEIGHT = 3.dp

@Composable
fun HomeScreen(onOpenHistory: () -> Unit, viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var hasAskedPermission by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        viewModel.onPermissionResult(result.values.any { it })
    }

    // The one global refresh: GPS location (asks for permission if missing) plus every pinned city.
    val refreshEverything = {
        val isPermitted = hasLocationPermission(context)
        viewModel.refreshAll(includeHero = isPermitted)
        if (!isPermitted) permissionLauncher.launch(LOCATION_PERMISSIONS)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = hasLocationPermission(context)
        when {
            granted -> viewModel.onResumed(hasPermission = true)
            !hasAskedPermission -> {
                hasAskedPermission = true
                permissionLauncher.launch(LOCATION_PERMISSIONS)
            }
            else -> viewModel.onResumed(hasPermission = false)
        }
    }

    val nowMillis by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(CLOCK_TICK_MS)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        containerColor = PaperColors.PAPER,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = PaperColors.INK_BORDER,
                    contentColor = PaperColors.PAPER,
                    shape = RoundedCornerShape(4.dp)
                )
            }
        }
    ) { innerPadding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SyncHeader(state = state, nowMillis = nowMillis, onRefresh = refreshEverything)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "search") {
                    SearchBar(
                        query = state.searchQuery,
                        isSearching = state.isSearching,
                        onQueryChange = viewModel::onSearchQueryChange,
                        onSearch = viewModel::search,
                        onClear = viewModel::clearSearch
                    )
                }

                item(key = "hero") {
                    HeroCard(
                        hero = state.hero,
                        isCached = state.heroIsCached,
                        isLoading = state.isHeroLoading,
                        heroError = state.heroError,
                        locationIssue = state.locationIssue,
                        nowMillis = nowMillis,
                        onRefresh = refreshEverything,
                        onOpenHistory = onOpenHistory,
                        onRequestPermission = { permissionLauncher.launch(LOCATION_PERMISSIONS) },
                        onOpenAppSettings = { openAppSettings(context) },
                        onOpenLocationSettings = { openLocationSettings(context) }
                    )
                }

                item(key = "pinnedTitle") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("PINNED CITIES", style = LABEL_STYLE, modifier = Modifier.weight(1f))
                        Text("${state.pinned.size}", style = LABEL_STYLE)
                    }
                }

                item(key = "pinnedTable") {
                    val sortedCities = remember(state.pinned, state.pinnedSort) {
                        state.pinnedSort.apply(state.pinned)
                    }
                    PinnedTable(
                        cities = sortedCities,
                        sort = state.pinnedSort,
                        refreshingIds = state.refreshingIds,
                        onSortSelected = viewModel::onSortSelected,
                        onRemove = viewModel::removePinned
                    )
                }

                item(key = "footer") {
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) {
                        Text(
                            "Data: Open-Meteo (CAMS model). AQI computed per CPCB National AQI " +
                                "(24 h avg PM2.5/PM10/NO2/SO2, 8 h avg O3/CO). Pollutant tiles show the latest hourly values.",
                            fontSize = 10.sp,
                            color = PaperColors.INK_MUTED
                        )
                    }
                }
            }
        }
    }
}

/** Fixed top header: title, unified sync status, the single global refresh button and a sync progress bar. */
@Composable
private fun SyncHeader(state: UIState, nowMillis: Long, onRefresh: () -> Unit) {
    val lastSyncedMillis = remember(state.hero, state.pinned) {
        (listOfNotNull(state.hero?.snapshot?.fetchedAtMillis) + state.pinned.mapNotNull { it.updatedAtMillis })
            .maxOrNull()
    }
    val statusText = when {
        state.isSyncing && state.syncTotal > 0 -> {
            val done = (state.syncTotal - state.pendingCount).coerceIn(0, state.syncTotal)
            "SYNCING $done OF ${state.syncTotal}…"
        }
        state.isSyncing -> "SYNCING…"
        lastSyncedMillis != null -> "CPCB · INDIA · SYNCED ${WeatherText.formatAgo(lastSyncedMillis, nowMillis).uppercase()}"
        else -> "CPCB · INDIA"
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "AIR & WEATHER",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                    color = PaperColors.INK_TEXT
                )
                Text(statusText, style = LABEL_STYLE, fontSize = 10.sp, maxLines = 1)
            }
            GlyphButton(
                glyph = "↻",
                description = "Refresh location and all pinned cities",
                onClick = onRefresh,
                size = 40.dp,
                isBusy = state.isSyncing
            )
        }
        Box(Modifier.fillMaxWidth().height(SYNC_BAR_HEIGHT)) {
            when {
                state.isSyncing && state.syncTotal > 0 -> {
                    val done = (state.syncTotal - state.pendingCount).coerceIn(0, state.syncTotal)
                    val fraction by animateFloatAsState(
                        targetValue = done.toFloat() / state.syncTotal,
                        label = "syncProgress"
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxSize(),
                        color = PaperColors.INK_BORDER,
                        trackColor = PaperColors.RULE,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
                state.isSyncing -> LinearProgressIndicator(
                    modifier = Modifier.fillMaxSize(),
                    color = PaperColors.INK_BORDER,
                    trackColor = PaperColors.RULE,
                    gapSize = 0.dp
                )
                else -> HorizontalDivider(color = PaperColors.INK_BORDER, thickness = 1.dp)
            }
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        onSearch()
        keyboard?.hide()
        focusManager.clearFocus()
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("Search city or area — press Enter to pin", fontSize = 14.sp) },
        leadingIcon = { Text("⌕", fontSize = 18.sp, color = PaperColors.INK_TEXT) },
        trailingIcon = {
            when {
                isSearching -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = PaperColors.INK_BORDER
                )
                query.isNotEmpty() -> GlyphButton(
                    glyph = "✕",
                    description = "Clear search",
                    onClick = onClear,
                    size = 32.dp,
                    bordered = false
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { submit() }),
        shape = RoundedCornerShape(6.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PaperColors.INK_BORDER,
            unfocusedBorderColor = PaperColors.INK_BORDER,
            cursorColor = PaperColors.INK_BORDER,
            focusedContainerColor = PaperColors.PAPER,
            unfocusedContainerColor = PaperColors.PAPER,
            focusedTextColor = PaperColors.INK_TEXT,
            unfocusedTextColor = PaperColors.INK_TEXT,
            focusedPlaceholderColor = PaperColors.INK_MUTED,
            unfocusedPlaceholderColor = PaperColors.INK_MUTED
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { event ->
                val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                if (isEnter && event.type == KeyEventType.KeyUp) submit()
                isEnter
            }
    )
}

private fun hasLocationPermission(context: Context): Boolean =
    LOCATION_PERMISSIONS.any {
        context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun openLocationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
