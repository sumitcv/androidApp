package com.routefinderx.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val INK = Color(0xFF111111)
private val SOFT_INK = Color(0xFF555555)
private val LINE = Color(0xFFDDDDDD)
private val APP_COLORS = lightColorScheme(
    primary = INK, onPrimary = Color.White, background = Color.White, onBackground = INK,
    surface = Color.White, onSurface = INK, onSurfaceVariant = SOFT_INK, outline = Color(0xFF888888),
)

class MainActivity : ComponentActivity() {
    private val viewModel: RouteViewModel by viewModels()
    private val locationRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        val barStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        enableEdgeToEdge(barStyle, barStyle)
        super.onCreate(savedInstanceState)
        // Approximate location only, to put nearby places first. The app works without it.
        if (savedInstanceState == null) locationRequest.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        setContent { MaterialTheme(colorScheme = APP_COLORS) { routeApp(viewModel) } }
    }
}

@Composable
private fun routeApp(viewModel: RouteViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BackHandler(state.screen != AppScreen.SEARCH, viewModel::goBack)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            when (state.screen) {
                AppScreen.SEARCH -> searchScreen(state, viewModel)
                AppScreen.PATH -> pathScreen(state, viewModel::goBack)
                AppScreen.TRAFFIC -> trafficScreen(state.hasTrafficKey, viewModel)
            }
        }
    }
}

@Composable
private fun searchScreen(state: RouteUIState, viewModel: RouteViewModel) {
    val focusManager = LocalFocusManager.current
    val search = { focusManager.clearFocus(); viewModel.searchRoutes() }
    val isChoosing = state.activeField != null
    BackHandler(isChoosing) { focusManager.clearFocus(); viewModel.closeSuggestions() }
    Column(Modifier.fillMaxSize()) {
        Text("RouteFinderX", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        placeField("From", state.source.text, SearchField.SOURCE, viewModel, search)
        placeField("To", state.destination.text, SearchField.DESTINATION, viewModel, search)
        if (!isChoosing) mainButton("Search", search)
        val note = if (isChoosing) state.suggestionNote else state.message
        if (note.isNotEmpty()) {
            softText(note, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite })
        }
        LazyColumn(Modifier.weight(1f).padding(top = 4.dp)) {
            if (isChoosing) {
                items(state.suggestions) { place ->
                    listRow({ focusManager.clearFocus(); viewModel.choosePlace(place) }) {
                        Column {
                            Text(place.name, fontSize = 16.sp)
                            if (place.detail.isNotEmpty()) softText(place.detail)
                        }
                    }
                }
            } else {
                items(state.routes) { route ->
                    listRow({ viewModel.openRoute(route) }) {
                        Text(formatTime(route.seconds), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                        Column(Modifier.weight(1f).padding(start = 16.dp), horizontalAlignment = Alignment.End) {
                            softText("${formatDistance(route.meters)}, via ${route.via}", align = TextAlign.End)
                            route.trafficDelaySeconds?.let { softText(formatDelay(it), align = TextAlign.End) }
                        }
                    }
                }
            }
        }
        if (!isChoosing) {
            TextButton(viewModel::openTraffic, Modifier.heightIn(min = 48.dp)) {
                Text(if (state.hasTrafficKey) "Live traffic: on" else "Live traffic: off. Turn on")
            }
        }
        Text("Map data © OpenStreetMap contributors", fontSize = 12.sp, color = SOFT_INK)
    }
}

@Composable
private fun placeField(label: String, text: String, field: SearchField, viewModel: RouteViewModel, onSearch: () -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = { viewModel.changeText(field, it) },
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(8.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).onFocusChanged { if (it.isFocused) viewModel.focusField(field) },
    )
}

@Composable
private fun pathScreen(state: RouteUIState, onBack: () -> Unit) {
    val route = state.selectedRoute ?: return
    val source = state.source.place ?: return
    val destination = state.destination.place ?: return
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        backButton(onBack)
        Text(formatTime(route.seconds), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        softText("${source.name} to ${destination.name}, ${formatDistance(route.meters)}")
        route.trafficDelaySeconds?.let { softText(formatDelay(it)) }
        LazyColumn(Modifier.weight(1f).padding(top = 12.dp)) {
            items(route.steps) { step ->
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.SpaceBetween) {
                    Text(step.name, Modifier.weight(1f), fontSize = 16.sp)
                    softText(formatDistance(step.meters), Modifier.padding(start = 12.dp))
                }
                HorizontalDivider(color = LINE)
            }
        }
        mainButton("Open in Google Maps") { openMaps(context, getMapsURL(source.point, destination.point, route)) }
    }
}

@Composable
private fun trafficScreen(hasKey: Boolean, viewModel: RouteViewModel) {
    var key by remember { mutableStateOf("") }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        backButton(viewModel::goBack)
        Text("Live traffic", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        softText(
            "Live traffic comes from TomTom. Make a free account there (no card needed), copy your API key and paste it here. " +
                "The key stays on this phone and is sent only to TomTom.",
            Modifier.padding(top = 8.dp),
        )
        TextButton({ openLink(context, "https://developer.tomtom.com/") }, Modifier.heightIn(min = 48.dp)) { Text("Get a free key") }
        OutlinedTextField(
            value = key, onValueChange = { key = it }, label = { Text("TomTom API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(),
        )
        mainButton("Save", isEnabled = key.isNotBlank()) { viewModel.saveTrafficKey(key) }
        if (hasKey) TextButton({ viewModel.saveTrafficKey("") }, Modifier.heightIn(min = 48.dp)) { Text("Turn off and remove key") }
    }
}

@Composable
private fun softText(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) =
    Text(text, modifier, color = SOFT_INK, fontSize = 14.sp, textAlign = align)

@Composable
private fun listRow(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
    HorizontalDivider(color = LINE)
}

@Composable
private fun mainButton(label: String, onClick: () -> Unit) = mainButton(label, true, onClick)

@Composable
private fun mainButton(label: String, isEnabled: Boolean, onClick: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    Button(onClick, Modifier.fillMaxWidth().height(52.dp), enabled = isEnabled, shape = RoundedCornerShape(8.dp)) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun backButton(onBack: () -> Unit) = TextButton(onBack, Modifier.heightIn(min = 48.dp)) { Text("← Back", fontSize = 16.sp) }

private fun formatTime(seconds: Double): String {
    val minutes = max(1, (seconds / 60).roundToInt())
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}

private fun formatDistance(meters: Double): String =
    if (meters < 1000) "${meters.roundToInt()} m" else String.format(Locale.US, "%.1f km", meters / 1000)

private fun formatDelay(seconds: Double): String {
    val minutes = (seconds / 60).roundToInt()
    return if (minutes < 1) "No traffic delay" else "$minutes min of it is traffic"
}

private fun openMaps(context: Context, address: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).setPackage("com.google.android.apps.maps"))
    } catch (_: ActivityNotFoundException) {
        openLink(context, address)
    }
}

private fun openLink(context: Context, address: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this link.", Toast.LENGTH_LONG).show()
    }
}
