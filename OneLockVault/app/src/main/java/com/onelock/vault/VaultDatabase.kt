package com.onelock.vault

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction

/**
 * Field-level encryption: the whole entry is AES-256-GCM sealed into [payload].
 * Only the ID and the update time are stored in clear text.
 */
@Entity(tableName = "entries")
class EntryRecord(
    @PrimaryKey val entryID: String,
    val updatedAt: Long,
    val payload: ByteArray,
)

@Dao
abstract class EntryDao {
    @Query("SELECT * FROM entries")
    abstract suspend fun getAll(): List<EntryRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(record: EntryRecord)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertAll(records: List<EntryRecord>)

    @Query("DELETE FROM entries WHERE entryID = :entryID")
    abstract suspend fun delete(entryID: String)

    @Query("DELETE FROM entries")
    abstract suspend fun deleteAll()

    @Transaction
    open suspend fun replaceAll(records: List<EntryRecord>) {
        deleteAll()
        upsertAll(records)
    }
}

@Database(entities = [EntryRecord::class], version = 1, exportSchema = false)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao

    companion object {
        @Volatile private var instance: VaultDatabase? = null

        fun get(context: Context): VaultDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, VaultDatabase::class.java, "OneLockVault.db")
                .build().also { instance = it }
        }
    }
}
