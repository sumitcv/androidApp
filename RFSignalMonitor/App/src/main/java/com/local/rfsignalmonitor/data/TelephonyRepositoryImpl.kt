package com.local.rfsignalmonitor.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.local.rfsignalmonitor.domain.SimSnapshot
import com.local.rfsignalmonitor.domain.TelephonyRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

/**
 * Listens to every active SIM with its own subscription-scoped TelephonyManager:
 *  - Android 12+ : TelephonyCallback (CellInfo, SignalStrengths, DisplayInfo, ServiceState listeners)
 *  - Android 11  : PhoneStateListener with the equivalent LISTEN_* flags
 * and additionally polls every [observeSims] interval (requestCellInfoUpdate + getSignalStrength),
 * because many modems only push callbacks when a value changes.
 *
 * All callbacks run on the main executor and the flow is collected on the main thread,
 * so the per-SIM state map is only ever touched from one thread.
 */
@SuppressLint("MissingPermission") // The UI only starts collecting after READ_PHONE_STATE + FINE_LOCATION are granted.
class TelephonyRepositoryImpl(private val context: Context) : TelephonyRepository {

    private val baseTelephony: TelephonyManager = context.getSystemService(TelephonyManager::class.java)
    private val subscriptionManager: SubscriptionManager = context.getSystemService(SubscriptionManager::class.java)
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    override fun observeSims(intervalMillis: Long): Flow<List<SimSnapshot>> = callbackFlow {
        val subscriptions = activeSubscriptions()
        val states = linkedMapOf<Int, RawSimState>()
        val managers = linkedMapOf<Int, TelephonyManager>()
        val unregisterActions = mutableListOf<() -> Unit>()

        fun publish() {
            val now = System.currentTimeMillis()
            trySend(states.values.map { CellInfoParser.toSnapshot(it, now) }.sortedBy { it.slotIndex })
        }

        fun update(subscriptionId: Int, change: (RawSimState) -> RawSimState) {
            val current = states[subscriptionId] ?: return
            states[subscriptionId] = change(current)
            publish()
        }

        subscriptions.forEach { info ->
            val id = info.subscriptionId
            val manager = baseTelephony.createForSubscriptionId(id)
            managers[id] = manager
            states[id] = RawSimState(
                slotIndex = info.simSlotIndex,
                subscriptionId = id,
                carrierName = info.carrierName?.toString()?.takeIf { it.isNotBlank() } ?: info.displayName?.toString() ?: "SIM ${info.simSlotIndex + 1}",
                simMcc = info.mccString,
                simMnc = info.mncString,
            )
            unregisterActions += registerListeners(manager) { change -> update(id, change) }
        }
        publish()

        // Periodic poll so values refresh even when the modem stays quiet.
        val poller = launch {
            while (isActive) {
                managers.forEach { (id, manager) -> poll(id, manager) { change -> update(id, change) } }
                delay(intervalMillis)
            }
        }

        awaitClose {
            poller.cancel()
            unregisterActions.forEach { runCatching { it() } }
        }
    }

    private fun activeSubscriptions(): List<SubscriptionInfo> =
        runCatching { subscriptionManager.activeSubscriptionInfoList }.getOrNull().orEmpty()
            .sortedBy { it.simSlotIndex }

    private fun poll(subscriptionId: Int, manager: TelephonyManager, update: ((RawSimState) -> RawSimState) -> Unit) {
        runCatching {
            val signal = manager.signalStrength
            val serviceState = manager.serviceState
            val dataType = manager.dataNetworkType
            update { it.copy(signalStrength = signal ?: it.signalStrength, serviceState = serviceState ?: it.serviceState, dataNetworkType = dataType) }
        }
        runCatching {
            manager.requestCellInfoUpdate(mainExecutor, object : TelephonyManager.CellInfoCallback() {
                override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                    update { it.copy(cellInfos = cellInfo.toList()) }
                }
            })
        }.onFailure {
            // Fall back to the cached list if a fresh scan is not allowed (e.g. throttled in background).
            runCatching { manager.allCellInfo }.getOrNull()?.let { cells -> update { it.copy(cellInfos = cells) } }
        }
    }

    /** Registers live listeners and returns an action that unregisters them. */
    private fun registerListeners(manager: TelephonyManager, update: ((RawSimState) -> RawSimState) -> Unit): () -> Unit =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            registerTelephonyCallback(manager, update)
        } else {
            registerPhoneStateListener(manager, update)
        }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerTelephonyCallback(manager: TelephonyManager, update: ((RawSimState) -> RawSimState) -> Unit): () -> Unit {
        val callback = object : TelephonyCallback(),
            TelephonyCallback.CellInfoListener,
            TelephonyCallback.SignalStrengthsListener,
            TelephonyCallback.DisplayInfoListener,
            TelephonyCallback.ServiceStateListener {

            override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
                update { it.copy(cellInfos = cellInfo.toList()) }
            }

            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                update { it.copy(signalStrength = signalStrength) }
            }

            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                update { it.copy(displayInfo = telephonyDisplayInfo) }
            }

            override fun onServiceStateChanged(serviceState: ServiceState) {
                update { it.copy(serviceState = serviceState) }
            }
        }
        return runCatching {
            manager.registerTelephonyCallback(mainExecutor, callback)
            val unregister: () -> Unit = { manager.unregisterTelephonyCallback(callback) }
            unregister
        }.getOrElse { { } }
    }

    @Suppress("DEPRECATION")
    private fun registerPhoneStateListener(manager: TelephonyManager, update: ((RawSimState) -> RawSimState) -> Unit): () -> Unit {
        val listener = object : PhoneStateListener(mainExecutor) {
            override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>?) {
                cellInfo?.let { cells -> update { it.copy(cellInfos = cells.toList()) } }
            }

            override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                signalStrength?.let { value -> update { it.copy(signalStrength = value) } }
            }

            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                update { it.copy(displayInfo = telephonyDisplayInfo) }
            }

            override fun onServiceStateChanged(serviceState: ServiceState?) {
                serviceState?.let { value -> update { it.copy(serviceState = value) } }
            }
        }
        val events = PhoneStateListener.LISTEN_CELL_INFO or
            PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or
            PhoneStateListener.LISTEN_DISPLAY_INFO_CHANGED or
            PhoneStateListener.LISTEN_SERVICE_STATE
        return runCatching {
            manager.listen(listener, events)
            val unregister: () -> Unit = { manager.listen(listener, PhoneStateListener.LISTEN_NONE) }
            unregister
        }.getOrElse { { } }
    }
}
