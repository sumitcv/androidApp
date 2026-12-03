package com.local.nammametropulse.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.Update
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** One pre-boarding attempt. [verification] holds `GPS_VERIFIED` or `MANUAL_UNVERIFIED`. */
@Entity(tableName = "commute_log", indices = [Index("stationCode"), Index("timestamp")])
data class CommuteLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stationCode: String,
    val stationName: String,
    val timestamp: Long,
    val configuredThresholdSec: Int,
    val scheduledArrival: Long,
    val reachedBeforeTimer: Boolean,
    val caughtTrain: Boolean,
    val gpsVerified: Boolean,
    val verification: String,
    val actualDeltaSec: Int,
    val destinationCode: String? = null,
)

@Entity(tableName = "saved_routes", indices = [Index(value = ["originCode", "destinationCode"], unique = true)])
data class SavedRouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originCode: String,
    val destinationCode: String,
    val createdAt: Long,
)

/** A smart card or NCMC the commuter tracks. At most four rows (enforced by the repository). */
@Entity(tableName = "metro_cards")
data class MetroCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nickname: String,
    val cardNumber: String,
    val imagePath: String?,
    val balancePaise: Long,
    val updatedAt: Long,
)

@Entity(tableName = "card_transactions", indices = [Index("cardId")])
data class CardTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val amountPaise: Long,
    val kind: String,
    val note: String,
    val timestamp: Long,
    val balanceAfterPaise: Long,
)

/** Latest commuter-reported crowd level of a station's parking. */
@Entity(tableName = "parking_status")
data class ParkingStatusEntity(
    @PrimaryKey val stationCode: String,
    val crowd: String,
    val updatedAt: Long,
)

/** Parking facts the commuter corrected on this phone; they win over the bundled and synced facts. */
@Entity(tableName = "parking_overrides")
data class ParkingOverrideEntity(
    @PrimaryKey val stationCode: String,
    val twoWheeler: Boolean?,
    val fourWheeler: Boolean?,
    val note: String,
    val updatedAt: Long,
)

@Dao
interface MetroCardDao {
    @Query("SELECT * FROM metro_cards ORDER BY id ASC")
    fun observeAll(): Flow<List<MetroCardEntity>>

    @Query("SELECT COUNT(*) FROM metro_cards")
    suspend fun count(): Int

    @Query("SELECT * FROM metro_cards WHERE id = :id")
    suspend fun get(id: Long): MetroCardEntity?

    @Insert
    suspend fun insert(entity: MetroCardEntity): Long

    @Update
    suspend fun update(entity: MetroCardEntity)

    @Query("DELETE FROM metro_cards WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CardTransactionDao {
    @Query("SELECT * FROM card_transactions WHERE cardId = :cardId ORDER BY timestamp DESC LIMIT 30")
    fun observeFor(cardId: Long): Flow<List<CardTransactionEntity>>

    @Insert
    suspend fun insert(entity: CardTransactionEntity): Long

    @Query("DELETE FROM card_transactions WHERE cardId = :cardId")
    suspend fun deleteForCard(cardId: Long)
}

@Dao
interface ParkingDao {
    @Query("SELECT * FROM parking_status")
    fun observeStatus(): Flow<List<ParkingStatusEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStatus(entity: ParkingStatusEntity)

    @Query("DELETE FROM parking_status WHERE stationCode = :code")
    suspend fun clearStatus(code: String)

    @Query("SELECT * FROM parking_overrides")
    fun observeOverrides(): Flow<List<ParkingOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putOverride(entity: ParkingOverrideEntity)

    @Query("DELETE FROM parking_overrides WHERE stationCode = :code")
    suspend fun clearOverride(code: String)
}

@Dao
interface CommuteLogDao {
    @Query("SELECT * FROM commute_log ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<CommuteLogEntity>>

    @Insert
    suspend fun insert(entity: CommuteLogEntity): Long

    @Query("UPDATE commute_log SET destinationCode = :destinationCode WHERE id = :id")
    suspend fun setDestination(id: Long, destinationCode: String)

    @Query("DELETE FROM commute_log")
    suspend fun clear()
}

@Dao
interface SavedRouteDao {
    @Query("SELECT * FROM saved_routes ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<SavedRouteEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: SavedRouteEntity): Long

    @Query("DELETE FROM saved_routes WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [
        CommuteLogEntity::class, SavedRouteEntity::class, MetroCardEntity::class,
        CardTransactionEntity::class, ParkingStatusEntity::class, ParkingOverrideEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun commuteLogDao(): CommuteLogDao
    abstract fun savedRouteDao(): SavedRouteDao
    abstract fun metroCardDao(): MetroCardDao
    abstract fun cardTransactionDao(): CardTransactionDao
    abstract fun parkingDao(): ParkingDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        /** One database for the whole process, shared by the app screens and the tracking service. */
        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "namma_metro_pulse.db")
                    .build()
                    .also { instance = it }
            }
    }
}
