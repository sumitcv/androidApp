package com.local.nammametropulse.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.local.nammametropulse.data.CardImageStore
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.MetroCard
import com.local.nammametropulse.util.formatAgo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Everything the wallet screen can ask for. */
class WalletActions(
    val onSelectCard: (Long) -> Unit,
    val onAddCard: (nickname: String, number: String, imagePath: String?, balance: String, onDone: (String?) -> Unit) -> Unit,
    val onUpdateCard: (card: MetroCard, nickname: String, number: String, imagePath: String?, onDone: (String?) -> Unit) -> Unit,
    val onDeleteCard: (MetroCard) -> Unit,
    val onTopUp: (cardId: Long, amount: String, onDone: (String?) -> Unit) -> Unit,
    val onEditBalance: (cardId: Long, balance: String, onDone: (String?) -> Unit) -> Unit,
    val onSetActive: (Long) -> Unit,
    val onSetAutoDeduct: (Boolean) -> Unit,
    val onSetPortalUrl: (String) -> Unit,
    val newCameraFile: () -> File,
    val cameraUri: (File) -> android.net.Uri,
    val finishCamera: (File, (String?) -> Unit) -> Unit,
    val importPhoto: (android.net.Uri, (String?) -> Unit) -> Unit,
    val discardPhoto: (String?) -> Unit,
)

/** What the commuter is doing with a card right now. */
private sealed interface WalletDialog {
    data object AddCard : WalletDialog
    data class EditCard(val card: MetroCard) : WalletDialog
    data class Balance(val card: MetroCard) : WalletDialog
    data class Delete(val card: MetroCard) : WalletDialog
    data class Portal(val card: MetroCard) : WalletDialog
    data object Nfc : WalletDialog
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalletScreen(pro: ProUiState, actions: WalletActions) {
    var dialog by remember { mutableStateOf<WalletDialog?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    val open = dialog
    if (open is WalletDialog.Portal) {
        // The portal fills the screen; closing it returns to the wallet.
        BalancePortalScreen(
            card = open.card,
            portalUrl = pro.settings.balancePortalUrl,
            onClose = { dialog = null },
            onUpdateBalance = { dialog = WalletDialog.Balance(open.card) },
        )
        return
    }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            AppCard {
                Text("${pro.cards.size} of ${CardRules.MAX_CARDS} cards", fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text(
                    "Card numbers and photos stay on this phone. Balances here are your own record: the real balance lives on " +
                        "the card and the BMRCL system.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { dialog = WalletDialog.AddCard },
                        enabled = pro.cards.size < CardRules.MAX_CARDS,
                        shape = RoundedCornerShape(14.dp),
                    ) { Text("＋ Add card", fontWeight = FontWeight.Bold) }
                    OutlinedButton(onClick = { dialog = WalletDialog.Nfc }, shape = RoundedCornerShape(14.dp)) {
                        Text("NFC tap to read", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (pro.cards.isEmpty()) {
            item { Text("No cards yet. Add up to four Namma Metro smart cards or NCMC cards.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        items(pro.cards, key = { it.id }) { card ->
            CardItem(
                card = card,
                isActive = pro.settings.activeCardId == card.id,
                isSelected = pro.selectedCardId == card.id,
                pro = pro,
                now = now,
                actions = actions,
                onCheckBalance = { number ->
                    context.clipboard().setPrimaryClip(ClipData.newPlainText("Card number", number))
                    dialog = WalletDialog.Portal(card)
                },
                onDialog = { dialog = it },
            )
        }

        item { FareSettingsCard(pro.settings, pro.data.fares.label, actions) }
    }

    when (open) {
        WalletDialog.AddCard -> CardEditorDialog(card = null, actions = actions, onDismiss = { dialog = null })
        is WalletDialog.EditCard -> CardEditorDialog(card = open.card, actions = actions, onDismiss = { dialog = null })
        is WalletDialog.Balance -> BalanceDialog(open.card, actions) { dialog = null }
        is WalletDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Delete ${open.card.nickname}?") },
            text = { Text("The card, its photo and its balance history are removed from this phone. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { actions.onDeleteCard(open.card); dialog = null }) { Text("DELETE", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("KEEP") } },
        )
        WalletDialog.Nfc -> NfcReadDialog(onDismiss = { dialog = null })
        else -> Unit
    }
}

private fun Context.clipboard(): ClipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardItem(
    card: MetroCard,
    isActive: Boolean,
    isSelected: Boolean,
    pro: ProUiState,
    now: Long,
    actions: WalletActions,
    onCheckBalance: (String) -> Unit,
    onDialog: (WalletDialog) -> Unit,
) {
    var isNumberShown by remember(card.id) { mutableStateOf(false) }
    AppCard {
        CardFace(card)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(card.nickname, fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text(
                    if (isNumberShown) CardRules.grouped(card.cardNumber) else CardRules.masked(card.cardNumber),
                    fontSize = 15.sp,
                    style = TabularFigures,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { isNumberShown = !isNumberShown }) { Text(if (isNumberShown) "Hide" else "Show") }
        }
        Text(CardRules.formatRupees(card.balancePaise), fontSize = 34.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text(
            formatAgo(card.updatedAtMillis, now).replace("Updated", "Balance updated"),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            RadioButton(selected = isActive, onClick = { actions.onSetActive(card.id) })
            Text("Charge finished trips to this card", fontSize = 14.sp)
        }

        Spacer(Modifier.height(6.dp))
        Button(onClick = { onCheckBalance(card.cardNumber) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text("Check Official Balance", fontWeight = FontWeight.Bold)
        }
        Text(
            "Copies the card number, then opens the portal inside the app.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onDialog(WalletDialog.Balance(card)) }, shape = RoundedCornerShape(14.dp)) { Text("+ Top-up / Edit balance") }
            OutlinedButton(onClick = { onDialog(WalletDialog.EditCard(card)) }, shape = RoundedCornerShape(14.dp)) { Text("Edit card") }
            OutlinedButton(onClick = { actions.onSelectCard(card.id) }, shape = RoundedCornerShape(14.dp)) {
                Text(if (isSelected) "Hide history" else "History")
            }
            TextButton(onClick = { onDialog(WalletDialog.Delete(card)) }) { Text("Delete") }
        }

        if (isSelected) {
            Spacer(Modifier.height(8.dp))
            if (pro.transactions.isEmpty()) {
                Text("No balance changes yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            pro.transactions.forEach { tx ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tx.kind.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            tx.note + " · " + formatAgo(tx.timestampMillis, now).replace("Updated ", ""),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            (if (tx.amountPaise > 0) "+" else "") + CardRules.formatRupees(tx.amountPaise),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (tx.amountPaise < 0) Color(0xFFC62828) else Color(0xFF2E7D32),
                        )
                        Text("→ ${CardRules.formatRupees(tx.balanceAfterPaise)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** The card photo, or a plain purple card when there is none. */
@Composable
private fun CardFace(card: MetroCard) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF6A1B9A), Color(0xFF2E7D32)))),
        contentAlignment = Alignment.BottomStart,
    ) {
        card.imagePath?.let { path -> CardPhoto(path, Modifier.fillMaxSize()) }
        if (card.imagePath == null) {
            Text("NAMMA METRO", color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp, modifier = Modifier.padding(14.dp))
        }
    }
}

@Composable
internal fun CardPhoto(path: String, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { CardImageStore.loadForDisplay(path)?.asImageBitmap() }
    }
    bitmap?.let { Image(it, contentDescription = "Card photo", modifier = modifier, contentScale = ContentScale.Crop) }
}

// ---- add / edit ---------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditorDialog(card: MetroCard?, actions: WalletActions, onDismiss: () -> Unit) {
    var nickname by remember { mutableStateOf(card?.nickname.orEmpty()) }
    var number by remember { mutableStateOf(card?.cardNumber.orEmpty()) }
    var balance by remember { mutableStateOf("") }
    var photoPath by remember { mutableStateOf(card?.imagePath) }
    var addedPhoto by remember { mutableStateOf<String?>(null) } // photos taken or picked in this dialog
    var problem by remember { mutableStateOf<String?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    fun replacePhoto(newPath: String?) {
        // A photo added earlier in this same dialog and now replaced is not kept.
        if (addedPhoto != null && addedPhoto != newPath) actions.discardPhoto(addedPhoto)
        addedPhoto = newPath
        photoPath = newPath
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = cameraFile
        if (file != null) {
            if (taken) actions.finishCamera(file) { path -> if (path != null) replacePhoto(path) } else file.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) actions.importPhoto(uri) { path -> if (path != null) replacePhoto(path) }
    }

    fun close() {
        // Cancelled: drop any photo that was added here and never saved.
        if (addedPhoto != null && addedPhoto != card?.imagePath) actions.discardPhoto(addedPhoto)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(if (card == null) "Add card" else "Edit card", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it.take(CardRules.MAX_NICKNAME) },
                    label = { Text("Nickname") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = CardRules.digitsOnly(it).take(CardRules.MAX_DIGITS) },
                    label = { Text("Card number (${CardRules.MIN_DIGITS} to ${CardRules.MAX_DIGITS} digits)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (card == null) {
                    OutlinedTextField(
                        value = balance,
                        onValueChange = { balance = it.take(9) },
                        label = { Text("Current balance in ₹ (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                photoPath?.let { CardPhoto(it, Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp))) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val file = actions.newCameraFile()
                            cameraFile = file
                            camera.launch(actions.cameraUri(file))
                        },
                    ) { Text("Camera") }
                    OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Gallery") }
                    if (photoPath != null) OutlinedButton(onClick = { replacePhoto(null) }) { Text("Remove photo") }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val done: (String?) -> Unit = { message ->
                        if (message == null) onDismiss() else problem = message
                    }
                    if (card == null) actions.onAddCard(nickname, number, photoPath, balance, done)
                    else actions.onUpdateCard(card, nickname, number, photoPath, done)
                },
            ) { Text("SAVE", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("CANCEL") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BalanceDialog(card: MetroCard, actions: WalletActions, onDismiss: () -> Unit) {
    var isTopUp by remember { mutableStateOf(true) }
    var amount by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${card.nickname}: balance", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Now ${CardRules.formatRupees(card.balancePaise)}", fontSize = 15.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = isTopUp, onClick = { isTopUp = true }, label = { Text("+ Top-up") })
                    FilterChip(selected = !isTopUp, onClick = { isTopUp = false }, label = { Text("Set balance") })
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.take(9) },
                    label = { Text(if (isTopUp) "Amount added in ₹" else "Balance on the card in ₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val done: (String?) -> Unit = { message -> if (message == null) onDismiss() else problem = message }
                    if (isTopUp) actions.onTopUp(card.id, amount, done) else actions.onEditBalance(card.id, amount, done)
                },
            ) { Text("SAVE", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL") } },
    )
}

// ---- fare settings ------------------------------------------------------------------------------

@Composable
private fun FareSettingsCard(settings: AppSettings, fareLabel: String, actions: WalletActions) {
    var portal by remember(settings.balancePortalUrl) { mutableStateOf(settings.balancePortalUrl) }
    AppCard {
        SectionLabel("TRIP FARE AND PORTAL")
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Take the estimated fare off the active card when a trip ends", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(fareLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = settings.autoDeductFare, onCheckedChange = actions.onSetAutoDeduct)
        }
        Text(
            "The fare is worked out from the route length and the smart-card discount, so it can differ from what the gate charges. Correct the balance whenever you know the real one.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = portal,
            onValueChange = { portal = it },
            label = { Text("Balance portal address (https)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { actions.onSetPortalUrl(portal) }, enabled = portal.trim() != settings.balancePortalUrl) { Text("Save address") }
            TextButton(onClick = { portal = AppSettings.DEFAULT_BALANCE_PORTAL_URL; actions.onSetPortalUrl(AppSettings.DEFAULT_BALANCE_PORTAL_URL) }) {
                Text("Use default")
            }
        }
        Text(
            "The default address was named in reports about the Namma Metro NCMC card. Check it against BMRCL or your card issuer before entering anything on it.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
