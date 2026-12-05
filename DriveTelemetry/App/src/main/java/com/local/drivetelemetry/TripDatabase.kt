package com.local.drivetelemetry

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Entity
// ---------------------------------------------------------------------------------------------

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTimeMillis: Long,
    val endTimeMillis: Long,
    val distanceMeters: Double,
    val elapsedSeconds: Double,
    val movingSeconds: Double,
    val idleSeconds: Double,
    val maxSpeedKmh: Double,
    val overallAverageKmh: Double,
    val movingAverageKmh: Double,
    val minAltitudeMeters: Double?,
    val maxAltitudeMeters: Double?,
    /** Seconds per speed zone, [SPEED_BUCKET_COUNT] values (stored as a comma-separated string). */
    val bucketSeconds: List<Double>,
) {
    // Functions (not properties) so Room never mistakes them for columns.
    fun distanceKm(): Double = distanceMeters / 1000.0

    fun bucketPercent(index: Int): Double =
        if (elapsedSeconds > 0) (bucketSeconds.getOrNull(index) ?: 0.0) / elapsedSeconds * 100.0 else 0.0

    companion object {
        fun fromSnapshot(snapshot: TelemetrySnapshot, endTimeMillis: Long) = TripEntity(
            startTimeMillis = snapshot.tripStartWallMillis,
            endTimeMillis = endTimeMillis,
            distanceMeters = snapshot.distanceMeters,
            elapsedSeconds = snapshot.elapsedSeconds,
            movingSeconds = snapshot.movingSeconds,
            idleSeconds = snapshot.idleSeconds,
            maxSpeedKmh = snapshot.maxSpeedKmh,
            overallAverageKmh = snapshot.overallAverageKmh,
            movingAverageKmh = snapshot.movingAverageKmh,
            minAltitudeMeters = snapshot.minAltitudeMeters,
            maxAltitudeMeters = snapshot.maxAltitudeMeters,
            bucketSeconds = snapshot.bucketSeconds,
        )
    }
}

/** A place the driver saved: where the car was left after a trip ([SpotKind.PARKING]) or a spot saved by hand. */
@Entity(tableName = "saved_spots")
data class SavedSpotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val label: String,
    val note: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
    val accuracyMeters: Float?,
    val timestampMillis: Long,
    /** A pinned spot is never replaced or cleaned up automatically. */
    val isPinned: Boolean,
)

/** One harsh braking, harsh acceleration or sharp turn during a saved trip. Deleted together with its trip. */
@Entity(
    tableName = "trip_events",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class TripEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    /** A [DrivingEventType] name. */
    val type: String,
    val timestampMillis: Long,
    val speedKmh: Double,
    val magnitudeMps2: Double,
    val latitude: Double,
    val longitude: Double,
) {
    fun eventType(): DrivingEventType? = DrivingEventType.entries.firstOrNull { it.name == type }

    companion object {
        fun from(event: DrivingEvent, tripId: Long) = TripEventEntity(
            tripId = tripId,
            type = event.type.name,
            timestampMillis = event.wallMillis,
            speedKmh = event.speedKmh,
            magnitudeMps2 = event.magnitudeMps2,
            latitude = event.latitude,
            longitude = event.longitude,
        )
    }
}

class TripConverters {
    @TypeConverter
    fun fromDoubleList(values: List<Double>): String = values.joinToString(",")

    @TypeConverter
    fun toDoubleList(stored: String): List<Double> =
        if (stored.isBlank()) emptyList() else stored.split(',').map { it.toDoubleOrNull() ?: 0.0 }
}

// ---------------------------------------------------------------------------------------------
// DAO
// ---------------------------------------------------------------------------------------------

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: TripEntity): Long

    @Query("SELECT * FROM trips ORDER BY startTimeMillis DESC")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun getById(id: Long): TripEntity?

    @Delete
    suspend fun delete(trip: TripEntity)
}

@Dao
interface EventDao {
    @Insert
    suspend fun insertAll(events: List<TripEventEntity>)

    @Query("SELECT * FROM trip_events ORDER BY timestampMillis ASC")
    fun observeAll(): Flow<List<TripEventEntity>>

    @Query("SELECT * FROM trip_events WHERE tripId = :tripId ORDER BY timestampMillis ASC")
    suspend fun forTrip(tripId: Long): List<TripEventEntity>
}

@Dao
interface SpotDao {
    @Query("SELECT * FROM saved_spots ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<SavedSpotEntity>>

    @Query("SELECT * FROM saved_spots WHERE id = :id")
    suspend fun getById(id: Long): SavedSpotEntity?

    @Insert
    suspend fun insert(spot: SavedSpotEntity): Long

    @Update
    suspend fun update(spot: SavedSpotEntity)

    @Query("DELETE FROM saved_spots WHERE id = :id")
    suspend fun delete(id: Long)

    /** Keeps the newest [keep] parking spots that are not pinned; pinned ones and hand-saved spots are never removed. */
    @Query(
        "DELETE FROM saved_spots WHERE kind = 'PARKING' AND isPinned = 0 AND id NOT IN " +
            "(SELECT id FROM saved_spots WHERE kind = 'PARKING' AND isPinned = 0 ORDER BY timestampMillis DESC LIMIT :keep)",
    )
    suspend fun trimUnpinnedParking(keep: Int)
}

// ---------------------------------------------------------------------------------------------
// Database
// ---------------------------------------------------------------------------------------------

@Database(
    entities = [TripEntity::class, SavedSpotEntity::class, TripEventEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(TripConverters::class)
abstract class TripDatabase : RoomDatabase() {

    abstract fun tripDao(): TripDao
    abstract fun eventDao(): EventDao
    abstract fun spotDao(): SpotDao

    companion object {
        private const val DATABASE_NAME = "trips.db"

        /**
         * Version 1 to 2: adds the tables for saved spots and trip events. The trips table is not touched, so every
         * saved trip survives the update. The statements are exactly what Room writes in schemas/.../2.json.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_spots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `label` TEXT NOT NULL, `note` TEXT NOT NULL, `latitude` REAL NOT NULL, " +
                        "`longitude` REAL NOT NULL, `altitudeMeters` REAL, `accuracyMeters` REAL, " +
                        "`timestampMillis` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trip_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`tripId` INTEGER NOT NULL, `type` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, " +
                        "`speedKmh` REAL NOT NULL, `magnitudeMps2` REAL NOT NULL, `latitude` REAL NOT NULL, " +
                        "`longitude` REAL NOT NULL, FOREIGN KEY(`tripId`) REFERENCES `trips`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trip_events_tripId` ON `trip_events` (`tripId`)")
            }
        }

        @Volatile private var instance: TripDatabase? = null

        /** Outlives any screen or service, so a trip save is never cancelled half-way. */
        val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun get(context: Context): TripDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, TripDatabase::class.java, DATABASE_NAME)
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}

// ---------------------------------------------------------------------------------------------
// CSV export
// ---------------------------------------------------------------------------------------------

object TripCSVExporter {

    private const val EXPORT_DIR = "exports"

    /** Writes the CSV to cacheDir/exports and opens the Android share sheet. */
    suspend fun share(context: Context, trip: TripEntity) {
        val uri = withContext(Dispatchers.IO) { writeFile(context, trip) }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Drive telemetry – ${dateLabel(trip.startTimeMillis)}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Export trip CSV").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun writeFile(context: Context, trip: TripEntity): Uri {
        val dir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(trip.startTimeMillis))
        val file = File(dir, "trip_${trip.id}_$stamp.csv")
        file.writeText(buildCSV(trip), Charsets.UTF_8)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun buildCSV(trip: TripEntity): String = buildString {
        fun row(vararg cells: Any?) = appendLine(cells.joinToString(",") { escape(it?.toString() ?: "") })
        fun num(value: Double, decimals: Int = 2) = String.format(Locale.US, "%.${decimals}f", value)

        row("Drive Telemetry – Trip Summary")
        row("Metric", "Value")
        row("Trip ID", trip.id)
        row("Start", dateLabel(trip.startTimeMillis))
        row("End", dateLabel(trip.endTimeMillis))
        row("Distance (km)", num(trip.distanceKm(), 3))
        row("Total elapsed time", formatHMS(trip.elapsedSeconds))
        row("Moving time", formatHMS(trip.movingSeconds))
        row("Idle time", formatHMS(trip.idleSeconds))
        row("Overall average speed (km/h)", num(trip.overallAverageKmh, 1))
        row("Moving average speed (km/h)", num(trip.movingAverageKmh, 1))
        row("Max speed (km/h)", num(trip.maxSpeedKmh, 1))
        row("Min altitude (m)", trip.minAltitudeMeters?.let { num(it, 0) } ?: "")
        row("Max altitude (m)", trip.maxAltitudeMeters?.let { num(it, 0) } ?: "")
        appendLine()
        row("Speed Bracket (km/h)", "Duration (HH:MM:SS)", "Seconds", "Percent of trip (%)")
        for (index in 0 until SPEED_BUCKET_COUNT) {
            val seconds = trip.bucketSeconds.getOrNull(index) ?: 0.0
            row(SPEED_BUCKET_LABELS[index].replace(" – ", "-"), formatHMS(seconds), num(seconds, 0), num(trip.bucketPercent(index), 1))
        }
    }

    private fun escape(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\n' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell

    fun dateLabel(millis: Long): String =
        SimpleDateFormat("EEE dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(millis))
}
