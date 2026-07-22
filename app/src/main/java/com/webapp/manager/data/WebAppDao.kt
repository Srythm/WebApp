package com.webapp.manager.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WebAppDao {
    @Query("SELECT * FROM web_apps ORDER BY created_time DESC")
    fun observeAll(): Flow<List<WebAppEntity>>

    @Query("SELECT * FROM web_apps ORDER BY created_time DESC")
    suspend fun getAll(): List<WebAppEntity>

    @Query("SELECT * FROM web_apps WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<WebAppEntity?>

    @Query("SELECT * FROM web_apps WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WebAppEntity?

    @Upsert
    suspend fun upsert(webApp: WebAppEntity)

    @Delete
    suspend fun delete(webApp: WebAppEntity)
}
