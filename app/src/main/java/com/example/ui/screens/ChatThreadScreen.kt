package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.example.data.local.MediaExportHelper
import com.example.network.transfer.TransferProgress
import com.example.ui.components.LiquidAmbientBackdrop
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.MonogramGlassAvatar
import com.example.ui.components.PulseStatusDot
import com.example.ui.components.copyToClipboard
import com.example.ui.components.liquidSpecularBorder
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.StatusOnline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TELEGRAM_BLUE_TICK = Color(0xFF229ED9)

private val QUICK_CHAT_EMOJIS = listOf("❤️", "👍", "😂", "😮", "😢", "🙏", "🔥", "👏")

private val EXPANDED_CHAT_EMOJI_CATEGORIES: List<Pair<String, List<String>>> = listOf(
    "Faces" to listOf("😀", "😂", "🤣", "🥹", "😍", "🥰", "😘", "😎", "🤩", "🥳", "😮", "🤔", "😴", "😭", "😢", "😤"),
    "Gestures & People" to listOf("👍", "👎", "👏", "🙌", "🤝", "🙏", "💪", "🫶", "✌️", "👌", "👋", "🫡", "👶", "🍼", "🛌", "🏡"),
    "Hearts & Symbols" to listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🤍", "💔", "🔥", "💯", "✨", "🎉", "🎊", "⭐", "⚡", "✅"),
    "Music & Fun" to listOf("🎶", "🎵", "📸", "🎬", "☕", "🍕", "🎂", "🌟", "🌈", "☀️", "🌙", "🚀", "🏆", "💎", "👀", "💬")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatThreadScreen(
    thread: ActiveChatThreadSelection,
    myDeviceId: String,
    messages: List<ChatMessageEntity>,
    group: ChatGroupEntity?,
    peers: List<PeerDevice>,
    transferProgress: Map<String, TransferProgress> = emptyMap(),
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    onSendText: (text: String, targets: List<PeerDevice>, replyToId: String?, replyPreview: String?) -> Unit,
    onSendMediaUri: (uri: Uri, caption: String, targets: List<PeerDevice>) -> Unit,
    onSendVoiceNote: (audioFile: File, targets: List<PeerDevice>) -> Unit,
    onToggleReaction: (messageId: String, emoji: String, targets: List<PeerDevice>) -> Unit,
    onRemoveMessageMedia: (messageId: String, targets: List<PeerDevice>) -> Unit,
    onSaveToGallery: (messageId: String) -> Unit = {},
    onSaveToUri: (messageId: String, destUri: Uri) -> Unit = { _, _ -> },
    onDownloadRemote: (messageId: String) -> Unit = {},
    onDownloadRemoteToUri: (messageId: String, destUri: Uri) -> Unit = { _, _ -> },
    onCancelDownload: (messageId: String) -> Unit = {},
    onOpenMedia: (pathOrUri: String, mimeType: String?) -> Unit = { _, _ -> },
    onClearThreadMedia: () -> Unit,
    onDeleteGroup: () -> Unit,
    onStartVideoCall: (targets: List<PeerDevice>) -> Unit,
    onStartVoiceCall: (targets: List<PeerDevice>) -> Unit,
    onSuppressAutoPip: () -> Unit = {},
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
    var attachMenuOpen by remember { mutableStateOf(false) }
    var activeActionMessageId by remember { mutableStateOf<String?>(null) }
    var expandedEmojiMessageId by remember { mutableStateOf<String?>(null) }
    var storageNoticeExpanded by remember { mutableStateOf(false) }

    var pendingSaveUriMessageId by remember { mutableStateOf<String?>(null) }
    var pendingSaveUriIsRemote by remember { mutableStateOf(false) }

    // Voice note recorder + playback state
    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

    LaunchedEffect(thread.threadId, messages.size, messages.lastOrNull()?.id) {
        onMarkRead()
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0 && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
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

    // General Document / Movie / Large File Picker (unlimited size streaming)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onSendMediaUri(uri, messageDraft.trim(), targetPeers)
            messageDraft = ""
        }
    }

    // Save As... SAF destination launcher
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val msgId = pendingSaveUriMessageId
        val isRemote = pendingSaveUriIsRemote
        pendingSaveUriMessageId = null
        pendingSaveUriIsRemote = false
        if (destUri != null && msgId != null) {
            if (isRemote) {
                onDownloadRemoteToUri(msgId, destUri)
            } else {
                onSaveToUri(msgId, destUri)
            }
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

    LiquidAmbientBackdrop(
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
        // Telegram 2026 Floating Liquid Glass Top Header
        LiquidGlassSurface(
            shape = RoundedCornerShape(22.dp),
            elevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("chat_thread_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.closeBtn)
                }

                MonogramGlassAvatar(
                    name = thread.title,
                    accentColor = if (thread.isGroup) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    secondaryColor = MaterialTheme.colorScheme.tertiary,
                    size = 40.dp,
                    shape = CircleShape,
                    iconContent = if (thread.isGroup) {
                        {
                            Icon(
                                imageVector = Icons.Default.Groups,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else null
                )

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = thread.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val onlineCount = targetPeers.count { it.isOnline }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        PulseStatusDot(
                            isOnline = onlineCount > 0,
                            activeColor = StatusOnline,
                            inactiveColor = MaterialTheme.colorScheme.outlineVariant,
                            size = 6.dp
                        )
                        Text(
                            text = if (thread.isGroup) {
                                "${group?.memberIdsCsv?.split(",")?.count { it.isNotBlank() } ?: (targetPeers.size + 1)} ${strings.participantsLabel}"
                            } else if (onlineCount > 0) {
                                strings.online
                            } else {
                                strings.offline
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (onlineCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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

        // Slim Collapsible Glass Storage Strip
        LiquidGlassSurface(
            shape = RoundedCornerShape(14.dp),
            elevation = 1.dp,
            onClick = { storageNoticeExpanded = !storageNoticeExpanded },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${strings.storageWarningTitle} • 30d / 2 GB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = strings.clearThreadMediaBtn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clickable { onClearThreadMedia() }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Icon(
                        imageVector = if (storageNoticeExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = strings.tapForDetailsLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                AnimatedVisibility(visible = storageNoticeExpanded) {
                    Text(
                        text = strings.storageWarningBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }
            }
        }

        // Messages List (Telegram 2026 bottom-anchored spacing + spring item placement)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.Bottom)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMine = msg.senderId == myDeviceId
                val isPlaying = playingMessageId == msg.id
                ChatMessageBubbleItem(
                    msg = msg,
                    isMine = isMine,
                    isGroup = thread.isGroup,
                    isPlayingAudio = isPlaying,
                    progress = transferProgress[msg.id],
                    showActionPicker = activeActionMessageId == msg.id,
                    modifier = Modifier.animateItem(),
                    onToggleActions = {
                        activeActionMessageId = if (activeActionMessageId == msg.id) null else msg.id
                    },
                    onReact = { emoji ->
                        onToggleReaction(msg.id, emoji, targetPeers)
                        activeActionMessageId = null
                    },
                    onOpenMoreEmojis = {
                        activeActionMessageId = null
                        expandedEmojiMessageId = msg.id
                    },
                    onReply = {
                        replyTarget = msg
                        activeActionMessageId = null
                    },
                    onCopy = {
                        val copyText = msg.text.ifBlank { msg.mediaFileName.orEmpty() }
                        if (copyText.isNotBlank()) {
                            copyToClipboard(context, copyText)
                            Toast.makeText(context, strings.messageCopiedToast, Toast.LENGTH_SHORT).show()
                        }
                        activeActionMessageId = null
                    },
                    onShare = {
                        val mediaPath = if (msg.mediaStatus == "READY") msg.mediaLocalPath else null
                        onSuppressAutoPip()
                        MediaExportHelper.shareMessageContent(
                            context = context,
                            text = msg.text,
                            mediaPathOrUri = mediaPath,
                            mimeType = msg.mediaMimeType
                        )
                        activeActionMessageId = null
                    },
                    onRemoveMedia = {
                        onRemoveMessageMedia(msg.id, targetPeers)
                    },
                    onSaveToGallery = {
                        onSaveToGallery(msg.id)
                    },
                    onSaveAs = { isRemote ->
                        pendingSaveUriMessageId = msg.id
                        pendingSaveUriIsRemote = isRemote
                        val suggested = msg.mediaFileName ?: "hearthlink_${msg.id.take(8)}"
                        onSuppressAutoPip()
                        saveAsLauncher.launch(suggested)
                    },
                    onDownloadRemote = {
                        onDownloadRemote(msg.id)
                    },
                    onCancelDownload = {
                        onCancelDownload(msg.id)
                    },
                    onOpenMedia = { pathOrUri ->
                        onOpenMedia(pathOrUri, msg.mediaMimeType)
                    },
                    onToggleAudioPlay = { pathOrUri ->
                        if (isPlaying) {
                            runCatching { mediaPlayer?.stop() }
                            runCatching { mediaPlayer?.release() }
                            mediaPlayer = null
                            playingMessageId = null
                        } else {
                            runCatching { mediaPlayer?.stop() }
                            runCatching { mediaPlayer?.release() }
                            val playableUri = MediaExportHelper.resolvePlayableUri(context, pathOrUri)
                            if (playableUri != null) {
                                val player = MediaPlayer()
                                runCatching {
                                    player.setDataSource(context, playableUri)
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

        // Telegram 2026 Floating Liquid Glass Composer Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(26.dp),
                elevation = 3.dp,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        IconButton(
                            onClick = { attachMenuOpen = true },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("chat_pick_media_button")
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = strings.attachFileBtn,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = attachMenuOpen,
                            onDismissRequest = { attachMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.photoVideoBtn) },
                                leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    onSuppressAutoPip()
                                    mediaPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.attachFileBtn) },
                                leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    onSuppressAutoPip()
                                    filePickerLauncher.launch(arrayOf("*/*"))
                                }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp, max = 96.dp)
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (messageDraft.isEmpty()) {
                            Text(
                                text = strings.messagePlaceholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = messageDraft,
                            onValueChange = { messageDraft = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_message_input")
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = messageDraft.isNotBlank(),
                transitionSpec = {
                    (scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(130)))
                        .togetherWith(scaleOut(tween(110)) + fadeOut(tween(110)))
                },
                label = "send_mic_morph"
            ) { canSendText ->
                if (canSendText) {
                    FilledIconButton(
                        onClick = {
                            val rt = replyTarget
                            onSendText(
                                messageDraft,
                                targetPeers,
                                rt?.id,
                                rt?.text?.ifBlank { "[${rt.mediaType}]" }?.take(60)
                            )
                            messageDraft = ""
                            replyTarget = null
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = strings.sendBtn,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                } else {
                    FilledIconButton(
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
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isRecording) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                            contentColor = if (isRecording) {
                                MaterialTheme.colorScheme.onError
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_voice_note_button")
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = strings.audioAttachmentLabel,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
        }
    }

    // Expanded Categorized 64-Emoji Reaction Picker Dialog
    expandedEmojiMessageId?.let { targetMsgId ->
        AlertDialog(
            onDismissRequest = { expandedEmojiMessageId = null },
            title = { Text(strings.emojiPickerTitle) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EXPANDED_CHAT_EMOJI_CATEGORIES.forEach { (category, emojis) ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                emojis.forEach { emoji ->
                                    Surface(
                                        onClick = {
                                            onToggleReaction(targetMsgId, emoji, targetPeers)
                                            expandedEmojiMessageId = null
                                        },
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = emoji,
                                            style = MaterialTheme.typography.titleLarge,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expandedEmojiMessageId = null }) {
                    Text(strings.closeBtn)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageBubbleItem(
    msg: ChatMessageEntity,
    isMine: Boolean,
    isGroup: Boolean,
    isPlayingAudio: Boolean,
    progress: TransferProgress?,
    showActionPicker: Boolean,
    modifier: Modifier = Modifier,
    onToggleActions: () -> Unit,
    onReact: (String) -> Unit,
    onOpenMoreEmojis: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRemoveMedia: () -> Unit,
    onSaveToGallery: () -> Unit,
    onSaveAs: (isRemote: Boolean) -> Unit,
    onDownloadRemote: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenMedia: (String) -> Unit,
    onToggleAudioPlay: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val timeText = remember(msg.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestamp))
    }
    val reactionCounts = remember(msg.reactionsCsv) {
        msg.reactionsCsv.split(",")
            .mapNotNull { it.substringAfter(":", missingDelimiterValue = "").takeIf { e -> e.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
    }
    val canCopy = msg.text.isNotBlank() || !msg.mediaFileName.isNullOrBlank()
    val canShare = msg.text.isNotBlank() || (msg.mediaStatus == "READY" && !msg.mediaLocalPath.isNullOrBlank())

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        AnimatedVisibility(
            visible = showActionPicker,
            enter = scaleIn(spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(150)),
            exit = scaleOut(tween(120)) + fadeOut(tween(120))
        ) {
            LiquidGlassSurface(
                shape = CircleShape,
                elevation = 4.dp,
                modifier = Modifier.padding(bottom = 5.dp)
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QUICK_CHAT_EMOJIS.forEach { emoji ->
                        Text(
                            text = emoji,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .clickable { onReact(emoji) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenMoreEmojis,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("chat_more_emojis_${msg.id}")
                    ) {
                        Icon(
                            Icons.Default.AddReaction,
                            contentDescription = strings.moreEmojisDesc,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onReply, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.Reply,
                            contentDescription = strings.replyingToLabel,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (canCopy) {
                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("chat_copy_${msg.id}")
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = strings.copyBtn,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (canShare) {
                        IconButton(
                            onClick = onShare,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("chat_share_${msg.id}")
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = strings.shareBtn,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        Surface(
            color = if (isMine) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.97f)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
            },
            border = liquidSpecularBorder(
                accentColor = if (isMine) MaterialTheme.colorScheme.primary else null,
                highlighted = isMine
            ),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (isMine) 20.dp else 6.dp,
                bottomEnd = if (isMine) 6.dp else 20.dp
            ),
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 320.dp)
                .combinedClickable(
                    onClick = onToggleActions,
                    onLongClick = onToggleActions
                )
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

                // Media Payload or Transfer / Removed Status
                when (msg.mediaStatus) {
                    "READY" -> {
                        val path = msg.mediaLocalPath
                        val isContentUri = path?.startsWith("content://") == true
                        val accessible = remember(path) { MediaExportHelper.isSourceAccessible(context, path) }
                        if (path != null && accessible) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                when (msg.mediaType) {
                                    "IMAGE" -> {
                                        val model: Any = if (isContentUri) Uri.parse(path) else File(path)
                                        AsyncImage(
                                            model = model,
                                            contentDescription = msg.mediaFileName ?: "Photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 120.dp, max = 220.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onOpenMedia(path) }
                                        )
                                    }

                                    "AUDIO" -> {
                                        Surface(
                                            onClick = { onToggleAudioPlay(path) },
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
                                                    Text(
                                                        text = msg.mediaFileName ?: strings.audioAttachmentLabel,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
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
                                            onClick = { onOpenMedia(path) },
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

                                // Export & Space Management Actions (works for BOTH sent & received items!)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (msg.mediaType == "IMAGE" || msg.mediaType == "VIDEO" || msg.mediaType == "AUDIO") {
                                        MediaActionChip(
                                            icon = Icons.Default.SaveAlt,
                                            label = strings.saveToGalleryBtn,
                                            tint = MaterialTheme.colorScheme.primary,
                                            onClick = onSaveToGallery,
                                            testTag = "save_gallery_${msg.id}"
                                        )
                                    }
                                    MediaActionChip(
                                        icon = Icons.Default.FolderOpen,
                                        label = strings.saveToFilesBtn,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        onClick = { onSaveAs(false) },
                                        testTag = "save_files_${msg.id}"
                                    )
                                    if (msg.mediaType != "AUDIO") {
                                        MediaActionChip(
                                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                                            label = strings.openFileBtn,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            onClick = { onOpenMedia(path) },
                                            testTag = "open_media_${msg.id}"
                                        )
                                    }
                                    if (!isContentUri) {
                                        MediaActionChip(
                                            icon = Icons.Default.DeleteSweep,
                                            label = "${strings.removeMediaBtn} (${formatBytesCompact(msg.mediaSizeBytes)})",
                                            tint = MaterialTheme.colorScheme.error,
                                            onClick = onRemoveMedia,
                                            testTag = "remove_media_${msg.id}"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    "AVAILABLE_REMOTE" -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = when (msg.mediaType) {
                                            "VIDEO" -> Icons.Default.Videocam
                                            "AUDIO" -> Icons.Default.GraphicEq
                                            else -> Icons.Default.AttachFile
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.mediaFileName ?: strings.fileAttachmentLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatBytesCompact(msg.mediaSizeBytes)} • ${strings.highSpeedReadyHint}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MediaActionChip(
                                        icon = Icons.Default.Download,
                                        label = strings.downloadToDeviceBtn,
                                        tint = MaterialTheme.colorScheme.primary,
                                        onClick = onDownloadRemote,
                                        testTag = "download_remote_${msg.id}"
                                    )
                                    MediaActionChip(
                                        icon = Icons.Default.FolderOpen,
                                        label = strings.saveToFilesBtn,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        onClick = { onSaveAs(true) },
                                        testTag = "download_save_as_${msg.id}"
                                    )
                                }
                            }
                        }
                    }

                    "DOWNLOADING" -> {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val pct = ((progress?.fraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
                                val speedMb = (progress?.speedBytesPerSec ?: 0L) / (1024.0 * 1024.0)
                                val speedLabel = String.format(Locale.US, "%.1f MB/s", speedMb)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = msg.mediaFileName ?: "Downloading...",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "$pct% • $speedLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (progress != null && progress.totalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = { progress.fraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(CircleShape)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${formatBytesCompact(progress.bytesTransferred)} / ${formatBytesCompact(progress.totalBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = strings.cancelBtn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clickable(onClick = onCancelDownload)
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isMine) {
                        val statusIcon = when (msg.status.uppercase()) {
                            "READ", "DELIVERED" -> Icons.Default.DoneAll
                            "SENT" -> Icons.Default.Done
                            else -> Icons.Default.Schedule
                        }
                        val statusTint = if (msg.status.equals("READ", ignoreCase = true)) {
                            TELEGRAM_BLUE_TICK
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = msg.status,
                            tint = statusTint,
                            modifier = Modifier
                                .size(15.dp)
                                .testTag("msg_tick_${msg.id}_${msg.status.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = CircleShape,
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
