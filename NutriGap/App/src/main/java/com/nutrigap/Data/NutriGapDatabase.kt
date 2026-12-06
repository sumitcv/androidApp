package com.nutrigap.Data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val ageYears: Int,
    val gender: String,
    val heightCm: Double,
    val weightKg: Double,
    val activityLevel: String,
    val goal: String,
    val targetWeightKg: Double?,
    @ColumnInfo(defaultValue = "STEADY") val weightPace: String,
    /** Comma-separated MedicalCondition names. */
    val medicalConditions: String,
    val mealGapHours: Int,
    val calorieTarget: Int,
    val proteinTarget: Int
) {
    companion object {
        const val SINGLE_ROW_ID = 1
    }
}

@Entity(tableName = "meals", indices = [Index("dayEpoch"), Index("timestamp")])
data class MealEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Epoch millis when the meal was eaten. */
    val timestamp: Long,
    /** LocalDate.toEpochDay() of [timestamp] in the device time zone. */
    val dayEpoch: Long,
    val title: String,
    val calories: Int,
    val protein: Double
)

@Entity(
    tableName = "meal_items",
    foreignKeys = [ForeignKey(
        entity = MealEntity::class,
        parentColumns = ["id"],
        childColumns = ["mealID"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("mealID")]
)
data class MealItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mealID: Long,
    val description: String,
    val calories: Int,
    val protein: Double,
    /** Catalog id or "custom_<n>"; null for items logged before v3. Lets a meal be reopened for editing. */
    val foodID: String? = null,
    @ColumnInfo(defaultValue = "1") val quantity: Double = 1.0,
    /** Comma-separated add-on ids. */
    @ColumnInfo(defaultValue = "") val addOnIDs: String = ""
)

/** A food the user created themselves (e.g. a dish missing from the catalog). */
@Entity(tableName = "custom_foods")
data class CustomFoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: String,
    val kcalPerUnit: Int,
    val proteinPerUnit: Double,
    val createdAt: Long
)

data class MealWithItems(
    @Embedded val meal: MealEntity,
    @Relation(parentColumn = "id", entityColumn = "mealID")
    val items: List<MealItemEntity>
)

data class DaySummary(
    val dayEpoch: Long,
    val calories: Int,
    val protein: Double,
    val mealCount: Int
)

@Dao
interface ProfileDAO {
    @Query("SELECT * FROM user_profile WHERE id = 1")
    fun observe(): Flow<UserProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: UserProfileEntity)
}

@Dao
interface MealDAO {
    @Insert
    suspend fun insertMeal(meal: MealEntity): Long

    @Insert
    suspend fun insertItems(items: List<MealItemEntity>)

    @Transaction
    suspend fun insertMealWithItems(meal: MealEntity, items: List<MealItemEntity>): Long {
        val mealID = insertMeal(meal)
        insertItems(items.map { it.copy(mealID = mealID) })
        return mealID
    }

    @androidx.room.Update
    suspend fun updateMeal(meal: MealEntity)

    @Query("DELETE FROM meal_items WHERE mealID = :mealID")
    suspend fun deleteItemsOf(mealID: Long)

    /** Replaces a meal's row and all of its items in one transaction. */
    @Transaction
    suspend fun replaceMeal(meal: MealEntity, items: List<MealItemEntity>) {
        updateMeal(meal)
        deleteItemsOf(meal.id)
        insertItems(items.map { it.copy(mealID = meal.id) })
    }

    @Query("DELETE FROM meals WHERE id = :mealID")
    suspend fun deleteMeal(mealID: Long)

    /** Most recently eaten distinct foods, newest first — feeds the "Recent" list. */
    @Query(
        """
        SELECT i.foodID FROM meal_items i JOIN meals m ON m.id = i.mealID
        WHERE i.foodID IS NOT NULL
        GROUP BY i.foodID
        ORDER BY MAX(m.timestamp) DESC
        LIMIT :limit
        """
    )
    fun observeRecentFoodIDs(limit: Int): Flow<List<String>>

    @Query("DELETE FROM meals WHERE dayEpoch < :oldestDayToKeep")
    suspend fun deleteOlderThan(oldestDayToKeep: Long): Int

    @Transaction
    @Query("SELECT * FROM meals WHERE dayEpoch = :dayEpoch ORDER BY timestamp ASC")
    fun observeDay(dayEpoch: Long): Flow<List<MealWithItems>>

    @Query("SELECT * FROM meals WHERE dayEpoch < :dayEpoch ORDER BY timestamp DESC LIMIT 1")
    fun observeLastMealBefore(dayEpoch: Long): Flow<MealEntity?>

    @Query("SELECT * FROM meals ORDER BY timestamp DESC LIMIT 1")
    fun observeLatestMeal(): Flow<MealEntity?>

    @Query(
        """
        SELECT dayEpoch, SUM(calories) AS calories, SUM(protein) AS protein, COUNT(*) AS mealCount
        FROM meals
        WHERE dayEpoch >= :fromDay
        GROUP BY dayEpoch
        ORDER BY dayEpoch DESC
        """
    )
    fun observeDailySummaries(fromDay: Long): Flow<List<DaySummary>>
}

@Dao
interface CustomFoodDAO {
    @Query("SELECT * FROM custom_foods ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<CustomFoodEntity>>

    @Insert
    suspend fun insert(food: CustomFoodEntity): Long
}

@Database(
    entities = [UserProfileEntity::class, MealEntity::class, MealItemEntity::class, CustomFoodEntity::class],
    version = 3,
    exportSchema = true
)
abstract class NutriGapDatabase : RoomDatabase() {
    abstract fun profileDAO(): ProfileDAO
    abstract fun mealDAO(): MealDAO
    abstract fun customFoodDAO(): CustomFoodDAO

    companion object {
        private const val DB_NAME = "nutrigap.db"

        @Volatile
        private var instance: NutriGapDatabase? = null

        fun getInstance(context: Context): NutriGapDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NutriGapDatabase::class.java,
                    DB_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }

        /** v2 adds target weight and pace to the profile; existing users keep their data. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_profile ADD COLUMN targetWeightKg REAL")
                db.execSQL("ALTER TABLE user_profile ADD COLUMN weightPace TEXT NOT NULL DEFAULT 'STEADY'")
            }
        }

        /** v3 adds user-created foods and stores enough per item to reopen a meal for editing. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE meal_items ADD COLUMN foodID TEXT")
                db.execSQL("ALTER TABLE meal_items ADD COLUMN quantity REAL NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE meal_items ADD COLUMN addOnIDs TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `custom_foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, `unit` TEXT NOT NULL, `kcalPerUnit` INTEGER NOT NULL, " +
                        "`proteinPerUnit` REAL NOT NULL, `createdAt` INTEGER NOT NULL)"
                )
            }
        }
    }
}
