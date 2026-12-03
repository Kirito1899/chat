package dev.securemessenger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.securemessenger.data.calls.CallPhase
import dev.securemessenger.data.calls.CallUiState
import kotlinx.coroutines.delay
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallScreen(
    state: CallUiState,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onEnd: () -> Unit,
    onDismissError: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onAttachRenderer: (SurfaceViewRenderer, Boolean) -> Unit,
    onDetachRenderer: (SurfaceViewRenderer) -> Unit,
) {
    if (state.phase == CallPhase.ERROR) {
        AlertDialog(
            onDismissRequest = onDismissError,
            confirmButton = { TextButton(onClick = onDismissError) { Text("Понятно") } },
            title = { Text("Звонок не удался") },
            text = {
                Text(
                    when (state.error) {
                        "CALL_PERMISSION_DENIED" -> "Для видеозвонка нужны разрешения на камеру и микрофон. Разрешите их в настройках Ami."
                        else -> "Не удалось установить защищённое соединение. Проверьте сеть и попробуйте ещё раз."
                    },
                )
            },
        )
        return
    }
    val peer = state.peer ?: return
    BackHandler(onBack = onEnd)
    Surface(Modifier.fillMaxSize().background(Color.Black), color = Color.Black) {
        when (state.phase) {
            CallPhase.INCOMING -> {
                CallPrompt(
                    state = state,
                    title = "Входящий видеозвонок",
                    onEnd = onReject,
                    primaryAction = onAccept,
                    primaryText = "Принять",
                )
            }
            CallPhase.OUTGOING, CallPhase.CONNECTING -> {
                CallPrompt(
                    state = state,
                    title = "Видеозвонок",
                    onEnd = onEnd,
                    primaryAction = null,
                    primaryText = null,
                )
            }
            CallPhase.ACTIVE -> {
                Box(Modifier.fillMaxSize()) {
                    if (state.videoEnabled) {
                        VideoRenderer(state, remote = true, onAttachRenderer, onDetachRenderer, Modifier.fillMaxSize())
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ChatAvatar(peer.username)
                        }
                    }
                    CallDuration(state.connectedAt, Modifier.align(Alignment.TopCenter).padding(16.dp))
                    if (state.videoEnabled) {
                        VideoRenderer(
                            state = state,
                            remote = false,
                            onAttachRenderer = onAttachRenderer,
                            onDetachRenderer = onDetachRenderer,
                            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).size(112.dp, 160.dp),
                        )
                    }
                    CallControls(
                        state = state,
                        onToggleMute = onToggleMute,
                        onToggleVideo = onToggleVideo,
                        onToggleSpeaker = onToggleSpeaker,
                        onEnd = onEnd,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
                    )
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun CallPrompt(
    state: CallUiState,
    title: String,
    onEnd: () -> Unit,
    primaryAction: (() -> Unit)?,
    primaryText: String?,
) {
    val peer = state.peer ?: return
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ChatAvatar(peer.username)
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White, modifier = Modifier.padding(top = 24.dp))
        Text("@${peer.username}", style = MaterialTheme.typography.titleLarge, color = Color.White)
        Text("Защищённое соединение", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onEnd, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(if (primaryAction == null) "Отмена" else "Отклонить")
            }
            if (primaryAction != null && primaryText != null) {
                Button(onClick = primaryAction, modifier = Modifier.testTag("accept_call")) { Text(primaryText) }
            }
        }
    }
}

@Composable
private fun CallDuration(connectedAt: Long, modifier: Modifier = Modifier) {
    val seconds by produceState(initialValue = 0L, key1 = connectedAt) {
        while (connectedAt > 0L) {
            value = (System.currentTimeMillis() - connectedAt) / 1000L
            delay(1_000L)
        }
    }
    Text(
        "%02d:%02d".format(seconds / 60, seconds % 60),
        modifier = modifier.background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 6.dp),
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun CallControls(
    state: CallUiState,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onToggleMute, modifier = Modifier.testTag("mute_button")) {
            Icon(
                if (state.muted) Icons.Default.MicOff else Icons.Default.Mic,
                contentDescription = if (state.muted) "Включить микрофон" else "Выключить микрофон",
                tint = Color.White,
            )
        }
        IconButton(onClick = onToggleVideo, modifier = Modifier.testTag("video_button")) {
            Icon(
                if (state.videoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                contentDescription = if (state.videoEnabled) "Выключить камеру" else "Включить камеру",
                tint = Color.White,
            )
        }
        IconButton(onClick = onToggleSpeaker, modifier = Modifier.testTag("speaker_button")) {
            Icon(
                if (state.speaker) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                contentDescription = if (state.speaker) "Выключить громкую связь" else "Включить громкую связь",
                tint = Color.White,
            )
        }
        IconButton(onClick = onEnd, modifier = Modifier.background(MaterialTheme.colorScheme.error).testTag("end_call")) {
            Icon(Icons.Default.CallEnd, contentDescription = "Завершить звонок", tint = Color.White)
        }
    }
}

@Composable
private fun VideoRenderer(
    state: CallUiState,
    remote: Boolean,
    onAttachRenderer: (SurfaceViewRenderer, Boolean) -> Unit,
    onDetachRenderer: (SurfaceViewRenderer) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            SurfaceViewRenderer(context).apply { onAttachRenderer(this, remote) }
        },
        modifier = modifier.testTag(if (remote) "remote_video" else "local_video"),
        onRelease = { renderer -> onDetachRenderer(renderer) },
    )
}
