package com.local.nammametropulse.domain

import kotlinx.coroutines.flow.Flow

sealed interface AddCardResult {
    data class Added(val id: Long) : AddCardResult
    data object LimitReached : AddCardResult
    data class Invalid(val message: String) : AddCardResult
}

/** What a finished trip took off a card. [shortfallPaise] is how much of the fare the balance could not cover. */
data class FareDeduction(val cardNickname: String, val farePaise: Long, val balanceAfterPaise: Long, val shortfallPaise: Long)

/** The commuter's cards (at most [CardRules.MAX_CARDS]) and their balance history, kept on the device. */
interface WalletRepository {
    val cards: Flow<List<MetroCard>>

    fun transactions(cardId: Long): Flow<List<CardTransaction>>

    suspend fun addCard(nickname: String, cardNumber: String, imagePath: String?, balancePaise: Long): AddCardResult

    /** Changes nickname, number and photo. Returns a message when the new details are not acceptable, else null. */
    suspend fun updateCardDetails(cardId: Long, nickname: String, cardNumber: String, imagePath: String?): String?

    suspend fun topUp(cardId: Long, amountPaise: Long)

    /** Replaces the balance with a value the commuter read from the portal, a gate or a receipt. */
    suspend fun editBalance(cardId: Long, newBalancePaise: Long)

    /** Takes [farePaise] off the card. The balance never goes below zero. Null when the card does not exist. */
    suspend fun deductFare(cardId: Long, farePaise: Long, note: String): FareDeduction?

    suspend fun deleteCard(cardId: Long)
}

/** Commuter-reported parking crowd levels and corrected parking facts. */
interface ParkingRepository {
    /** Latest crowd level per station code, with the time it was reported. */
    val crowd: Flow<Map<String, Pair<ParkingCrowd, Long>>>

    /** Facts the commuter corrected on this phone. */
    val overrides: Flow<Map<String, ParkingInfo>>

    suspend fun setCrowd(stationCode: String, crowd: ParkingCrowd)
    suspend fun clearCrowd(stationCode: String)
    suspend fun saveOverride(info: ParkingInfo)
    suspend fun clearOverride(stationCode: String)
}
