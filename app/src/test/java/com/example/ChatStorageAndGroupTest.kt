package com.example

import com.example.core.model.CallLogEntity
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.data.local.CallLogDao
import com.example.data.local.ChatDao
import com.example.data.local.ChatStorageManager
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ChatStorageAndGroupTest {

    private lateinit var chatDao: FakeChatDao
    private lateinit var callLogDao: FakeCallLogDao
    private lateinit var tempMediaDir: File
    private lateinit var dummyDbFile: File

    @Before
    fun setup() {
        chatDao = FakeChatDao()
        callLogDao = FakeCallLogDao()
        tempMediaDir = createTempDirectory("hearthlink_media_test").toFile()
        dummyDbFile = File(tempMediaDir.parentFile, "dummy_db_size.db").apply {
            writeBytes(ByteArray(128))
        }
    }

    @After
    fun tearDown() {
        tempMediaDir.deleteRecursively()
        dummyDbFile.delete()
    }

    @Test
    fun retentionPurgesChatsOlderThan30Days() = runBlocking {
        val manager = ChatStorageManager(
            context = null,
            chatDao = chatDao,
            callLogDao = callLogDao,
            mediaRootDir = tempMediaDir,
            dbFileOverride = dummyDbFile
        )
        val now = 1_800_000_000_000L
        val oldTs = now - (31L * 24L * 60L * 60L * 1000L)
        val recentTs = now - (2L * 24L * 60L * 60L * 1000L)

        val oldMediaFile = manager.createTargetMediaFile("old1", "jpg").apply {
            writeBytes(ByteArray(1024))
        }
        val recentMediaFile = manager.createTargetMediaFile("rec1", "jpg").apply {
            writeBytes(ByteArray(512))
        }

        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "m_old",
                threadId = "peer1",
                isGroup = false,
                senderId = "peer1",
                senderName = "Mom",
                text = "Old photo",
                mediaId = "old1",
                mediaType = "IMAGE",
                mediaLocalPath = oldMediaFile.absolutePath,
                mediaSizeBytes = oldMediaFile.length(),
                mediaStatus = "READY",
                timestamp = oldTs
            )
        )
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "m_recent",
                threadId = "peer1",
                isGroup = false,
                senderId = "peer1",
                senderName = "Mom",
                text = "Recent photo",
                mediaId = "rec1",
                mediaType = "IMAGE",
                mediaLocalPath = recentMediaFile.absolutePath,
                mediaSizeBytes = recentMediaFile.length(),
                mediaStatus = "READY",
                timestamp = recentTs
            )
        )

        val stats = manager.pruneExpiredAndEnforceCap(retentionDays = 30, nowMs = now)
        assertFalse(oldMediaFile.exists())
        assertTrue(recentMediaFile.exists())
        val remaining = chatDao.observeAllMessages().first()
        assertEquals(1, remaining.size)
        assertEquals("m_recent", remaining.first().id)
        assertEquals(1, stats.messageCount)
    }

    @Test
    fun storageCapEvictsOldestRemovableMediaPreservingText() = runBlocking {
        val manager = ChatStorageManager(
            context = null,
            chatDao = chatDao,
            callLogDao = callLogDao,
            mediaRootDir = tempMediaDir,
            dbFileOverride = dummyDbFile,
            capBytes = 1000L
        )
        val now = System.currentTimeMillis()
        val f1 = manager.createTargetMediaFile("m1", "jpg").apply { writeBytes(ByteArray(500)) }
        val f2 = manager.createTargetMediaFile("m2", "jpg").apply { writeBytes(ByteArray(300)) }

        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "msg1",
                threadId = "grp1",
                isGroup = true,
                senderId = "a",
                senderName = "A",
                text = "First caption",
                mediaId = "m1",
                mediaType = "IMAGE",
                mediaLocalPath = f1.absolutePath,
                mediaSizeBytes = 500,
                mediaStatus = "READY",
                timestamp = now - 2000L
            )
        )
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "msg2",
                threadId = "grp1",
                isGroup = true,
                senderId = "b",
                senderName = "B",
                text = "Second caption",
                mediaId = "m2",
                mediaType = "IMAGE",
                mediaLocalPath = f2.absolutePath,
                mediaSizeBytes = 300,
                mediaStatus = "READY",
                timestamp = now - 1000L
            )
        )

        // Incoming 450 bytes + 128 db + 300 f2 = 878 <= 1000, requires evicting oldest f1 (500 bytes)
        val fits = manager.ensureSpaceForMedia(incomingBytes = 450L, retentionDays = 30, nowMs = now)
        assertTrue(fits)
        assertFalse(f1.exists())
        assertTrue(f2.exists())

        val msg1Updated = chatDao.getMessageById("msg1")
        assertNotNull(msg1Updated)
        assertEquals("First caption", msg1Updated?.text)
        assertEquals("REMOVED_STORAGE_LIMIT", msg1Updated?.mediaStatus)
        assertNull(msg1Updated?.mediaLocalPath)

        // Rejects single payload larger than cap & verifies production 2 GB constant
        val tooBig = manager.ensureSpaceForMedia(incomingBytes = 5000L, retentionDays = 30, nowMs = now)
        assertFalse(tooBig)
        assertEquals(2L * 1024L * 1024L * 1024L, ChatStorageManager.MAX_STORAGE_BYTES)
    }

    @Test
    fun userCanManuallyRemoveMediaWithoutLosingText() = runBlocking {
        val manager = ChatStorageManager(
            context = null,
            chatDao = chatDao,
            callLogDao = callLogDao,
            mediaRootDir = tempMediaDir,
            dbFileOverride = dummyDbFile
        )
        val media = manager.createTargetMediaFile("vid1", "mp4").apply { writeBytes(ByteArray(2048)) }
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "msg_rm",
                threadId = "peer2",
                isGroup = false,
                senderId = "peer2",
                senderName = "Sister",
                text = "Check out this clip",
                mediaId = "vid1",
                mediaType = "VIDEO",
                mediaLocalPath = media.absolutePath,
                mediaSizeBytes = media.length(),
                mediaStatus = "READY"
            )
        )

        manager.removeMediaFromMessage("msg_rm", retentionDays = 30)
        assertFalse(media.exists())
        val updated = chatDao.getMessageById("msg_rm")
        assertEquals("Check out this clip", updated?.text)
        assertEquals("REMOVED_BY_USER", updated?.mediaStatus)
        assertEquals(0L, updated?.mediaSizeBytes)
    }

    @Test
    fun signalingMessageRoundTripsGroupCallAndChatPayloads() {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(SignalingMessage::class.java)

        val original = SignalingMessage(
            type = SignalingType.GROUP_CALL_INVITE,
            senderId = "dev-1",
            senderName = "Living Room",
            senderIp = "192.168.1.25",
            senderPort = 8989,
            callId = "grpcall-42",
            isVideo = true,
            groupId = "grp-family",
            groupName = "Family Night",
            memberEndpoints = listOf("dev-1|Living Room|192.168.1.25|8989", "dev-2|Dad|192.168.1.30|8990"),
            isScreenSharing = true,
            isHandRaised = true,
            reactionEmoji = "❤️"
        )
        val json = adapter.toJson(original)
        val decoded = adapter.fromJson(json)
        assertNotNull(decoded)
        assertEquals(SignalingType.GROUP_CALL_INVITE, decoded?.type)
        assertEquals("Family Night", decoded?.groupName)
        assertEquals(2, decoded?.memberEndpoints?.size)
        assertEquals(true, decoded?.isScreenSharing)
        assertEquals("❤️", decoded?.reactionEmoji)
    }

    @Test
    fun readReceiptSignalingAndStatusTransitionsWork() = runBlocking {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(SignalingMessage::class.java)

        val readSignal = SignalingMessage(
            type = SignalingType.CHAT_READ,
            senderId = "dev-2",
            senderName = "Dad",
            senderIp = "192.168.1.30",
            senderPort = 8990,
            senderTransferPort = 8992,
            groupId = "grp-family",
            messageIds = listOf("msg-1", "msg-2"),
            readUpToTimestamp = 1_750_000_000_000L
        )
        val decoded = adapter.fromJson(adapter.toJson(readSignal))
        assertNotNull(decoded)
        assertEquals(SignalingType.CHAT_READ, decoded?.type)
        assertEquals(8992, decoded?.senderTransferPort)
        assertEquals(listOf("msg-1", "msg-2"), decoded?.messageIds)
        assertEquals(1_750_000_000_000L, decoded?.readUpToTimestamp)

        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "msg-1",
                threadId = "peer1",
                isGroup = false,
                senderId = "me",
                senderName = "Me",
                text = "Hello",
                status = "SENT",
                timestamp = 1000L
            )
        )
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = "msg-2",
                threadId = "peer1",
                isGroup = false,
                senderId = "me",
                senderName = "Me",
                text = "Movie link",
                status = "SENT",
                timestamp = 2000L
            )
        )

        assertEquals(2, chatDao.getPendingOutgoingMessages("me").size)
        chatDao.markMessagesDelivered(listOf("msg-1"))
        assertEquals("DELIVERED", chatDao.getMessageById("msg-1")?.status)
        assertEquals("SENT", chatDao.getMessageById("msg-2")?.status)

        chatDao.markMessagesReadUpTo("peer1", "me", 2000L)
        assertEquals("READ", chatDao.getMessageById("msg-1")?.status)
        assertEquals("READ", chatDao.getMessageById("msg-2")?.status)
        assertEquals(0, chatDao.getPendingOutgoingMessages("me").size)
    }

    private class FakeChatDao : ChatDao {
        private val groups = MutableStateFlow<List<ChatGroupEntity>>(emptyList())
        private val messages = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

        override fun observeGroups(): Flow<List<ChatGroupEntity>> = groups
        override suspend fun getGroupById(groupId: String) = groups.value.firstOrNull { it.groupId == groupId }
        override suspend fun upsertGroup(group: ChatGroupEntity) {
            groups.value = groups.value.filterNot { it.groupId == group.groupId } + group
        }
        override suspend fun deleteGroup(groupId: String) {
            groups.value = groups.value.filterNot { it.groupId == groupId }
        }
        override fun observeAllMessages(): Flow<List<ChatMessageEntity>> = messages
        override fun observeMessagesForThread(threadId: String): Flow<List<ChatMessageEntity>> =
            messages.map { list -> list.filter { it.threadId == threadId } }
        override suspend fun getMessageById(id: String) = messages.value.firstOrNull { it.id == id }
        override suspend fun upsertMessage(message: ChatMessageEntity) {
            messages.value = messages.value.filterNot { it.id == message.id } + message
        }
        override suspend fun markThreadRead(threadId: String) {
            messages.value = messages.value.map { if (it.threadId == threadId) it.copy(isRead = true) else it }
        }
        override suspend fun getUnreadIncomingMessages(threadId: String, myDeviceId: String): List<ChatMessageEntity> =
            messages.value.filter { it.threadId == threadId && it.senderId != myDeviceId && !it.isRead }
        override suspend fun markMessagesDelivered(ids: List<String>) {
            val idSet = ids.toSet()
            messages.value = messages.value.map {
                if (idSet.contains(it.id) && (it.status == "SENDING" || it.status == "SENT")) {
                    it.copy(status = "DELIVERED")
                } else it
            }
        }
        override suspend fun markMessagesReadByIds(ids: List<String>, myDeviceId: String) {
            val idSet = ids.toSet()
            messages.value = messages.value.map {
                if (idSet.contains(it.id) && it.senderId == myDeviceId) {
                    it.copy(status = "READ", isRead = true)
                } else it
            }
        }
        override suspend fun markMessagesReadUpTo(threadId: String, myDeviceId: String, upToTs: Long) {
            messages.value = messages.value.map {
                if (it.threadId == threadId && it.senderId == myDeviceId && it.timestamp <= upToTs &&
                    it.status in setOf("SENDING", "SENT", "DELIVERED")
                ) {
                    it.copy(status = "READ", isRead = true)
                } else it
            }
        }
        override suspend fun getPendingOutgoingMessages(myDeviceId: String): List<ChatMessageEntity> =
            messages.value.filter { it.senderId == myDeviceId && it.status == "SENT" }.sortedBy { it.timestamp }
        override suspend fun updateReactions(messageId: String, reactionsCsv: String) {
            messages.value = messages.value.map { if (it.id == messageId) it.copy(reactionsCsv = reactionsCsv) else it }
        }
        override suspend fun markMediaRemoved(messageId: String, status: String) {
            messages.value = messages.value.map {
                if (it.id == messageId) it.copy(mediaLocalPath = null, mediaSizeBytes = 0L, mediaStatus = status) else it
            }
        }
        override suspend fun markThreadMediaRemoved(threadId: String, status: String) {
            messages.value = messages.value.map {
                if (it.threadId == threadId && it.mediaStatus == "READY") {
                    it.copy(mediaLocalPath = null, mediaSizeBytes = 0L, mediaStatus = status)
                } else it
            }
        }
        override suspend fun markAllMediaRemoved(status: String) {
            messages.value = messages.value.map {
                if (it.mediaStatus == "READY") it.copy(mediaLocalPath = null, mediaSizeBytes = 0L, mediaStatus = status) else it
            }
        }
        override suspend fun getMessagesOlderThan(cutoffMs: Long) =
            messages.value.filter { it.timestamp < cutoffMs }
        override suspend fun deleteMessagesOlderThan(cutoffMs: Long): Int {
            val before = messages.value.size
            messages.value = messages.value.filter { it.timestamp >= cutoffMs }
            return before - messages.value.size
        }
        override suspend fun getMessagesWithMediaOldestFirst() =
            messages.value.filter { it.mediaLocalPath != null && it.mediaSizeBytes > 0L }.sortedBy { it.timestamp }
        override suspend fun getOldestMessages(limit: Int) =
            messages.value.sortedBy { it.timestamp }.take(limit)
        override suspend fun deleteMessagesByIds(ids: List<String>) {
            val idSet = ids.toSet()
            messages.value = messages.value.filterNot { idSet.contains(it.id) }
        }
        override suspend fun deleteThreadMessages(threadId: String) {
            messages.value = messages.value.filterNot { it.threadId == threadId }
        }
        override suspend fun clearAllMessages() {
            messages.value = emptyList()
        }
        override suspend fun countMessages() = messages.value.size
        override suspend fun countActiveMedia() = messages.value.count { it.mediaStatus == "READY" }
        override suspend fun oldestMessageTimestamp() = messages.value.minOfOrNull { it.timestamp }
    }

    private class FakeCallLogDao : CallLogDao {
        private val logs = MutableStateFlow<List<CallLogEntity>>(emptyList())
        override fun observeRecentCalls(): Flow<List<CallLogEntity>> = logs
        override suspend fun insertCallLog(log: CallLogEntity) {
            logs.value = logs.value + log
        }
        override suspend fun deleteLogsOlderThan(cutoffMs: Long) {
            logs.value = logs.value.filter { it.timestamp >= cutoffMs }
        }
        override suspend fun clearAll() {
            logs.value = emptyList()
        }
    }
}
