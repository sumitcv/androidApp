package com.routefinderx.app

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

@Entity
data class SavedSearch(@PrimaryKey val searchKey: String, val routesJSON: String, val savedAt: Long)

@Entity
data class RecentPlace(
    @PrimaryKey val placeKey: String,
    val name: String,
    val detail: String,
    val latitude: Double,
    val longitude: Double,
    val usedAt: Long,
)

@Dao
interface RouteDAO {
    @Query("SELECT * FROM SavedSearch WHERE searchKey = :searchKey")
    suspend fun getSearch(searchKey: String): SavedSearch?

    @Upsert
    suspend fun saveSearch(search: SavedSearch)

    @Query("SELECT * FROM RecentPlace ORDER BY usedAt DESC LIMIT 6")
    suspend fun getRecentPlaces(): List<RecentPlace>

    @Upsert
    suspend fun savePlace(place: RecentPlace)
}

@Database(entities = [SavedSearch::class, RecentPlace::class], version = 1, exportSchema = false)
abstract class RouteDatabase : RoomDatabase() {
    abstract fun routeDAO(): RouteDAO

    companion object {
        fun create(context: Context): RouteDatabase =
            Room.databaseBuilder(context, RouteDatabase::class.java, "RouteFinderX.db").build()
    }
}
