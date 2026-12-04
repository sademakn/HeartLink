package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.core.model.ChatGroupEntity
import com.example.core.model.ChatMessageEntity
import com.example.core.model.PeerDevice
import com.example.ui.i18n.LocalAppStrings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatThreadScreen(
    thread: ActiveChatThreadSelection,
    myDeviceId: String,
    messages: List<ChatMessageEntity>,
    group: ChatGroupEntity?,
    peers: List<PeerDevice>,
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    onSendText: (text: String, targets: List<PeerDevice>, replyToId: String?, replyPreview: String?) -> Unit,
    onSendMediaUri: (uri: Uri, caption: String, targets: List<PeerDevice>) -> Unit,
    onSendVoiceNote: (audioFile: File, targets: List<PeerDevice>) -> Unit,
    onToggleReaction: (messageId: String, emoji: String, targets: List<PeerDevice>) -> Unit,
    onRemoveMessageMedia: (messageId: String, targets: List<PeerDevice>) -> Unit,
    onClearThreadMedia: () -> Unit,
    onDeleteGroup: () -> Unit,
    onStartVideoCall: (targets: List<PeerDevice>) -> Unit,
    onStartVoiceCall: (targets: List<PeerDevice>) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val listState = rememberLazyListState()

    BackHandler(onBack = onBack)

    val targetPeers = remember(thread, group, peers, myDeviceId) {
        if (thread.isGroup) {
            val memberIds = group?.memberIdsCsv?.split(",")?.toSet().orEmpty()
            peers.filter { it.deviceId != myDeviceId && (memberIds.isEmpty() || memberIds.contains(it.deviceId)) }
        } else {
            peers.filter { it.deviceId == thread.threadId }
        }
    }

    var messageDraft by remember(thread.threadId) { mutableStateOf("") }
    var replyTarget by remember(thread.threadId) { mutableStateOf<ChatMessageEntity?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var activeActionMessageId by remember { mutableStateOf<String?>(null) }

    // Voice note recorder + playback state
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(thread.threadId, messages.size) {
        onMarkRead()
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
        }
    }

    // Zero-permission Photo & Video Picker (Google Play Policy compliant)
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onSendMediaUri(uri, messageDraft.trim(), targetPeers)
            messageDraft = ""
        }
    }

    val startVoiceRecording: () -> Unit = {
        val outFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        @Suppress("DEPRECATION")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
        val ok = runCatching {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(64_000)
            rec.setAudioSamplingRate(24_000)
            rec.setOutputFile(outFile.absolutePath)
            rec.prepare()
            rec.start()
            true
        }.getOrDefault(false)
        if (ok) {
            recorder = rec
            recordingFile = outFile
            isRecording = true
        } else {
            runCatching { rec.release() }
            runCatching { outFile.delete() }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecording()
    }

    val stopAndSendVoice: () -> Unit = {
        val rec = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        isRecording = false
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        if (file != null && file.exists() && file.length() > 500L) {
            onSendVoiceNote(file, targetPeers)
        } else {
            runCatching { file?.delete() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("chat_thread_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.closeBtn)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = thread.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val onlineCount = targetPeers.count { it.isOnline }
                    Text(
                        text = if (thread.isGroup) {
                            "${group?.memberIdsCsv?.split(",")?.count { it.isNotBlank() } ?: (targetPeers.size + 1)} ${strings.participantsLabel}"
                        } else if (onlineCount > 0) {
                            strings.online
                        } else {
                            strings.offline
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = { onStartVoiceCall(targetPeers) },
                    enabled = targetPeers.any { it.isOnline },
                    modifier = Modifier.testTag("chat_thread_voice_call_button")
                ) {
                    Icon(Icons.Default.Call, contentDescription = strings.audioBtn)
                }

                IconButton(
                    onClick = { onStartVideoCall(targetPeers) },
                    enabled = targetPeers.any { it.isOnline },
                    modifier = Modifier.testTag("chat_thread_video_call_button")
                ) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = strings.videoBtn,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(strings.clearThreadMediaBtn) },
                            leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onClearThreadMedia()
                            }
                        )
                        if (thread.isGroup) {
                            DropdownMenuItem(
                                text = { Text(strings.deleteGroupBtn) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onDeleteGroup()
                                    onBack()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Sticky Removable Media & 30d/2GB Notice Strip
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = strings.storageWarningTitle + " • 30d / 2 GB max",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = strings.clearThreadMediaBtn,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onClearThreadMedia() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myDeviceId
                val isPlaying = playingMessageId == msg.id
                ChatMessageBubbleItem(
                    msg = msg,
                    isMine = isMine,
                    isGroup = thread.isGroup,
                    isPlayingAudio = isPlaying,
                    showActionPicker = activeActionMessageId == msg.id,
                    onToggleActions = {
                        activeActionMessageId = if (activeActionMessageId == msg.id) null else msg.id
                    },
                    onReact = { emoji ->
                        onToggleReaction(msg.id, emoji, targetPeers)
                        activeActionMessageId = null
                    },
                    onReply = {
                        replyTarget = msg
                        activeActionMessageId = null
                    },
                    onRemoveMedia = {
                        onRemoveMessageMedia(msg.id, targetPeers)
                    },
                    onToggleAudioPlay = { filePath ->
                        if (isPlaying) {
                            runCatching { mediaPlayer?.stop() }
                            runCatching { mediaPlayer?.release() }
                            mediaPlayer = null
                            playingMessageId = null
                        } else {
                            runCatching { mediaPlayer?.stop() }
                            runCatching { mediaPlayer?.release() }
                            val player = MediaPlayer()
                            runCatching {
                                player.setDataSource(filePath)
                                player.prepare()
                                player.setOnCompletionListener {
                                    playingMessageId = null
                                    runCatching { player.release() }
                                    mediaPlayer = null
                                }
                                player.start()
                                mediaPlayer = player
                                playingMessageId = msg.id
                            }.onFailure {
                                runCatching { player.release() }
                            }
                        }
                    }
                )
            }
        }

        // Reply Preview
        replyTarget?.let { target ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${strings.replyingToLabel} ${target.senderName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = target.text.ifBlank { "[${target.mediaType}]" },
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Voice Recording Banner
        if (isRecording) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = strings.recordingVoiceLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    FilledIconButton(
                        onClick = stopAndSendVoice,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = strings.stopVoiceLabel)
                    }
                }
            }
        }

        // Composer Row
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        mediaPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    modifier = Modifier.testTag("chat_pick_media_button")
                ) {
                    Icon(
                        Icons.Default.PhotoLibrary,
                        contentDescription = strings.photoVideoBtn,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = {
                        if (isRecording) {
                            stopAndSendVoice()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                startVoiceRecording()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    modifier = Modifier.testTag("chat_voice_note_button")
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = strings.audioAttachmentLabel,
                        tint = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedTextField(
                    value = messageDraft,
                    onValueChange = { messageDraft = it },
                    placeholder = { Text(strings.messagePlaceholder) },
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )

                FilledIconButton(
                    onClick = {
                        if (messageDraft.isNotBlank()) {
                            val rt = replyTarget
                            onSendText(
                                messageDraft,
                                targetPeers,
                                rt?.id,
                                rt?.text?.ifBlank { "[${rt.mediaType}]" }?.take(60)
                            )
                            messageDraft = ""
                            replyTarget = null
                        }
                    },
                    enabled = messageDraft.isNotBlank(),
                    modifier = Modifier.testTag("chat_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.sendBtn)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatMessageBubbleItem(
    msg: ChatMessageEntity,
    isMine: Boolean,
    isGroup: Boolean,
    isPlayingAudio: Boolean,
    showActionPicker: Boolean,
    onToggleActions: () -> Unit,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onRemoveMedia: () -> Unit,
    onToggleAudioPlay: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val timeText = remember(msg.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestamp))
    }
    val reactionCounts = remember(msg.reactionsCsv) {
        msg.reactionsCsv.split(",")
            .mapNotNull { it.substringAfter(":", missingDelimiterValue = "").takeIf { e -> e.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        if (showActionPicker) {
            Surface(
                shape = CircleShape,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("❤️", "👍", "😂", "👏", "🙏").forEach { emoji ->
                        Text(
                            text = emoji,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .clickable { onReact(emoji) }
                                .padding(horizontal = 4.dp)
                        )
                    }
                    IconButton(onClick = onReply, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.Reply,
                            contentDescription = strings.replyingToLabel,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Surface(
            color = if (isMine) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp
            ),
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clickable(onClick = onToggleActions)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isGroup && !isMine) {
                    Text(
                        text = msg.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (!msg.replyPreview.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = msg.replyPreview,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Media Payload or Removed Notice
                when (msg.mediaStatus) {
                    "READY" -> {
                        val file = msg.mediaLocalPath?.let { File(it) }?.takeIf { it.exists() }
                        if (file != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                when (msg.mediaType) {
                                    "IMAGE" -> {
                                        AsyncImage(
                                            model = file,
                                            contentDescription = msg.mediaFileName ?: "Photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 120.dp, max = 210.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    }

                                    "AUDIO" -> {
                                        Surface(
                                            onClick = { onToggleAudioPlay(file.absolutePath) },
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                                                    contentDescription = strings.playVoiceLabel,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(strings.audioAttachmentLabel, style = MaterialTheme.typography.labelMedium)
                                                    Text(
                                                        formatBytesCompact(msg.mediaSizeBytes),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (msg.mediaType == "VIDEO") Icons.Default.Videocam else Icons.Default.AttachFile,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = msg.mediaFileName ?: strings.videoAttachmentLabel,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = formatBytesCompact(msg.mediaSizeBytes),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // 1-tap Remove Media button so users can free local space anytime
                                Row(
                                    modifier = Modifier
                                        .clickable(onClick = onRemoveMedia)
                                        .padding(vertical = 2.dp)
                                        .testTag("remove_media_${msg.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteSweep,
                                        contentDescription = strings.removeMediaBtn,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "${strings.removeMediaBtn} (${formatBytesCompact(msg.mediaSizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    "REMOVED_BY_USER", "REMOVED_EXPIRED", "REMOVED_STORAGE_LIMIT" -> {
                        Text(
                            text = strings.mediaRemovedNotice,
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    "DOWNLOADING" -> {
                        Text(
                            text = "Receiving ${msg.mediaFileName ?: "media"}...",
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }

                if (msg.text.isNotBlank()) {
                    Text(
                        text = msg.text,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (reactionCounts.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        reactionCounts.forEach { (emoji, count) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = if (count > 1) "$emoji $count" else emoji,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (isMine) "$timeText • ${msg.status}" else timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
