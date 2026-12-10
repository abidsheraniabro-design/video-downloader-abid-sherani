package com.abidsherani.videodownloader.overlay

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import coil.compose.AsyncImage
import com.abidsherani.videodownloader.R
import com.abidsherani.videodownloader.VideoDownloaderApp
import com.abidsherani.videodownloader.data.repository.UserPreferencesRepository
import com.abidsherani.videodownloader.data.repository.VideoRepository
import com.abidsherani.videodownloader.domain.model.MediaType
import com.abidsherani.videodownloader.domain.model.MetadataResult
import com.abidsherani.videodownloader.domain.model.QualityOption
import com.abidsherani.videodownloader.domain.model.VideoMetadata
import com.abidsherani.videodownloader.download.DownloadManagerController
import com.abidsherani.videodownloader.ui.theme.VideoDownloaderTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface BubbleUiState {
    data object Loading : BubbleUiState
    data class Ready(val metadata: VideoMetadata) : BubbleUiState
    data class Error(val message: String) : BubbleUiState
}

@AndroidEntryPoint
class OverlayBubbleService : Service() {

    @Inject lateinit var videoRepository: VideoRepository
    @Inject lateinit var downloadController: DownloadManagerController
    @Inject lateinit var prefsRepository: UserPreferencesRepository

    private lateinit var windowManager: WindowManager
    private lateinit var windowLayoutParams: WindowManager.LayoutParams
    private var composeView: ComposeView? = null
    private val serviceLifecycleOwner = ServiceLifecycleOwner()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val uiState = MutableStateFlow<BubbleUiState>(BubbleUiState.Loading)
    private val isExpanded = MutableStateFlow(true)
    private var autoDismissJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        serviceLifecycleOwner.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        attachOverlayView()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val rawUrl = intent?.getStringExtra(EXTRA_URL)
        if (rawUrl.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        uiState.value = BubbleUiState.Loading
        isExpanded.value = true
        scheduleAutoDismiss()

        serviceScope.launch {
            val result = videoRepository.inspectUrl(rawUrl)
            uiState.value = when (result) {
                is MetadataResult.Available -> BubbleUiState.Ready(result.metadata)
                is MetadataResult.NotSupportedOrRestricted -> BubbleUiState.Error(result.reason)
                is MetadataResult.InvalidUrl -> BubbleUiState.Error(getString(R.string.error_invalid_url))
                is MetadataResult.NetworkError -> BubbleUiState.Error(getString(R.string.error_network_retry))
            }
        }
        return START_NOT_STICKY
    }

    private fun attachOverlayView() {
        windowLayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(serviceLifecycleOwner)
            setViewTreeViewModelStoreOwner(serviceLifecycleOwner)
            setViewTreeSavedStateRegistryOwner(serviceLifecycleOwner)
            setContent {
                val settings by prefsRepository.settingsFlow.collectAsState(initial = null)
                val state by uiState.collectAsState()
                val expanded by isExpanded.collectAsState()

                VideoDownloaderTheme(themeMode = settings?.themeMode ?: com.abidsherani.videodownloader.data.repository.ThemeMode.SYSTEM) {
                    FloatingBubbleRoot(
                        state = state,
                        expanded = expanded,
                        onToggleExpand = {
                            isExpanded.value = !isExpanded.value
                            scheduleAutoDismiss()
                        },
                        onDrag = { dx, dy ->
                            windowLayoutParams.x += dx.roundToInt()
                            windowLayoutParams.y += dy.roundToInt()
                            runCatching { windowManager.updateViewLayout(this, windowLayoutParams) }
                        },
                        onSelectAndDownload = { metadata, option ->
                            serviceScope.launch {
                                downloadController.enqueueDownload(metadata, option)
                                stopSelf()
                            }
                        },
                        onUserInteract = { scheduleAutoDismiss() },
                        onDismiss = { stopSelf() }
                    )
                }
            }
        }
        composeView = view
        windowManager.addView(view, windowLayoutParams)
    }

    private fun scheduleAutoDismiss() {
        autoDismissJob?.cancel()
        autoDismissJob = serviceScope.launch {
            val timeoutSec = prefsRepository.settingsFlow.first().bubbleAutoDismissSeconds
            delay(timeoutSec * 1000L)
            stopSelf()
        }
    }

    private fun buildForegroundNotification(): Notification {
        return NotificationCompat.Builder(this, VideoDownloaderApp.CHANNEL_BUBBLE)
            .setSmallIcon(R.drawable.ic_brand_logo)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_bubble_running))
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        autoDismissJob?.cancel()
        composeView?.let { runCatching { windowManager.removeView(it) } }
        composeView = null
        serviceLifecycleOwner.onDestroy()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 4102
        const val EXTRA_URL = "extra_url"

        fun show(context: Context, url: String) {
            val intent = Intent(context, OverlayBubbleService::class.java).apply {
                putExtra(EXTRA_URL, url)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingBubbleRoot(
    state: BubbleUiState,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onSelectAndDownload: (VideoMetadata, QualityOption) -> Unit,
    onUserInteract: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedContent(targetState = expanded, label = "bubbleExpand") { isOpen ->
        if (!isOpen) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(58.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    }
                    .clickable { onToggleExpand() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.bubble_download),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        } else {
            Card(
                shape = RoundedCornerShape(20.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .widthIn(min = 290.dp, max = 340.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.x, dragAmount.y)
                        }
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.bubble_dismiss))
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    when (state) {
                        is BubbleUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(vertical = 16.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(stringResource(R.string.bubble_title_loading))
                            }
                        }
                        is BubbleUiState.Error -> {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        is BubbleUiState.Ready -> {
                            val metadata = state.metadata
                            var selected by remember(metadata.canonicalUrl) {
                                mutableStateOf(metadata.availableFormats.first())
                            }
                            LaunchedEffect(selected) { onUserInteract() }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = metadata.thumbnailUrl,
                                    contentDescription = metadata.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = metadata.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${metadata.platform.displayName} • ${formatDuration(metadata.durationSeconds)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            val videos = metadata.availableFormats.filter { it.mediaType == MediaType.VIDEO }
                            val audios = metadata.availableFormats.filter { it.mediaType == MediaType.AUDIO_MP3 }

                            if (videos.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.bubble_video_section),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    videos.forEach { opt ->
                                        FilterChip(
                                            selected = selected.formatId == opt.formatId,
                                            onClick = { selected = opt },
                                            label = { Text(opt.label) }
                                        )
                                    }
                                }
                            }

                            if (audios.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.bubble_audio_section),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    audios.forEach { opt ->
                                        FilterChip(
                                            selected = selected.formatId == opt.formatId,
                                            onClick = { selected = opt },
                                            label = { Text(opt.label) }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.bubble_est_size, formatBytes(selected.estimatedBytes)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            Button(
                                onClick = { onSelectAndDownload(metadata, selected) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bubble_download))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.2f GB".format(mb / 1024.0) else "%.1f MB".format(mb)
}
