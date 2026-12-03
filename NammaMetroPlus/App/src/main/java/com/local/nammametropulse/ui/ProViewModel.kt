package com.local.nammametropulse.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.local.nammametropulse.data.CardImageStore
import com.local.nammametropulse.data.DataStoreSettingsRepository
import com.local.nammametropulse.data.MetroDataSnapshot
import com.local.nammametropulse.data.MetroGraphRepository
import com.local.nammametropulse.data.RoomParkingRepository
import com.local.nammametropulse.data.RoomWalletRepository
import com.local.nammametropulse.data.TimetableSyncService
import com.local.nammametropulse.data.YellowLineData
import com.local.nammametropulse.domain.AddCardResult
import com.local.nammametropulse.domain.AppSettings
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.CardTransaction
import com.local.nammametropulse.domain.MetroCard
import com.local.nammametropulse.domain.MetroMapModel
import com.local.nammametropulse.domain.MetroNetwork
import com.local.nammametropulse.domain.ParkingCrowd
import com.local.nammametropulse.domain.ParkingDefaults
import com.local.nammametropulse.domain.ParkingEntry
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.domain.ParkingRepository
import com.local.nammametropulse.domain.SettingsRepository
import com.local.nammametropulse.domain.WalletRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/** State for the drawer modules: timetable sync, parking guide and the card wallet. */
data class ProUiState(
    val network: MetroNetwork,
    val mapModel: MetroMapModel,
    val data: MetroDataSnapshot,
    val settings: AppSettings,
    val isSyncing: Boolean,
    /** Parking facts and crowd level for every Purple and Green station, by station code. */
    val parking: Map<String, ParkingEntry>,
    val cards: List<MetroCard>,
    val selectedCardId: Long,
    val transactions: List<CardTransaction>,
    val notice: String?,
)

class ProViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application
    private val network: MetroNetwork = MetroGraphRepository().network
    private val mapModel: MetroMapModel = MetroMapModel.build(network, YellowLineData.stops)
    private val settingsRepository: SettingsRepository = DataStoreSettingsRepository(application)
    private val dataService = TimetableSyncService.get(application)
    private val walletRepository: WalletRepository = RoomWalletRepository(application)
    private val parkingRepository: ParkingRepository = RoomParkingRepository(application)
    val imageStore = CardImageStore(application)

    private val isSyncing = MutableStateFlow(false)
    private val notice = MutableStateFlow<String?>(null)
    private val selectedCardId = MutableStateFlow(0L)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val transactions = selectedCardId.flatMapLatest { id ->
        if (id == 0L) kotlinx.coroutines.flow.flowOf(emptyList()) else walletRepository.transactions(id)
    }

    private val dataGroup = combine(dataService.current, settingsRepository.settings, isSyncing, notice) { data, settings, syncing, note ->
        DataGroup(data, settings, syncing, note)
    }

    private val parkingGroup = combine(parkingRepository.crowd, parkingRepository.overrides, dataService.current) { crowd, overrides, data ->
        network.stations.associate { station ->
            val (info, edited) = ParkingDefaults.forStation(station.code, overrides, data.remoteParking)
            val level = crowd[station.code]
            station.code to ParkingEntry(info, level?.first, level?.second, edited)
        }
    }

    private val walletGroup = combine(walletRepository.cards, selectedCardId, transactions) { cards, selected, history ->
        WalletGroup(cards, selected, history)
    }

    val uiState: StateFlow<ProUiState> = combine(dataGroup, parkingGroup, walletGroup) { d, parking, wallet ->
        ProUiState(
            network = network,
            mapModel = mapModel,
            data = d.data,
            settings = d.settings,
            isSyncing = d.syncing,
            parking = parking,
            cards = wallet.cards,
            selectedCardId = wallet.selectedId.takeIf { id -> wallet.cards.any { it.id == id } } ?: 0L,
            transactions = wallet.transactions,
            notice = d.notice,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ProUiState(
            network, mapModel, dataService.current.value, AppSettings(), false, emptyMap(), emptyList(), 0L, emptyList(), null,
        ),
    )

    private class DataGroup(val data: MetroDataSnapshot, val settings: AppSettings, val syncing: Boolean, val notice: String?)
    private class WalletGroup(val cards: List<MetroCard>, val selectedId: Long, val transactions: List<CardTransaction>)

    fun dismissNotice() {
        notice.value = null
    }

    // ---- timetable sync ----------------------------------------------------------------------

    fun setDataEndpoint(url: String) {
        viewModelScope.launch { settingsRepository.setDataEndpoint(url) }
    }

    fun syncNow() {
        if (isSyncing.value) return
        viewModelScope.launch {
            isSyncing.value = true
            try {
                dataService.syncNow()
            } finally {
                isSyncing.value = false
            }
        }
    }

    // ---- parking ------------------------------------------------------------------------------

    fun setCrowd(stationCode: String, crowd: ParkingCrowd) {
        viewModelScope.launch { parkingRepository.setCrowd(stationCode, crowd) }
    }

    fun clearCrowd(stationCode: String) {
        viewModelScope.launch { parkingRepository.clearCrowd(stationCode) }
    }

    fun saveParking(info: ParkingInfo) {
        viewModelScope.launch { parkingRepository.saveOverride(info) }
    }

    fun resetParking(stationCode: String) {
        viewModelScope.launch { parkingRepository.clearOverride(stationCode) }
    }

    // ---- wallet -------------------------------------------------------------------------------

    fun selectCard(cardId: Long) {
        selectedCardId.value = if (selectedCardId.value == cardId) 0L else cardId
    }

    /** [onDone] gets null on success, or the message to show. */
    fun addCard(nickname: String, number: String, imagePath: String?, balanceText: String, onDone: (String?) -> Unit) {
        val balance = if (balanceText.isBlank()) 0L else CardRules.parseRupees(balanceText)
        if (balance == null) {
            onDone("Enter the balance in rupees, like 120 or 120.50.")
            return
        }
        viewModelScope.launch {
            when (val result = walletRepository.addCard(nickname, number, imagePath, balance)) {
                is AddCardResult.Added -> {
                    if (settingsRepository.settings.first().activeCardId == 0L) settingsRepository.setActiveCard(result.id)
                    onDone(null)
                }
                AddCardResult.LimitReached -> onDone("You can keep up to ${CardRules.MAX_CARDS} cards. Delete one first.")
                is AddCardResult.Invalid -> onDone(result.message)
            }
        }
    }

    fun updateCard(card: MetroCard, nickname: String, number: String, imagePath: String?, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val problem = walletRepository.updateCardDetails(card.id, nickname, number, imagePath)
            if (problem == null && card.imagePath != null && card.imagePath != imagePath) imageStore.delete(card.imagePath)
            onDone(problem)
        }
    }

    fun deleteCard(card: MetroCard) {
        viewModelScope.launch {
            walletRepository.deleteCard(card.id)
            imageStore.delete(card.imagePath)
            if (uiState.value.settings.activeCardId == card.id) settingsRepository.setActiveCard(0L)
        }
    }

    fun topUp(cardId: Long, amountText: String, onDone: (String?) -> Unit) {
        val paise = CardRules.parseRupees(amountText)
        if (paise == null || paise <= 0) {
            onDone("Enter the amount in rupees, like 100 or 100.50.")
            return
        }
        viewModelScope.launch {
            walletRepository.topUp(cardId, paise)
            onDone(null)
        }
    }

    fun editBalance(cardId: Long, balanceText: String, onDone: (String?) -> Unit) {
        val paise = CardRules.parseRupees(balanceText)
        if (paise == null) {
            onDone("Enter the balance in rupees, like 120 or 120.50.")
            return
        }
        viewModelScope.launch {
            walletRepository.editBalance(cardId, paise)
            onDone(null)
        }
    }

    fun setActiveCard(cardId: Long) {
        viewModelScope.launch { settingsRepository.setActiveCard(cardId) }
    }

    fun setAutoDeduct(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoDeductFare(enabled) }
    }

    fun setBalancePortalUrl(url: String) {
        viewModelScope.launch { settingsRepository.setBalancePortalUrl(url) }
    }

    // ---- card photos --------------------------------------------------------------------------

    fun newCameraFile(): File = imageStore.newCameraFile()

    fun cameraUri(file: File): Uri = imageStore.uriFor(file)

    fun finishCameraPhoto(file: File, onPath: (String?) -> Unit) {
        viewModelScope.launch { onPath(imageStore.finishCameraFile(file)) }
    }

    fun importPhoto(uri: Uri, onPath: (String?) -> Unit) {
        viewModelScope.launch { onPath(imageStore.importFromUri(uri)) }
    }

    /** A photo chosen in the editor that was never saved to a card is removed again. */
    fun discardPhoto(path: String?) = imageStore.delete(path)
}
