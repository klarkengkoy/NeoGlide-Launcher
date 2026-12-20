package com.smyddevstudio.neoglidelauncher.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smyddevstudio.neoglidelauncher.data.local.entity.AppEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM apps ORDER BY label ASC")
    fun getAllApps(): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps")
    suspend fun getAllAppsList(): List<AppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApps(apps: List<AppEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertApp(app: AppEntity)

    @Query("SELECT * FROM apps WHERE category = :category ORDER BY label ASC")
    fun getAppsByCategory(category: String): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps WHERE category = :category")
    suspend fun getAppsByCategoryList(category: String): List<AppEntity>

    @Query("SELECT * FROM apps WHERE packageName = :packageName")
    suspend fun getAppByPackageName(packageName: String): AppEntity?

    @Update
    suspend fun updateApp(app: AppEntity)

    @Query("UPDATE apps SET category = :newCategory WHERE category = :oldCategory")
    suspend fun updateAllAppsInCategory(oldCategory: String, newCategory: String)

    @Query("UPDATE apps SET category = :category, isUserCategorized = :isUserCategorized WHERE packageName = :packageName")
    suspend fun updateAppCategory(packageName: String, category: String, isUserCategorized: Boolean = false)

    @Query("UPDATE apps SET category = 'FOLDER' WHERE packageName = :packageName")
    suspend fun markAppAsInFolder(packageName: String)

    @Query("UPDATE apps SET lastUsedTime = :time WHERE packageName = :packageName")
    suspend fun updateLastUsedTime(packageName: String, time: Long)

    @Query("UPDATE apps SET isFavorite = :isFavorite WHERE packageName = :packageName")
    suspend fun updateFavorite(packageName: String, isFavorite: Boolean)

    @Query("UPDATE apps SET isFavorite = 0")
    suspend fun clearAllFavorites()

    @Query("DELETE FROM apps WHERE packageName = :packageName")
    suspend fun deleteAppByPackageName(packageName: String)

    @Query("DELETE FROM apps")
    suspend fun deleteAllApps()
}
