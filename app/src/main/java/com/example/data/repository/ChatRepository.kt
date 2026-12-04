package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.model.CallLogEntity
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.PeerDevice
import com.example.core.model.SignalingMessage
import com.example.core.model.SignalingType
import com.example.data.local.CallLogDao
import com.example.data.local.ChatDao
import com.example.data.local.ChatStorageManager
import com.example.data.local.ChatStorageStats
import com.example.data.local.PreferencesRepository
import com.example.network.discovery.NetworkUtils
import com.example.network.signaling.SignalingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed class ChatActionFeedback {
    data class StorageLimitBlocked(val requestedBytes: Long, val capBytes: Long) : ChatActionFeedback()
    data class MediaRemoved(val count: Int) : ChatActionFeedback()
    data class RetentionCleaned(val removedCount: Int) : ChatActionFeedback()
}

class ChatRepository(
    private val context: Context,
    private val chatDao: ChatDao,
    private val callLogDao: CallLogDao,
    val storageManager: ChatStorageManager,
    private val preferences: PreferencesRepository,
    private val signalingEngine: SignalingEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val groups: Flow<List<ChatGroupEntity>> = chatDao.observeGroups()
    val allMessages: Flow<List<ChatMessageEntity>> = chatDao.observeAllMessages()
    val recentCallLogs: Flow<List<CallLogEntity>> = callLogDao.observeRecentCalls()
    val storageStats: StateFlow<ChatStorageStats> = storageManager.stats

    private val _feedback = MutableSharedFlow<ChatActionFeedback>(extraBufferCapacity = 16)
    val feedback: SharedFlow<ChatActionFeedback> = _feedback.asSharedFlow()

    init {
        signalingEngine.mediaFileProvider = { mediaId ->
            storageManager.resolveMediaFile(mediaId)
        }
        scope.launch {
            val id = preferences.identityFlow.first()
            storageManager.pruneExpiredAndEnforceCap(id.chatRetentionDays)
        }
    }

    fun observeThreadMessages(threadId: String): Flow<List<ChatMessageEntity>> =
        chatDao.observeMessagesForThread(threadId)

    suspend fun runRetentionAndCapMaintenance() {
        val days = preferences.identityFlow.first().chatRetentionDays
        val stats = storageManager.pruneExpiredAndEnforceCap(days)
        if (stats.lastPurgeRemovedCount > 0) {
            _feedback.tryEmit(ChatActionFeedback.RetentionCleaned(stats.lastPurgeRemovedCount))
        }
    }

    suspend fun markThreadRead(threadId: String) {
        chatDao.markThreadRead(threadId)
    }

    suspend fun createOrUpdateGroup(
        name: String,
        members: List<PeerDevice>,
        existingGroupId: String? = null
    ): ChatGroupEntity? {
        val cleanName = name.trim().take(40)
        if (cleanName.isEmpty()) return null
        val myId = preferences.ensureDeviceIdentity()
        val now = System.currentTimeMillis()
        val allMemberIds = (members.map { it.deviceId } + myId.uuid).distinct()
        val allMemberNames = (members.map { it.nickname } + myId.nickname).distinct()

        val group = ChatGroupEntity(
            groupId = existingGroupId ?: "grp-${UUID.randomUUID()}",
            name = cleanName,
            memberIdsCsv = allMemberIds.joinToString(","),
            memberNamesCsv = allMemberNames.joinToString(","),
            createdById = myId.uuid,
            createdAt = now,
            updatedAt = now
        )
        chatDao.upsertGroup(group)

        val localIp = NetworkUtils.getLocalLanIpAddress()
        val syncMsg = SignalingMessage(
            type = SignalingType.CHAT_GROUP_SYNC,
            senderId = myId.uuid,
            senderName = myId.nickname,
            senderIp = localIp,
            senderPort = signalingEngine.activePort.value,
            groupId = group.groupId,
            groupName = group.name,
            memberIds = allMemberIds,
            memberNames = allMemberNames,
            timestamp = now
        )
        members.filter { it.isOnline }.forEach { peer ->
            signalingEngine.sendMessage(peer.ipAddress, peer.port, syncMsg)
        }
        return group
    }

    suspend fun sendTextMessage(
        threadId: String,
        isGroup: Boolean,
        text: String,
        targetPeers: List<PeerDevice>,
        replyToId: String? = null,
        replyPreview: String? = null
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val myId = preferences.ensureDeviceIdentity()
        val now = System.currentTimeMillis()
        val msgId = UUID.randomUUID().toString()

        val entity = ChatMessageEntity(
            id = msgId,
            threadId = threadId,
            isGroup = isGroup,
            senderId = myId.uuid,
            senderName = myId.nickname,
            text = clean,
            replyToId = replyToId,
            replyPreview = replyPreview,
            status = "SENDING",
            isRead = true,
            timestamp = now
        )
        chatDao.upsertMessage(entity)
        storageManager.pruneExpiredAndEnforceCap(myId.chatRetentionDays)

        val packet = SignalingMessage(
            type = SignalingType.CHAT_MESSAGE,
            senderId = myId.uuid,
            senderName = myId.nickname,
            senderIp = NetworkUtils.getLocalLanIpAddress(),
            senderPort = signalingEngine.activePort.value,
            groupId = if (isGroup) threadId else null,
            groupName = if (isGroup) chatDao.getGroupById(threadId)?.name else null,
            memberIds = if (isGroup) chatDao.getGroupById(threadId)?.memberIdsCsv?.split(",")?.filter { it.isNotBlank() } else null,
            memberNames = if (isGroup) chatDao.getGroupById(threadId)?.memberNamesCsv?.split(",")?.filter { it.isNotBlank() } else null,
            messageId = msgId,
            chatText = clean,
            replyToId = replyToId,
            replyPreview = replyPreview,
            mediaType = "NONE",
            timestamp = now
        )

        var anyDelivered = false
        targetPeers.filter { it.deviceId != myId.uuid }.forEach { peer ->
            val ok = signalingEngine.sendMessage(peer.ipAddress, peer.port, packet)
            if (ok) anyDelivered = true
        }
        chatDao.upsertMessage(entity.copy(status = if (anyDelivered) "DELIVERED" else "SENT"))
    }

    suspend fun sendMediaFromUri(
        threadId: String,
        isGroup: Boolean,
        uri: Uri,
        caption: String,
        targetPeers: List<PeerDevice>,
        forcedMediaType: String? = null
    ): Boolean {
        val myId = preferences.ensureDeviceIdentity()
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val resolvedName = queryDisplayName(uri) ?: "attachment_${System.currentTimeMillis()}"
        val ext = resolvedName.substringAfterLast('.', missingDelimiterValue = "").ifBlank {
            when {
                mime.startsWith("image/") -> "jpg"
                mime.startsWith("video/") -> "mp4"
                mime.startsWith("audio/") -> "m4a"
                else -> "bin"
            }
        }
        val mediaType = forcedMediaType ?: when {
            mime.startsWith("image/") -> "IMAGE"
            mime.startsWith("video/") -> "VIDEO"
            mime.startsWith("audio/") -> "AUDIO"
            else -> "FILE"
        }

        val mediaId = UUID.randomUUID().toString().replace("-", "")
        val destFile = storageManager.createTargetMediaFile(mediaId, ext)
        val copiedOk = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
            } != null
        }.getOrDefault(false)

        if (!copiedOk || !destFile.exists() || destFile.length() <= 0L) {
            runCatching { destFile.delete() }
            return false
        }

        val fileSize = destFile.length()
        val hasSpace = storageManager.ensureSpaceForMedia(fileSize, myId.chatRetentionDays)
        if (!hasSpace) {
            runCatching { destFile.delete() }
            _feedback.tryEmit(
                ChatActionFeedback.StorageLimitBlocked(fileSize, ChatStorageManager.MAX_STORAGE_BYTES)
            )
            return false
        }

        return sendPreparedLocalMediaFile(
            threadId = threadId,
            isGroup = isGroup,
            file = destFile,
            mediaId = mediaId,
            mediaType = mediaType,
            fileName = resolvedName,
            mimeType = mime,
            caption = caption,
            targetPeers = targetPeers
        )
    }

    suspend fun sendVoiceNoteFile(
        threadId: String,
        isGroup: Boolean,
        audioFile: File,
        targetPeers: List<PeerDevice>
    ): Boolean {
        if (!audioFile.exists() || audioFile.length() <= 0L) return false
        val myId = preferences.ensureDeviceIdentity()
        val fileSize = audioFile.length()
        val hasSpace = storageManager.ensureSpaceForMedia(fileSize, myId.chatRetentionDays)
        if (!hasSpace) {
            runCatching { audioFile.delete() }
            _feedback.tryEmit(
                ChatActionFeedback.StorageLimitBlocked(fileSize, ChatStorageManager.MAX_STORAGE_BYTES)
            )
            return false
        }

        val mediaId = UUID.randomUUID().toString().replace("-", "")
        val destFile = storageManager.createTargetMediaFile(mediaId, "m4a")
        runCatching { audioFile.copyTo(destFile, overwrite = true) }
        runCatching { audioFile.delete() }

        return sendPreparedLocalMediaFile(
            threadId = threadId,
            isGroup = isGroup,
            file = destFile,
            mediaId = mediaId,
            mediaType = "AUDIO",
            fileName = "voice_note.m4a",
            mimeType = "audio/mp4",
            caption = "",
            targetPeers = targetPeers
        )
    }

    private suspend fun sendPreparedLocalMediaFile(
        threadId: String,
        isGroup: Boolean,
        file: File,
        mediaId: String,
        mediaType: String,
        fileName: String,
        mimeType: String,
        caption: String,
        targetPeers: List<PeerDevice>
    ): Boolean {
        val myId = preferences.ensureDeviceIdentity()
        val now = System.currentTimeMillis()
        val msgId = UUID.randomUUID().toString()
        val fileSize = file.length()

        val entity = ChatMessageEntity(
            id = msgId,
            threadId = threadId,
            isGroup = isGroup,
            senderId = myId.uuid,
            senderName = myId.nickname,
            text = caption.trim(),
            mediaId = mediaId,
            mediaType = mediaType,
            mediaLocalPath = file.absolutePath,
            mediaFileName = fileName,
            mediaMimeType = mimeType,
            mediaSizeBytes = fileSize,
            mediaStatus = "READY",
            status = "SENDING",
            isRead = true,
            timestamp = now
        )
        chatDao.upsertMessage(entity)
        storageManager.refreshStats(myId.chatRetentionDays)

        val packet = SignalingMessage(
            type = SignalingType.CHAT_MESSAGE,
            senderId = myId.uuid,
            senderName = myId.nickname,
            senderIp = NetworkUtils.getLocalLanIpAddress(),
            senderPort = signalingEngine.activePort.value,
            groupId = if (isGroup) threadId else null,
            groupName = if (isGroup) chatDao.getGroupById(threadId)?.name else null,
            memberIds = if (isGroup) chatDao.getGroupById(threadId)?.memberIdsCsv?.split(",")?.filter { it.isNotBlank() } else null,
            memberNames = if (isGroup) chatDao.getGroupById(threadId)?.memberNamesCsv?.split(",")?.filter { it.isNotBlank() } else null,
            messageId = msgId,
            chatText = caption.trim(),
            mediaId = mediaId,
            mediaType = mediaType,
            mediaFileName = fileName,
            mediaMimeType = mimeType,
            mediaSizeBytes = fileSize,
            timestamp = now
        )

        var anyDelivered = false
        targetPeers.filter { it.deviceId != myId.uuid }.forEach { peer ->
            if (signalingEngine.sendMessage(peer.ipAddress, peer.port, packet)) {
                anyDelivered = true
            }
        }
        chatDao.upsertMessage(entity.copy(status = if (anyDelivered) "DELIVERED" else "SENT"))
        return true
    }

    suspend fun toggleReaction(
        messageId: String,
        emoji: String,
        targetPeers: List<PeerDevice>
    ) {
        val myId = preferences.ensureDeviceIdentity()
        val msg = chatDao.getMessageById(messageId) ?: return
        val updatedCsv = applyReactionCsv(msg.reactionsCsv, myId.uuid, emoji)
        chatDao.updateReactions(messageId, updatedCsv)

        val packet = SignalingMessage(
            type = SignalingType.CHAT_REACTION,
            senderId = myId.uuid,
            senderName = myId.nickname,
            senderIp = NetworkUtils.getLocalLanIpAddress(),
            senderPort = signalingEngine.activePort.value,
            messageId = messageId,
            reactionEmoji = emoji
        )
        targetPeers.filter { it.deviceId != myId.uuid }.forEach { peer ->
            signalingEngine.sendMessage(peer.ipAddress, peer.port, packet)
        }
    }

    suspend fun removeMediaFromMessage(messageId: String, notifyPeers: List<PeerDevice> = emptyList()) {
        val days = preferences.identityFlow.first().chatRetentionDays
        storageManager.removeMediaFromMessage(messageId, days)
        _feedback.tryEmit(ChatActionFeedback.MediaRemoved(1))
        if (notifyPeers.isNotEmpty()) {
            val myId = preferences.ensureDeviceIdentity()
            val packet = SignalingMessage(
                type = SignalingType.CHAT_MEDIA_REMOVED,
                senderId = myId.uuid,
                senderName = myId.nickname,
                senderIp = NetworkUtils.getLocalLanIpAddress(),
                messageId = messageId
            )
            notifyPeers.filter { it.deviceId != myId.uuid }.forEach { peer ->
                signalingEngine.sendMessage(peer.ipAddress, peer.port, packet)
            }
        }
    }

    suspend fun clearThreadMedia(threadId: String) {
        val days = preferences.identityFlow.first().chatRetentionDays
        storageManager.clearThreadMedia(threadId, days)
        _feedback.tryEmit(ChatActionFeedback.MediaRemoved(1))
    }

    suspend fun clearAllMediaOnly() {
        val days = preferences.identityFlow.first().chatRetentionDays
        storageManager.clearAllMediaOnly(days)
        _feedback.tryEmit(ChatActionFeedback.MediaRemoved(1))
    }

    suspend fun clearAllChats() {
        val days = preferences.identityFlow.first().chatRetentionDays
        storageManager.clearAllChatHistory(days)
    }

    suspend fun deleteGroup(groupId: String) {
        val days = preferences.identityFlow.first().chatRetentionDays
        storageManager.clearThreadMedia(groupId, days)
        chatDao.deleteThreadMessages(groupId)
        chatDao.deleteGroup(groupId)
        storageManager.refreshStats(days)
    }

    suspend fun handleIncomingSignaling(msg: SignalingMessage, remoteIp: String, remotePort: Int) {
        val myId = preferences.identityFlow.first()
        when (msg.type) {
            SignalingType.CHAT_GROUP_SYNC -> {
                val gid = msg.groupId ?: return
                val gName = msg.groupName ?: "Family Group"
                val group = ChatGroupEntity(
                    groupId = gid,
                    name = gName,
                    memberIdsCsv = msg.memberIds.orEmpty().joinToString(","),
                    memberNamesCsv = msg.memberNames.orEmpty().joinToString(","),
                    createdById = msg.senderId,
                    updatedAt = msg.timestamp
                )
                chatDao.upsertGroup(group)
            }

            SignalingType.CHAT_MESSAGE -> {
                val msgId = msg.messageId ?: UUID.randomUUID().toString()
                val isGroup = !msg.groupId.isNullOrBlank()
                val threadId = if (isGroup) msg.groupId!! else msg.senderId

                if (isGroup && chatDao.getGroupById(threadId) == null) {
                    chatDao.upsertGroup(
                        ChatGroupEntity(
                            groupId = threadId,
                            name = msg.groupName ?: "Family Group",
                            memberIdsCsv = (msg.memberIds.orEmpty() + msg.senderId + myId.uuid).distinct().joinToString(","),
                            memberNamesCsv = (msg.memberNames.orEmpty() + msg.senderName + myId.nickname).distinct().joinToString(","),
                            createdById = msg.senderId,
                            updatedAt = msg.timestamp
                        )
                    )
                }

                val mediaType = msg.mediaType ?: "NONE"
                val mediaId = msg.mediaId
                val expectedSize = msg.mediaSizeBytes ?: 0L
                val hasMedia = mediaType != "NONE" && !mediaId.isNullOrBlank()

                val baseEntity = ChatMessageEntity(
                    id = msgId,
                    threadId = threadId,
                    isGroup = isGroup,
                    senderId = msg.senderId,
                    senderName = msg.senderName,
                    text = msg.chatText.orEmpty(),
                    replyToId = msg.replyToId,
                    replyPreview = msg.replyPreview,
                    mediaId = mediaId,
                    mediaType = mediaType,
                    mediaFileName = msg.mediaFileName,
                    mediaMimeType = msg.mediaMimeType,
                    mediaSizeBytes = expectedSize,
                    mediaStatus = if (hasMedia) "DOWNLOADING" else "NONE",
                    status = "DELIVERED",
                    isRead = false,
                    timestamp = msg.timestamp
                )
                chatDao.upsertMessage(baseEntity)

                if (hasMedia && mediaId != null) {
                    val fits = storageManager.ensureSpaceForMedia(expectedSize, myId.chatRetentionDays)
                    if (!fits) {
                        chatDao.upsertMessage(
                            baseEntity.copy(mediaSizeBytes = 0L, mediaStatus = "REMOVED_STORAGE_LIMIT")
                        )
                        _feedback.tryEmit(
                            ChatActionFeedback.StorageLimitBlocked(expectedSize, ChatStorageManager.MAX_STORAGE_BYTES)
                        )
                    } else {
                        val ext = msg.mediaFileName?.substringAfterLast('.', "")?.ifBlank { "bin" } ?: "bin"
                        val destFile = storageManager.createTargetMediaFile(mediaId, ext)
                        val downloaded = signalingEngine.downloadMedia(
                            ip = remoteIp,
                            port = remotePort,
                            mediaId = mediaId,
                            destFile = destFile,
                            maxBytes = ChatStorageManager.MAX_SINGLE_MEDIA_BYTES
                        )
                        if (downloaded && destFile.exists()) {
                            chatDao.upsertMessage(
                                baseEntity.copy(
                                    mediaLocalPath = destFile.absolutePath,
                                    mediaSizeBytes = destFile.length(),
                                    mediaStatus = "READY"
                                )
                            )
                        } else {
                            chatDao.upsertMessage(
                                baseEntity.copy(mediaSizeBytes = 0L, mediaStatus = "FAILED")
                            )
                        }
                    }
                }
                storageManager.pruneExpiredAndEnforceCap(myId.chatRetentionDays)
            }

            SignalingType.CHAT_REACTION -> {
                val msgId = msg.messageId ?: return
                val emoji = msg.reactionEmoji ?: return
                val existing = chatDao.getMessageById(msgId) ?: return
                val updated = applyReactionCsv(existing.reactionsCsv, msg.senderId, emoji)
                chatDao.updateReactions(msgId, updated)
            }

            SignalingType.CHAT_MEDIA_REMOVED -> {
                val msgId = msg.messageId ?: return
                storageManager.removeMediaFromMessage(msgId, myId.chatRetentionDays)
            }
        }
    }

    suspend fun logCall(entry: CallLogEntity) {
        callLogDao.insertCallLog(entry)
    }

    suspend fun clearCallLogs() {
        callLogDao.clearAll()
    }

    private fun applyReactionCsv(csv: String, actorId: String, emoji: String): String {
        val map = linkedMapOf<String, String>()
        csv.split(",").filter { it.contains(":") }.forEach { pair ->
            val idx = pair.indexOf(":")
            if (idx > 0) {
                map[pair.substring(0, idx)] = pair.substring(idx + 1)
            }
        }
        if (map[actorId] == emoji) {
            map.remove(actorId)
        } else {
            map[actorId] = emoji
        }
        return map.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }
}
