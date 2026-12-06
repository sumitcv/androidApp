package com.paperaqi.Data.History

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.paperaqi.Domain.ExposureRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface ExposureDAO {

    @Insert
    suspend fun insert(record: ExposureRecord): Long

    @Query("SELECT * FROM exposure_records WHERE timestampMillis >= :sinceMillis ORDER BY timestampMillis DESC")
    fun observeSince(sinceMillis: Long): Flow<List<ExposureRecord>>

    @Query("SELECT * FROM exposure_records ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latest(): ExposureRecord?

    @Query("DELETE FROM exposure_records WHERE timestampMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int
}

@Database(entities = [ExposureRecord::class], version = 1, exportSchema = false)
abstract class ExposureDatabase : RoomDatabase() {

    abstract fun exposureDAO(): ExposureDAO

    companion object {
        private const val DATABASE_NAME = "exposure_history.db"

        @Volatile
        private var instance: ExposureDatabase? = null

        fun get(context: Context): ExposureDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ExposureDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
    }
}
