package com.hydropulse.Data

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
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

// Dates are stored as ISO "yyyy-MM-dd" strings so they sort and group correctly in SQL.

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 1,
    val age: Int = 30,
    val weightKg: Double = 70.0,
    val heightCm: Double = 170.0,
    val reminderOn: Boolean = true
)

@Entity(tableName = "water_log", indices = [Index("date")])
data class WaterLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val ts: Long,
    val ml: Int,
    val source: String = "app"
)

@Entity(tableName = "bp_log", indices = [Index("date")])
data class BpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val ts: Long,
    val systolic: Int,
    val diastolic: Int,
    val pulse: Int,
    val context: String
)

@Entity(tableName = "sugar_log", indices = [Index("date")])
data class SugarEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val ts: Long,
    val kind: String,
    val mgdl: Int
)

@Entity(tableName = "vitals_log", indices = [Index("date")])
data class VitalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val ts: Long,
    val weightKg: Double?,
    val spo2: Int?,
    val sleepHours: Double?,
    val energy: Int?
)

@Entity(tableName = "medicine")
data class MedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val system: String,
    val startDate: String,
    val durationDays: Int,
    val frequency: Int,
    /** Comma-separated HH:mm slot times, one per daily dose. */
    val slotTimes: String,
    val dose: String,
    val timingRule: String
) {
    val slots: List<String> get() = slotTimes.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

@Entity(
    tableName = "dose_log",
    indices = [Index(value = ["medId", "date", "slot"], unique = true), Index("date")]
)
data class DoseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val medId: Long,
    val date: String,
    val slot: String,
    val takenAt: Long
)

@Entity(tableName = "audit_log")
data class AuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val message: String
)

data class DayTotal(val date: String, val totalMl: Int)

@Dao
interface HydroDao {
    @Query("SELECT * FROM profile WHERE id = 1")
    fun profile(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun profileNow(): ProfileEntity?

    @Upsert
    suspend fun saveProfile(profile: ProfileEntity)

    @Insert
    suspend fun addWater(log: WaterLogEntity)

    @Query("DELETE FROM water_log WHERE id = :id")
    suspend fun deleteWater(id: Long)

    @Query("SELECT * FROM water_log WHERE date = :date ORDER BY ts DESC")
    fun waterOn(date: String): Flow<List<WaterLogEntity>>

    @Query("SELECT COALESCE(SUM(ml), 0) FROM water_log WHERE date = :date")
    suspend fun waterTotalNow(date: String): Int

    @Query("SELECT date, SUM(ml) AS totalMl FROM water_log WHERE date >= :fromDate GROUP BY date ORDER BY date")
    fun waterTotalsSince(fromDate: String): Flow<List<DayTotal>>

    @Query("SELECT * FROM water_log ORDER BY ts")
    suspend fun allWater(): List<WaterLogEntity>

    @Insert
    suspend fun addBp(entry: BpEntity)

    @Query("DELETE FROM bp_log WHERE id = :id")
    suspend fun deleteBp(id: Long)

    @Query("SELECT * FROM bp_log ORDER BY ts DESC LIMIT 60")
    fun recentBp(): Flow<List<BpEntity>>

    @Query("SELECT * FROM bp_log ORDER BY ts")
    suspend fun allBp(): List<BpEntity>

    @Insert
    suspend fun addSugar(entry: SugarEntity)

    @Query("DELETE FROM sugar_log WHERE id = :id")
    suspend fun deleteSugar(id: Long)

    @Query("SELECT * FROM sugar_log ORDER BY ts DESC LIMIT 60")
    fun recentSugar(): Flow<List<SugarEntity>>

    @Query("SELECT * FROM sugar_log ORDER BY ts")
    suspend fun allSugar(): List<SugarEntity>

    @Insert
    suspend fun addVital(entry: VitalEntity)

    @Query("DELETE FROM vitals_log WHERE id = :id")
    suspend fun deleteVital(id: Long)

    @Query("SELECT * FROM vitals_log ORDER BY ts DESC LIMIT 60")
    fun recentVitals(): Flow<List<VitalEntity>>

    @Query("SELECT * FROM vitals_log ORDER BY ts")
    suspend fun allVitals(): List<VitalEntity>

    @Insert
    suspend fun addMed(med: MedEntity): Long

    @Query("DELETE FROM medicine WHERE id = :id")
    suspend fun deleteMed(id: Long)

    @Query("DELETE FROM dose_log WHERE medId = :medId")
    suspend fun deleteDosesFor(medId: Long)

    @Query("SELECT * FROM medicine ORDER BY startDate DESC, name")
    fun meds(): Flow<List<MedEntity>>

    @Query("SELECT * FROM medicine ORDER BY startDate, name")
    suspend fun allMeds(): List<MedEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addDose(dose: DoseEntity)

    @Query("DELETE FROM dose_log WHERE medId = :medId AND date = :date AND slot = :slot")
    suspend fun deleteDose(medId: Long, date: String, slot: String)

    @Query("SELECT * FROM dose_log")
    fun doses(): Flow<List<DoseEntity>>

    @Query("SELECT * FROM dose_log ORDER BY date, slot")
    suspend fun allDoses(): List<DoseEntity>

    @Insert
    suspend fun addAudit(entry: AuditEntity)

    @Query("SELECT * FROM audit_log ORDER BY ts DESC LIMIT 100")
    fun recentAudit(): Flow<List<AuditEntity>>
}

@Database(
    entities = [
        ProfileEntity::class, WaterLogEntity::class, BpEntity::class, SugarEntity::class,
        VitalEntity::class, MedEntity::class, DoseEntity::class, AuditEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class HydroDatabase : RoomDatabase() {
    abstract fun dao(): HydroDao

    companion object {
        @Volatile private var instance: HydroDatabase? = null

        fun get(context: Context): HydroDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, HydroDatabase::class.java, "hydropulse.db")
                .build().also { instance = it }
        }
    }
}
