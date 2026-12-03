package com.local.nammametropulse.data

import android.content.Context
import androidx.room.withTransaction
import com.local.nammametropulse.data.db.AppDatabase
import com.local.nammametropulse.data.db.CardTransactionEntity
import com.local.nammametropulse.data.db.MetroCardEntity
import com.local.nammametropulse.data.db.ParkingOverrideEntity
import com.local.nammametropulse.data.db.ParkingStatusEntity
import com.local.nammametropulse.domain.AddCardResult
import com.local.nammametropulse.domain.CardRules
import com.local.nammametropulse.domain.CardTransaction
import com.local.nammametropulse.domain.FareDeduction
import com.local.nammametropulse.domain.MetroCard
import com.local.nammametropulse.domain.ParkingCrowd
import com.local.nammametropulse.domain.ParkingInfo
import com.local.nammametropulse.domain.ParkingRepository
import com.local.nammametropulse.domain.TransactionKind
import com.local.nammametropulse.domain.WalletRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** [WalletRepository] backed by Room. */
class RoomWalletRepository(context: Context) : WalletRepository {

    private val database = AppDatabase.get(context)
    private val cardDao = database.metroCardDao()
    private val transactionDao = database.cardTransactionDao()

    override val cards: Flow<List<MetroCard>> = cardDao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun transactions(cardId: Long): Flow<List<CardTransaction>> =
        transactionDao.observeFor(cardId).map { list -> list.map { it.toDomain() } }

    override suspend fun addCard(nickname: String, cardNumber: String, imagePath: String?, balancePaise: Long): AddCardResult {
        CardRules.validateNickname(nickname)?.let { return AddCardResult.Invalid(it) }
        CardRules.validateNumber(cardNumber)?.let { return AddCardResult.Invalid(it) }
        return database.withTransaction {
            if (cardDao.count() >= CardRules.MAX_CARDS) {
                AddCardResult.LimitReached
            } else {
                val id = cardDao.insert(
                    MetroCardEntity(
                        nickname = nickname.trim(),
                        cardNumber = CardRules.digitsOnly(cardNumber),
                        imagePath = imagePath,
                        balancePaise = balancePaise.coerceIn(0, CardRules.MAX_BALANCE_PAISE),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                AddCardResult.Added(id)
            }
        }
    }

    override suspend fun updateCardDetails(cardId: Long, nickname: String, cardNumber: String, imagePath: String?): String? {
        CardRules.validateNickname(nickname)?.let { return it }
        CardRules.validateNumber(cardNumber)?.let { return it }
        val existing = cardDao.get(cardId) ?: return "That card no longer exists."
        cardDao.update(
            existing.copy(
                nickname = nickname.trim(),
                cardNumber = CardRules.digitsOnly(cardNumber),
                imagePath = imagePath,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        return null
    }

    override suspend fun topUp(cardId: Long, amountPaise: Long) {
        if (amountPaise <= 0) return
        change(cardId, amountPaise, TransactionKind.TOP_UP, "Top-up added by hand")
    }

    override suspend fun editBalance(cardId: Long, newBalancePaise: Long) {
        database.withTransaction {
            val card = cardDao.get(cardId) ?: return@withTransaction
            val target = newBalancePaise.coerceIn(0, CardRules.MAX_BALANCE_PAISE)
            applyChange(card, target - card.balancePaise, target, TransactionKind.MANUAL_EDIT, "Balance set by hand")
        }
    }

    override suspend fun deductFare(cardId: Long, farePaise: Long, note: String): FareDeduction? =
        database.withTransaction {
            val card = cardDao.get(cardId) ?: return@withTransaction null
            val taken = minOf(farePaise, card.balancePaise)
            val after = card.balancePaise - taken
            applyChange(card, -taken, after, TransactionKind.TRIP_FARE, note)
            FareDeduction(card.nickname, farePaise, after, shortfallPaise = farePaise - taken)
        }

    override suspend fun deleteCard(cardId: Long) {
        database.withTransaction {
            transactionDao.deleteForCard(cardId)
            cardDao.delete(cardId)
        }
    }

    private suspend fun change(cardId: Long, delta: Long, kind: TransactionKind, note: String) {
        database.withTransaction {
            val card = cardDao.get(cardId) ?: return@withTransaction
            val after = (card.balancePaise + delta).coerceIn(0, CardRules.MAX_BALANCE_PAISE)
            applyChange(card, after - card.balancePaise, after, kind, note)
        }
    }

    private suspend fun applyChange(card: MetroCardEntity, delta: Long, balanceAfter: Long, kind: TransactionKind, note: String) {
        val now = System.currentTimeMillis()
        cardDao.update(card.copy(balancePaise = balanceAfter, updatedAt = now))
        transactionDao.insert(
            CardTransactionEntity(
                cardId = card.id, amountPaise = delta, kind = kind.name, note = note, timestamp = now, balanceAfterPaise = balanceAfter,
            ),
        )
    }

    private fun MetroCardEntity.toDomain() = MetroCard(id, nickname, cardNumber, imagePath, balancePaise, updatedAt)

    private fun CardTransactionEntity.toDomain() = CardTransaction(
        id = id,
        cardId = cardId,
        amountPaise = amountPaise,
        kind = TransactionKind.entries.firstOrNull { it.name == kind } ?: TransactionKind.MANUAL_EDIT,
        note = note,
        timestampMillis = timestamp,
        balanceAfterPaise = balanceAfterPaise,
    )
}

/** [ParkingRepository] backed by Room. */
class RoomParkingRepository(context: Context) : ParkingRepository {

    private val dao = AppDatabase.get(context).parkingDao()

    override val crowd: Flow<Map<String, Pair<ParkingCrowd, Long>>> = dao.observeStatus().map { list ->
        list.mapNotNull { row ->
            ParkingCrowd.entries.firstOrNull { it.name == row.crowd }?.let { row.stationCode to (it to row.updatedAt) }
        }.toMap()
    }

    override val overrides: Flow<Map<String, ParkingInfo>> = dao.observeOverrides().map { list ->
        list.associate { it.stationCode to ParkingInfo(it.stationCode, it.twoWheeler, it.fourWheeler, it.note) }
    }

    override suspend fun setCrowd(stationCode: String, crowd: ParkingCrowd) {
        dao.putStatus(ParkingStatusEntity(stationCode, crowd.name, System.currentTimeMillis()))
    }

    override suspend fun clearCrowd(stationCode: String) = dao.clearStatus(stationCode)

    override suspend fun saveOverride(info: ParkingInfo) {
        dao.putOverride(ParkingOverrideEntity(info.stationCode, info.twoWheeler, info.fourWheeler, info.note.take(240), System.currentTimeMillis()))
    }

    override suspend fun clearOverride(stationCode: String) = dao.clearOverride(stationCode)
}
