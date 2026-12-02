package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.core.model.AlertEventEntity
import com.example.core.model.ContactEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY addedAt DESC")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getContactById(deviceId: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: ContactEntity)

    @Query("UPDATE contacts SET lastKnownIp = :ip, port = :port, role = :role WHERE deviceId = :deviceId")
    suspend fun updateEndpoint(deviceId: String, ip: String, port: Int, role: String)

    @Query("UPDATE contacts SET nickname = :nickname WHERE deviceId = :deviceId")
    suspend fun renameContact(deviceId: String, nickname: String)

    @Query("DELETE FROM contacts WHERE deviceId = :deviceId")
    suspend fun deleteContact(deviceId: String)
}

@Dao
interface AlertEventDao {
    @Query("SELECT * FROM alert_events ORDER BY timestamp DESC LIMIT 100")
    fun observeRecentAlerts(): Flow<List<AlertEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlert(event: AlertEventEntity)

    @Query("DELETE FROM alert_events")
    suspend fun clearAll()
}
