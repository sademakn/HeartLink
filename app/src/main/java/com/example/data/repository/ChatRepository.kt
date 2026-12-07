package com.example.data.repository

import android.content.Context
import android.content.Intent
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
import com.example.data.local.MediaExportHelper
import com.example.data.local.PreferencesRepository
import com.example.network.discovery.NetworkUtils
import com.example.network.signaling.SignalingEngine
import com.example.network.transfer.LanTransferEngine
import com.example.network.transfer.TransferProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed class ChatActionFeedback {
    data class StorageLimitBlocked(val requestedBytes: Long, val capBytes: Long) : ChatActionFeedback()
    data class MediaRemoved(val count: Int) : ChatActionFeedback()
    data class RetentionCleaned(val removedCount: Int) : ChatActionFeedback()
    data class MediaSavedToGallery(val fileName: String) : ChatActionFeedback()
    data class MediaSavedToFiles(val fileName: String) : ChatActionFeedback()
    data object MediaSaveFailed : ChatActionFeedback()
    data object OpenMediaFailed : ChatActionFeedback()
}

class ChatRepository(
    private val context: Context,
    private val chatDao: ChatDao,
    private val callLogDao: CallLogDao,
    val storageManager: ChatStorageManager,
    private val preferences: PreferencesRepository,
    private val signalingEngine: SignalingEngine,
    val lanTransferEngine: LanTransferEngine? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val groups: Flow<List<ChatGroupEntity>> = chatDao.observeGroups()
    val allMessages: Flow<List<ChatMessageEntity>> = chatDao.observeAllMessages()
    val recentCallLogs: Flow<List<CallLogEntity>> = callLogDao.observeRecentCalls()
    val storageStats: StateFlow<ChatStorageStats> = storageManager.stats
    val transferProgress: StateFlow<Map<String, TransferProgress>> =
        lanTransferEngine?.progressMap ?: MutableStateFlow<Map<String, TransferProgress>>(emptyMap()).asStateFlow()

    private val _feedback = MutableSharedFlow<ChatActionFeedback>(extraBufferCapacity = 16)
    val feedback: SharedFlow<ChatActionFeedback> = _feedback.asSharedFlow()

    private val pendingReadAcks = ConcurrentHashMap<String, MutableSet<String>>()

    init {
        signalingEngine.mediaFileProvider = { mediaId ->
            storageManager.resolveMediaFile(mediaId)
        }
        lanTransferEngine?.fallbackFileProvider = { mediaId ->
            storageManager.resolveMediaFile(mediaId)
        }
        scope.launch {
            val id = preferences.identityFlow.first()
            storageManager.pruneExpiredAndEnforceCap(id.chatRetentionDays)
            // Re-register any active content:// large-file sources across app restarts
            chatDao.getMessagesWithMediaOldestFirst().forEach { msg ->
                val mid = msg.mediaId
                val path = msg.mediaLocalPath
                if (!mid.isNullOrBlank() && !path.isNullOrBlank() && msg.mediaSizeBytes > 0L) {
                    if (path.startsWith("content://")) {
                        lanTransferEngine?.registerUriSource(mid, Uri.parse(path), msg.mediaSizeBytes)
                    } else {
                        val f = File(path)
                        if (f.exists()) lanTransferEngine?.registerFileSource(mid, f)
                    }
                }
            }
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

    suspend fun markThreadRead(threadId: String, onlinePeers: List<PeerDevice> = emptyList()) {
        val myId = preferences.identityFlow.first()
        val unreadIncoming = if (myId.uuid.isNotBlank()) {
            chatDao.getUnreadIncomingMessages(threadId, myId.uuid)
        } else {
            emptyList()
        }
        chatDao.markThreadRead(threadId)
        if (unreadIncoming.isEmpty() || myId.uuid.isBlank()) return

        val myIp = NetworkUtils.getLocalLanIpAddress()
        val myPort = signalingEngine.activePort.value
        val bySender = unreadIncoming.groupBy { it.senderId }
        bySender.forEach { (senderId, msgs) ->
            val msgIds = msgs.map { it.id }
            val maxTs = msgs.maxOf { it.timestamp }
            val isGroup = msgs.firstOrNull()?.isGroup == true
            val peer = onlinePeers.firstOrNull { it.deviceId == senderId && it.isOnline }
            val ack = SignalingMessage(
                type = SignalingType.CHAT_READ,
                senderId = myId.uuid,
                senderName = myId.nickname,
                senderIp = myIp,
                senderPort = myPort,
                groupId = if (isGroup) threadId else null,
                messageIds = msgIds,
                readUpToTimestamp = maxTs
            )
            val sent = peer != null && signalingEngine.sendMessage(peer.ipAddress, peer.port, ack)
            if (!sent) {
                val bucket = pendingReadAcks.computeIfAbsent(senderId) {
                    Collections.synchronizedSet(HashSet())
                }
                bucket.addAll(msgIds)
            }
        }
    }

    suspend fun syncPendingReceiptsAndMessagesForPeer(peer: PeerDevice) {
        if (!peer.isOnline) return
        val myId = preferences.identityFlow.first()
        if (myId.uuid.isBlank()) return
        val myIp = NetworkUtils.getLocalLanIpAddress()
        val myPort = signalingEngine.activePort.value

        // 1. Flush any pending CHAT_READ ACKs queued while peer was offline
        val queuedReads = pendingReadAcks.remove(peer.deviceId)?.toList().orEmpty()
        if (queuedReads.isNotEmpty()) {
            val ok = signalingEngine.sendMessage(
                peer.ipAddress,
                peer.port,
                SignalingMessage(
                    type = SignalingType.CHAT_READ,
                    senderId = myId.uuid,
                    senderName = myId.nickname,
                    senderIp = myIp,
                    senderPort = myPort,
                    messageIds = queuedReads
                )
            )
            if (!ok) {
                pendingReadAcks.computeIfAbsent(peer.deviceId) {
                    Collections.synchronizedSet(HashSet())
                }.addAll(queuedReads)
            }
        }

        // 2. Retry any outgoing messages stuck at SENT (1 grey tick) when this peer is recipient or group member
        val pendingMsgs = chatDao.getPendingOutgoingMessages(myId.uuid)
        for (msg in pendingMsgs) {
            val isRecipient = if (!msg.isGroup) {
                msg.threadId == peer.deviceId
            } else {
                val group = chatDao.getGroupById(msg.threadId)
                group?.memberIdsCsv?.split(",")?.contains(peer.deviceId) == true
            }
            if (!isRecipient) continue

            val packet = SignalingMessage(
                type = SignalingType.CHAT_MESSAGE,
                senderId = myId.uuid,
                senderName = myId.nickname,
                senderIp = myIp,
                senderPort = myPort,
                senderTransferPort = lanTransferEngine?.activePort?.value,
                groupId = if (msg.isGroup) msg.threadId else null,
                groupName = if (msg.isGroup) chatDao.getGroupById(msg.threadId)?.name else null,
                memberIds = if (msg.isGroup) chatDao.getGroupById(msg.threadId)?.memberIdsCsv?.split(",")?.filter { it.isNotBlank() } else null,
                memberNames = if (msg.isGroup) chatDao.getGroupById(msg.threadId)?.memberNamesCsv?.split(",")?.filter { it.isNotBlank() } else null,
                messageId = msg.id,
                chatText = msg.text,
                replyToId = msg.replyToId,
                replyPreview = msg.replyPreview,
                mediaId = msg.mediaId,
                mediaType = msg.mediaType,
                mediaFileName = msg.mediaFileName,
                mediaMimeType = msg.mediaMimeType,
                mediaSizeBytes = if (msg.mediaType != "NONE") msg.mediaSizeBytes else null,
                timestamp = msg.timestamp
            )
            if (signalingEngine.sendMessage(peer.ipAddress, peer.port, packet)) {
                chatDao.markMessagesDelivered(listOf(msg.id))
            }
        }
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
        val declaredSize = queryUriSizeBytes(uri)

        // Large files (> 64 MB, including 10 GB+ movies) stream directly zero-copy from the user's URI!
        if (declaredSize > ChatStorageManager.AUTO_CACHE_MEDIA_THRESHOLD_BYTES) {
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            lanTransferEngine?.registerUriSource(mediaId, uri, declaredSize)
            return dispatchMediaMessageEntity(
                myId = myId,
                threadId = threadId,
                isGroup = isGroup,
                mediaId = mediaId,
                mediaType = mediaType,
                localPathOrUri = uri.toString(),
                fileName = resolvedName,
                mimeType = mime,
                fileSize = declaredSize,
                caption = caption,
                targetPeers = targetPeers
            )
        }

        val destFile = storageManager.createTargetMediaFile(mediaId, ext)
        val copiedOk = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } != null
        }.getOrDefault(false)

        if (!copiedOk || !destFile.exists() || destFile.length() <= 0L) {
            runCatching { destFile.delete() }
            return false
        }

        val fileSize = destFile.length()
        if (fileSize > ChatStorageManager.AUTO_CACHE_MEDIA_THRESHOLD_BYTES) {
            // Unknown initial size turned out > 64 MB; discard internal copy & stream zero-copy from URI
            runCatching { destFile.delete() }
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            lanTransferEngine?.registerUriSource(mediaId, uri, fileSize)
            return dispatchMediaMessageEntity(
                myId = myId,
                threadId = threadId,
                isGroup = isGroup,
                mediaId = mediaId,
                mediaType = mediaType,
                localPathOrUri = uri.toString(),
                fileName = resolvedName,
                mimeType = mime,
                fileSize = fileSize,
                caption = caption,
                targetPeers = targetPeers
            )
        }

        val hasSpace = storageManager.ensureSpaceForMedia(fileSize, myId.chatRetentionDays)
        if (!hasSpace) {
            runCatching { destFile.delete() }
            _feedback.tryEmit(
                ChatActionFeedback.StorageLimitBlocked(fileSize, ChatStorageManager.MAX_STORAGE_BYTES)
            )
            return false
        }

        lanTransferEngine?.registerFileSource(mediaId, destFile)
        return dispatchMediaMessageEntity(
            myId = myId,
            threadId = threadId,
            isGroup = isGroup,
            mediaId = mediaId,
            mediaType = mediaType,
            localPathOrUri = destFile.absolutePath,
            fileName = resolvedName,
            mimeType = mime,
            fileSize = fileSize,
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

        lanTransferEngine?.registerFileSource(mediaId, destFile)
        return dispatchMediaMessageEntity(
            myId = myId,
            threadId = threadId,
            isGroup = isGroup,
            mediaId = mediaId,
            mediaType = "AUDIO",
            localPathOrUri = destFile.absolutePath,
            fileName = "voice_note_${System.currentTimeMillis()}.m4a",
            mimeType = "audio/mp4",
            fileSize = destFile.length(),
            caption = "",
            targetPeers = targetPeers
        )
    }

    private suspend fun dispatchMediaMessageEntity(
        myId: com.example.data.local.DeviceIdentity,
        threadId: String,
        isGroup: Boolean,
        mediaId: String,
        mediaType: String,
        localPathOrUri: String,
        fileName: String,
        mimeType: String,
        fileSize: Long,
        caption: String,
        targetPeers: List<PeerDevice>
    ): Boolean {
        val now = System.currentTimeMillis()
        val msgId = UUID.randomUUID().toString()

        val entity = ChatMessageEntity(
            id = msgId,
            threadId = threadId,
            isGroup = isGroup,
            senderId = myId.uuid,
            senderName = myId.nickname,
            text = caption.trim(),
            mediaId = mediaId,
            mediaType = mediaType,
            mediaLocalPath = localPathOrUri,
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
            senderTransferPort = lanTransferEngine?.activePort?.value,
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

    suspend fun downloadRemoteMediaToDownloads(
        messageId: String,
        onlinePeers: List<PeerDevice> = emptyList()
    ): Boolean {
        val msg = chatDao.getMessageById(messageId) ?: return false
        val mediaId = msg.mediaId ?: return false
        val engine = lanTransferEngine ?: return false
        val resolvedPeer = onlinePeers.firstOrNull { it.deviceId == msg.senderId && it.isOnline }
        val host = resolvedPeer?.ipAddress ?: msg.remoteHost ?: return false
        val port = msg.remoteTransferPort.takeIf { it > 0 } ?: return false

        val fileName = msg.mediaFileName ?: "hearthlink_${System.currentTimeMillis()}"
        val mime = msg.mediaMimeType ?: "application/octet-stream"
        val target = MediaExportHelper.createMediaStoreStreamTarget(
            context = context,
            fileName = fileName,
            mimeType = mime,
            mediaType = msg.mediaType
        ) ?: run {
            _feedback.tryEmit(ChatActionFeedback.MediaSaveFailed)
            return false
        }

        chatDao.upsertMessage(msg.copy(mediaStatus = "DOWNLOADING"))
        val ok = engine.downloadParallel(
            messageId = messageId,
            host = host,
            port = port,
            mediaId = mediaId,
            totalBytes = msg.mediaSizeBytes,
            openOutputStream = target.openOutputStream
        )
        target.finalizeTarget(ok)

        if (ok) {
            chatDao.upsertMessage(
                msg.copy(
                    mediaLocalPath = target.uri.toString(),
                    mediaStatus = "READY"
                )
            )
            if (msg.mediaType == "IMAGE" || msg.mediaType == "VIDEO") {
                _feedback.tryEmit(ChatActionFeedback.MediaSavedToGallery(fileName))
            } else {
                _feedback.tryEmit(ChatActionFeedback.MediaSavedToFiles(fileName))
            }
        } else {
            chatDao.upsertMessage(msg.copy(mediaStatus = "AVAILABLE_REMOTE"))
            _feedback.tryEmit(ChatActionFeedback.MediaSaveFailed)
        }
        return ok
    }

    suspend fun downloadRemoteMediaToUri(
        messageId: String,
        destUri: Uri,
        onlinePeers: List<PeerDevice> = emptyList()
    ): Boolean {
        val msg = chatDao.getMessageById(messageId) ?: return false
        val mediaId = msg.mediaId ?: return false
        val engine = lanTransferEngine ?: return false
        val resolvedPeer = onlinePeers.firstOrNull { it.deviceId == msg.senderId && it.isOnline }
        val host = resolvedPeer?.ipAddress ?: msg.remoteHost ?: return false
        val port = msg.remoteTransferPort.takeIf { it > 0 } ?: return false

        chatDao.upsertMessage(msg.copy(mediaStatus = "DOWNLOADING"))
        val ok = engine.downloadParallel(
            messageId = messageId,
            host = host,
            port = port,
            mediaId = mediaId,
            totalBytes = msg.mediaSizeBytes,
            openOutputStream = {
                context.contentResolver.openOutputStream(destUri)
                    ?: error("Unable to open destination URI")
            }
        )
        if (ok) {
            chatDao.upsertMessage(
                msg.copy(
                    mediaLocalPath = destUri.toString(),
                    mediaStatus = "READY"
                )
            )
            _feedback.tryEmit(ChatActionFeedback.MediaSavedToFiles(msg.mediaFileName ?: "file"))
        } else {
            chatDao.upsertMessage(msg.copy(mediaStatus = "AVAILABLE_REMOTE"))
            _feedback.tryEmit(ChatActionFeedback.MediaSaveFailed)
        }
        return ok
    }

    fun cancelMediaDownload(messageId: String) {
        lanTransferEngine?.cancelTransfer(messageId)
        scope.launch {
            val existing = chatDao.getMessageById(messageId) ?: return@launch
            if (existing.mediaStatus == "DOWNLOADING") {
                chatDao.upsertMessage(existing.copy(mediaStatus = "AVAILABLE_REMOTE"))
            }
        }
    }

    suspend fun saveMessageMediaToGallery(messageId: String): Boolean {
        val msg = chatDao.getMessageById(messageId) ?: return false
        val path = msg.mediaLocalPath ?: return false
        val fileName = msg.mediaFileName ?: "hearthlink_${System.currentTimeMillis()}"
        val mime = msg.mediaMimeType ?: "application/octet-stream"
        val result = MediaExportHelper.saveToGallery(
            context = context,
            sourcePathOrUri = path,
            fileName = fileName,
            mimeType = mime,
            mediaType = msg.mediaType
        )
        if (result.isSuccess) {
            _feedback.tryEmit(ChatActionFeedback.MediaSavedToGallery(fileName))
            return true
        }
        _feedback.tryEmit(ChatActionFeedback.MediaSaveFailed)
        return false
    }

    suspend fun saveMessageMediaToSafUri(messageId: String, destUri: Uri): Boolean {
        val msg = chatDao.getMessageById(messageId) ?: return false
        val path = msg.mediaLocalPath ?: return false
        val fileName = msg.mediaFileName ?: "attachment"
        val result = MediaExportHelper.exportToSafUri(
            context = context,
            sourcePathOrUri = path,
            destUri = destUri
        )
        if (result.isSuccess) {
            _feedback.tryEmit(ChatActionFeedback.MediaSavedToFiles(fileName))
            return true
        }
        _feedback.tryEmit(ChatActionFeedback.MediaSaveFailed)
        return false
    }

    fun emitOpenMediaFailed() {
        _feedback.tryEmit(ChatActionFeedback.OpenMediaFailed)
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
        val existing = chatDao.getMessageById(messageId)
        existing?.mediaId?.let { lanTransferEngine?.unregisterSource(it) }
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

                // Immediately confirm arrival on peer's phone (Telegram double grey ticks)
                if (myId.uuid.isNotBlank()) {
                    signalingEngine.sendMessage(
                        targetIp = remoteIp,
                        targetPort = remotePort,
                        message = SignalingMessage(
                            type = SignalingType.CHAT_DELIVERED,
                            senderId = myId.uuid,
                            senderName = myId.nickname,
                            senderIp = NetworkUtils.getLocalLanIpAddress(),
                            senderPort = signalingEngine.activePort.value,
                            groupId = if (isGroup) threadId else null,
                            messageIds = listOf(msgId)
                        )
                    )
                }

                val mediaType = msg.mediaType ?: "NONE"
                val mediaId = msg.mediaId
                val expectedSize = msg.mediaSizeBytes ?: 0L
                val transferPort = msg.senderTransferPort ?: 0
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
                    remoteHost = if (hasMedia) remoteIp else null,
                    remoteTransferPort = transferPort,
                    status = "DELIVERED",
                    isRead = false,
                    timestamp = msg.timestamp
                )
                chatDao.upsertMessage(baseEntity)

                if (hasMedia && mediaId != null) {
                    scope.launch(Dispatchers.IO) {
                        val fits = storageManager.ensureSpaceForMedia(expectedSize, myId.chatRetentionDays)
                        if (!fits) {
                            chatDao.upsertMessage(
                                baseEntity.copy(mediaSizeBytes = 0L, mediaStatus = "REMOVED_STORAGE_LIMIT")
                            )
                            _feedback.tryEmit(
                                ChatActionFeedback.StorageLimitBlocked(expectedSize, ChatStorageManager.MAX_STORAGE_BYTES)
                            )
                            storageManager.pruneExpiredAndEnforceCap(myId.chatRetentionDays)
                            return@launch
                        }

                        val ext = msg.mediaFileName?.substringAfterLast('.', "")?.ifBlank { "bin" } ?: "bin"
                        val destFile = storageManager.createTargetMediaFile(mediaId, ext)

                        var downloaded = false
                        if (transferPort > 0 && expectedSize > 0L && lanTransferEngine != null) {
                            downloaded = lanTransferEngine.downloadParallel(
                                messageId = msgId,
                                host = remoteIp,
                                port = transferPort,
                                mediaId = mediaId,
                                totalBytes = expectedSize,
                                openOutputStream = { destFile.outputStream() }
                            )
                            if (!downloaded) {
                                // Brief retry handles transient socket readiness on sender
                                val stillDownloading = chatDao.getMessageById(msgId)?.mediaStatus == "DOWNLOADING"
                                if (stillDownloading) {
                                    delay(600L)
                                    downloaded = lanTransferEngine.downloadParallel(
                                        messageId = msgId,
                                        host = remoteIp,
                                        port = transferPort,
                                        mediaId = mediaId,
                                        totalBytes = expectedSize,
                                        openOutputStream = { destFile.outputStream() }
                                    )
                                }
                            }
                        }

                        if (!downloaded && expectedSize <= ChatStorageManager.MAX_SINGLE_MEDIA_BYTES) {
                            val stillDownloading = chatDao.getMessageById(msgId)?.mediaStatus == "DOWNLOADING"
                            if (stillDownloading) {
                                downloaded = signalingEngine.downloadMedia(
                                    ip = remoteIp,
                                    port = remotePort,
                                    mediaId = mediaId,
                                    destFile = destFile,
                                    maxBytes = ChatStorageManager.MAX_SINGLE_MEDIA_BYTES
                                )
                            }
                        }

                        if (downloaded && destFile.exists() && destFile.length() > 0L) {
                            lanTransferEngine?.registerFileSource(mediaId, destFile)
                            chatDao.upsertMessage(
                                baseEntity.copy(
                                    mediaLocalPath = destFile.absolutePath,
                                    mediaSizeBytes = destFile.length(),
                                    mediaStatus = "READY"
                                )
                            )
                        } else {
                            runCatching { destFile.delete() }
                            val current = chatDao.getMessageById(msgId)
                            if (current?.mediaStatus == "DOWNLOADING") {
                                chatDao.upsertMessage(
                                    baseEntity.copy(
                                        mediaStatus = if (transferPort > 0) "AVAILABLE_REMOTE" else "FAILED"
                                    )
                                )
                            }
                        }
                        storageManager.pruneExpiredAndEnforceCap(myId.chatRetentionDays)
                    }
                } else {
                    storageManager.pruneExpiredAndEnforceCap(myId.chatRetentionDays)
                }
            }

            SignalingType.CHAT_DELIVERED -> {
                val ids = msg.messageIds.orEmpty().ifEmpty {
                    listOfNotNull(msg.messageId)
                }
                if (ids.isNotEmpty()) {
                    chatDao.markMessagesDelivered(ids)
                }
            }

            SignalingType.CHAT_READ -> {
                if (myId.uuid.isBlank()) return
                val ids = msg.messageIds.orEmpty().ifEmpty {
                    listOfNotNull(msg.messageId)
                }
                if (ids.isNotEmpty()) {
                    chatDao.markMessagesReadByIds(ids, myId.uuid)
                }
                val upTo = msg.readUpToTimestamp
                if (upTo != null && upTo > 0L) {
                    val threadId = msg.groupId ?: msg.senderId
                    chatDao.markMessagesReadUpTo(threadId, myId.uuid, upTo)
                }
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

    private fun queryUriSizeBytes(uri: Uri): Long {
        val fromCursor = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
        if (fromCursor > 0L) return fromCursor

        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0L) afd.length else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }
}
