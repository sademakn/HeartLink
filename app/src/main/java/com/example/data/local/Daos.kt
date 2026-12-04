package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.core.model.AlertEventEntity
import com.example.core.model.CallLogEntity
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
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

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_groups ORDER BY updatedAt DESC")
    fun observeGroups(): Flow<List<ChatGroupEntity>>

    @Query("SELECT * FROM chat_groups WHERE groupId = :groupId LIMIT 1")
    suspend fun getGroupById(groupId: String): ChatGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroup(group: ChatGroupEntity)

    @Query("DELETE FROM chat_groups WHERE groupId = :groupId")
    suspend fun deleteGroup(groupId: String)

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY timestamp ASC")
    fun observeMessagesForThread(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getMessageById(id: String): ChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("UPDATE chat_messages SET isRead = 1 WHERE threadId = :threadId AND isRead = 0")
    suspend fun markThreadRead(threadId: String)

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId AND senderId != :myDeviceId AND isRead = 0")
    suspend fun getUnreadIncomingMessages(threadId: String, myDeviceId: String): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET status = 'DELIVERED' WHERE id IN (:ids) AND status IN ('SENDING', 'SENT')")
    suspend fun markMessagesDelivered(ids: List<String>)

    @Query("UPDATE chat_messages SET status = 'READ', isRead = 1 WHERE id IN (:ids) AND senderId = :myDeviceId")
    suspend fun markMessagesReadByIds(ids: List<String>, myDeviceId: String)

    @Query("UPDATE chat_messages SET status = 'READ', isRead = 1 WHERE threadId = :threadId AND senderId = :myDeviceId AND timestamp <= :upToTs AND status IN ('SENDING', 'SENT', 'DELIVERED')")
    suspend fun markMessagesReadUpTo(threadId: String, myDeviceId: String, upToTs: Long)

    @Query("SELECT * FROM chat_messages WHERE senderId = :myDeviceId AND status = 'SENT' ORDER BY timestamp ASC")
    suspend fun getPendingOutgoingMessages(myDeviceId: String): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET reactionsCsv = :reactionsCsv WHERE id = :messageId")
    suspend fun updateReactions(messageId: String, reactionsCsv: String)

    @Query("UPDATE chat_messages SET mediaLocalPath = NULL, mediaSizeBytes = 0, mediaStatus = :status WHERE id = :messageId")
    suspend fun markMediaRemoved(messageId: String, status: String)

    @Query("UPDATE chat_messages SET mediaLocalPath = NULL, mediaSizeBytes = 0, mediaStatus = :status WHERE threadId = :threadId AND mediaStatus = 'READY'")
    suspend fun markThreadMediaRemoved(threadId: String, status: String)

    @Query("UPDATE chat_messages SET mediaLocalPath = NULL, mediaSizeBytes = 0, mediaStatus = :status WHERE mediaStatus = 'READY'")
    suspend fun markAllMediaRemoved(status: String)

    @Query("SELECT * FROM chat_messages WHERE timestamp < :cutoffMs")
    suspend fun getMessagesOlderThan(cutoffMs: Long): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE timestamp < :cutoffMs")
    suspend fun deleteMessagesOlderThan(cutoffMs: Long): Int

    @Query("SELECT * FROM chat_messages WHERE mediaLocalPath IS NOT NULL AND mediaSizeBytes > 0 ORDER BY timestamp ASC")
    suspend fun getMessagesWithMediaOldestFirst(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getOldestMessages(limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE id IN (:ids)")
    suspend fun deleteMessagesByIds(ids: List<String>)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun deleteThreadMessages(threadId: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun countMessages(): Int

    @Query("SELECT COUNT(*) FROM chat_messages WHERE mediaStatus = 'READY'")
    suspend fun countActiveMedia(): Int

    @Query("SELECT MIN(timestamp) FROM chat_messages")
    suspend fun oldestMessageTimestamp(): Long?
}

@Dao
interface CallLogDao {
    @Query("SELECT * FROM call_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecentCalls(): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: CallLogEntity)

    @Query("DELETE FROM call_logs WHERE timestamp < :cutoffMs")
    suspend fun deleteLogsOlderThan(cutoffMs: Long)

    @Query("DELETE FROM call_logs")
    suspend fun clearAll()
}
