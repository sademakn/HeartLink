package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class ChatStorageStats(
    val usedBytes: Long = 0L,
    val mediaBytes: Long = 0L,
    val dbBytes: Long = 0L,
    val capBytes: Long = ChatStorageManager.MAX_STORAGE_BYTES,
    val messageCount: Int = 0,
    val mediaCount: Int = 0,
    val retentionDays: Int = ChatStorageManager.DEFAULT_RETENTION_DAYS,
    val oldestMessageTimestamp: Long? = null,
    val lastPurgeRemovedCount: Int = 0
) {
    val usageFraction: Float
        get() = if (capBytes <= 0L) 0f else (usedBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)

    val remainingBytes: Long
        get() = (capBytes - usedBytes).coerceAtLeast(0L)
}

/**
 * Enforces HearthLink's offline-first local storage guardrails:
 * 1. Chat history auto-expires after 30 days (1 month max).
 * 2. Hard storage cap of 2 GB (2,147,483,648 bytes) across chat media and local DB.
 * 3. Media is always removable per-message, per-thread, or globally without losing text context.
 */
class ChatStorageManager(
    private val context: Context?,
    private val chatDao: ChatDao,
    private val callLogDao: CallLogDao,
    private val mediaRootDir: File = File(requireNotNull(context).filesDir, "chat_media"),
    private val dbFileOverride: File? = null,
    private val capBytes: Long = MAX_STORAGE_BYTES
) {
    companion object {
        const val DEFAULT_RETENTION_DAYS = 30
        const val MAX_RETENTION_DAYS = 30
        const val MAX_STORAGE_BYTES: Long = 2L * 1024L * 1024L * 1024L // 2.00 GB hard internal cache limit
        const val MAX_SINGLE_MEDIA_BYTES: Long = 256L * 1024L * 1024L // 256 MB auto-cache safety limit
        const val AUTO_CACHE_MEDIA_THRESHOLD_BYTES: Long = 64L * 1024L * 1024L // Files <= 64 MB auto-cache in chat_media/; larger stream directly
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }

    private val mutex = Mutex()

    private val _stats = MutableStateFlow(ChatStorageStats(capBytes = capBytes))
    val stats: StateFlow<ChatStorageStats> = _stats.asStateFlow()

    init {
        if (!mediaRootDir.exists()) {
            mediaRootDir.mkdirs()
        }
    }

    fun getMediaDirectory(): File {
        if (!mediaRootDir.exists()) mediaRootDir.mkdirs()
        return mediaRootDir
    }

    fun resolveMediaFile(mediaId: String): File? {
        val safeId = mediaId.replace(Regex("[^a-zA-Z0-9._-]"), "")
        if (safeId.isBlank()) return null
        val dir = getMediaDirectory()
        val match = dir.listFiles()?.firstOrNull { file ->
            file.isFile && (file.name == safeId || file.name.startsWith("${safeId}_"))
        }
        return match
    }

    fun createTargetMediaFile(mediaId: String, extension: String): File {
        val safeId = mediaId.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "media" }
        val safeExt = extension.replace(Regex("[^a-zA-Z0-9]"), "").lowercase().take(8)
        val suffix = if (safeExt.isNotEmpty()) ".$safeExt" else ".bin"
        return File(getMediaDirectory(), "${safeId}_file$suffix")
    }

    suspend fun refreshStats(retentionDays: Int = DEFAULT_RETENTION_DAYS): ChatStorageStats = mutex.withLock {
        refreshStatsLocked(retentionDays)
    }

    /**
     * Purges messages older than [retentionDays] (max 30 days) and trims oldest removable media
     * (and oldest messages if DB alone exceeds cap) until total usage <= [capBytes] (2 GB).
     */
    suspend fun pruneExpiredAndEnforceCap(
        retentionDays: Int = DEFAULT_RETENTION_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ): ChatStorageStats = mutex.withLock {
        val safeDays = retentionDays.coerceIn(1, MAX_RETENTION_DAYS)
        val cutoffMs = nowMs - safeDays * DAY_MS

        // 1. Auto-clear messages & attached media older than retention window (default 1 month / 30 days)
        val expiredMessages = chatDao.getMessagesOlderThan(cutoffMs)
        var purgedCount = 0
        if (expiredMessages.isNotEmpty()) {
            expiredMessages.forEach { msg ->
                deleteIfInternalFile(msg.mediaLocalPath)
            }
            purgedCount = chatDao.deleteMessagesOlderThan(cutoffMs)
        }
        runCatching { callLogDao.deleteLogsOlderThan(cutoffMs) }

        // 2. Enforce 2 GB hard storage ceiling by evicting oldest removable internal media first
        var totalUsed = computeUsedBytesLocked()
        if (totalUsed > capBytes) {
            val mediaMessages = chatDao.getMessagesWithMediaOldestFirst()
            for (msg in mediaMessages) {
                if (totalUsed <= capBytes) break
                val path = msg.mediaLocalPath
                if (isInternalMediaPath(path)) {
                    deleteIfInternalFile(path)
                    chatDao.markMediaRemoved(msg.id, "REMOVED_STORAGE_LIMIT")
                    purgedCount++
                    totalUsed = computeUsedBytesLocked()
                }
            }
        }

        // 3. Remove any stray files in media directory that exceed the cap
        if (totalUsed > capBytes) {
            val strayFiles = getMediaDirectory().listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.lastModified() }
                .orEmpty()
            for (f in strayFiles) {
                if (totalUsed <= capBytes) break
                runCatching { f.delete() }
                totalUsed = computeUsedBytesLocked()
            }
        }

        // 4. Last resort if DB rows alone exceed capBytes: delete oldest messages in batches
        while (computeUsedBytesLocked() > capBytes) {
            val oldest = chatDao.getOldestMessages(100)
            if (oldest.isEmpty()) break
            chatDao.deleteMessagesByIds(oldest.map { it.id })
            purgedCount += oldest.size
        }

        refreshStatsLocked(safeDays, purgedCount)
    }

    /**
     * Checks whether [incomingBytes] fits within the 2 GB hard storage cap.
     * Attempts auto-pruning expired / oldest removable media first if needed.
     */
    suspend fun ensureSpaceForMedia(
        incomingBytes: Long,
        retentionDays: Int = DEFAULT_RETENTION_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = mutex.withLock {
        if (incomingBytes <= 0L) return@withLock true
        if (incomingBytes > MAX_SINGLE_MEDIA_BYTES || incomingBytes > capBytes) {
            return@withLock false
        }
        val safeDays = retentionDays.coerceIn(1, MAX_RETENTION_DAYS)
        val cutoffMs = nowMs - safeDays * DAY_MS

        // Prune expired first
        val expired = chatDao.getMessagesOlderThan(cutoffMs)
        if (expired.isNotEmpty()) {
            expired.forEach { msg ->
                deleteIfInternalFile(msg.mediaLocalPath)
            }
            chatDao.deleteMessagesOlderThan(cutoffMs)
        }

        // Evict oldest removable media until (used + incomingBytes) <= capBytes
        var totalUsed = computeUsedBytesLocked()
        if (totalUsed + incomingBytes > capBytes) {
            val candidates = chatDao.getMessagesWithMediaOldestFirst()
            for (msg in candidates) {
                if (totalUsed + incomingBytes <= capBytes) break
                if (isInternalMediaPath(msg.mediaLocalPath)) {
                    deleteIfInternalFile(msg.mediaLocalPath)
                    chatDao.markMediaRemoved(msg.id, "REMOVED_STORAGE_LIMIT")
                    totalUsed = computeUsedBytesLocked()
                }
            }
        }

        val fits = (computeUsedBytesLocked() + incomingBytes) <= capBytes
        refreshStatsLocked(safeDays)
        fits
    }

    suspend fun removeMediaFromMessage(messageId: String, retentionDays: Int = DEFAULT_RETENTION_DAYS) = mutex.withLock {
        val msg = chatDao.getMessageById(messageId)
        deleteIfInternalFile(msg?.mediaLocalPath)
        chatDao.markMediaRemoved(messageId, "REMOVED_BY_USER")
        refreshStatsLocked(retentionDays)
    }

    suspend fun clearThreadMedia(threadId: String, retentionDays: Int = DEFAULT_RETENTION_DAYS) = mutex.withLock {
        val candidates = chatDao.getMessagesWithMediaOldestFirst().filter { it.threadId == threadId }
        candidates.forEach { msg ->
            deleteIfInternalFile(msg.mediaLocalPath)
        }
        chatDao.markThreadMediaRemoved(threadId, "REMOVED_BY_USER")
        refreshStatsLocked(retentionDays)
    }

    suspend fun clearAllMediaOnly(retentionDays: Int = DEFAULT_RETENTION_DAYS) = mutex.withLock {
        getMediaDirectory().listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
        chatDao.markAllMediaRemoved("REMOVED_BY_USER")
        refreshStatsLocked(retentionDays)
    }

    suspend fun clearAllChatHistory(retentionDays: Int = DEFAULT_RETENTION_DAYS) = mutex.withLock {
        getMediaDirectory().listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
        chatDao.clearAllMessages()
        refreshStatsLocked(retentionDays)
    }

    private suspend fun refreshStatsLocked(
        retentionDays: Int,
        lastPurged: Int = _stats.value.lastPurgeRemovedCount
    ): ChatStorageStats {
        val mediaBytes = computeMediaDirBytes()
        val dbBytes = computeDbBytes()
        val total = mediaBytes + dbBytes
        val msgCount = chatDao.countMessages()
        val mediaCount = chatDao.countActiveMedia()
        val oldestTs = chatDao.oldestMessageTimestamp()
        val next = ChatStorageStats(
            usedBytes = total,
            mediaBytes = mediaBytes,
            dbBytes = dbBytes,
            capBytes = capBytes,
            messageCount = msgCount,
            mediaCount = mediaCount,
            retentionDays = retentionDays.coerceIn(1, MAX_RETENTION_DAYS),
            oldestMessageTimestamp = oldestTs,
            lastPurgeRemovedCount = lastPurged
        )
        _stats.value = next
        return next
    }

    private fun computeUsedBytesLocked(): Long = computeMediaDirBytes() + computeDbBytes()

    private fun computeMediaDirBytes(): Long {
        val files = getMediaDirectory().listFiles() ?: return 0L
        var sum = 0L
        for (f in files) {
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    private fun computeDbBytes(): Long {
        val dbFile = dbFileOverride ?: requireNotNull(context).getDatabasePath("hearthlink_lan.db")
        var sum = if (dbFile.exists()) dbFile.length() else 0L
        val walFile = File(dbFile.parentFile, "${dbFile.name}-wal")
        if (walFile.exists()) sum += walFile.length()
        val shmFile = File(dbFile.parentFile, "${dbFile.name}-shm")
        if (shmFile.exists()) sum += shmFile.length()
        return sum
    }

    private fun isInternalMediaPath(path: String?): Boolean {
        return !path.isNullOrBlank() && !path.startsWith("content://")
    }

    private fun deleteIfInternalFile(path: String?) {
        if (isInternalMediaPath(path) && path != null) {
            runCatching { File(path).delete() }
        }
    }
}
