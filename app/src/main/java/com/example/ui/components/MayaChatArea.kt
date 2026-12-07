package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.ChatMessage
import com.example.data.ScheduledTask
import com.example.data.TaskActionType
import com.example.data.TaskStatus
import com.example.ui.MayaOrbState
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.CyberBorder
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberDanger
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberSurface
import com.example.ui.theme.CyberSurfaceElevated
import com.example.ui.theme.CyberTextPrimary
import com.example.ui.theme.CyberTextSecondary
import com.example.ui.theme.CyberVoid
import java.io.File
import java.util.Locale

@Composable
fun MayaChatArea(
    messages: List<ChatMessage>,
    tasksById: Map<String, ScheduledTask>,
    nowMillis: Long,
    orbState: MayaOrbState,
    liveSubtitle: String,
    onReplaySpeech: (String) -> Unit,
    onRunTaskNow: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, orbState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (messages.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = liveSubtitle.ifBlank { stringResource(R.string.subtitle_idle) },
                style = MaterialTheme.typography.bodyLarge,
                color = CyberTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .widthIn(max = 460.dp)
                    .testTag("empty_chat_subtitle")
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("chat_message_list"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(messages, key = { it.id }) { msg ->
            ChatMessageBubble(
                message = msg,
                scheduledTask = msg.scheduledTaskId?.let { tasksById[it] },
                nowMillis = nowMillis,
                onReplaySpeech = onReplaySpeech,
                onRunTaskNow = onRunTaskNow,
                onCancelTask = onCancelTask
            )
        }

        if (orbState == MayaOrbState.THINKING) {
            item(key = "maya_thinking_indicator") {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(CyberSurface)
                        .border(1.dp, CyberBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.subtitle_thinking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyberCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    scheduledTask: ScheduledTask?,
    nowMillis: Long,
    onReplaySpeech: (String) -> Unit,
    onRunTaskNow: (String) -> Unit,
    onCancelTask: (String) -> Unit
) {
    val alignment = if (message.isUser) Alignment.End else Alignment.Start
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        val bubbleShape = RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp,
            bottomStart = if (message.isUser) 18.dp else 4.dp,
            bottomEnd = if (message.isUser) 4.dp else 18.dp
        )

        Column(
            modifier = Modifier
                .widthIn(max = 330.dp)
                .clip(bubbleShape)
                .background(
                    if (message.isUser) {
                        Brush.linearGradient(
                            colors = listOf(
                                CyberBlue.copy(alpha = 0.34f),
                                CyberCyan.copy(alpha = 0.16f)
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(
                                CyberSurface,
                                CyberSurfaceElevated.copy(alpha = 0.9f)
                            )
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (message.isUser) CyberBlue.copy(alpha = 0.55f) else CyberBorder,
                    shape = bubbleShape
                )
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Optional attached Vision photo
            val photoFile = message.imagePath?.let { File(it) }?.takeIf { it.exists() }
            if (photoFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(photoFile)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Attached photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, CyberCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                )
            }

            if (message.text.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = CyberTextPrimary,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!message.isUser) {
                        IconButton(
                            onClick = { onReplaySpeech(message.text) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Speak reply",
                                tint = CyberCyan.copy(alpha = 0.78f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Optional Memory Saved Badge
            if (!message.memorySavedNote.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(CyberEmerald.copy(alpha = 0.14f))
                        .border(1.dp, CyberEmerald.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = CyberEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = message.memorySavedNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberEmerald
                    )
                }
            }

            // Optional Live Countdown Task Card
            if (scheduledTask != null) {
                ScheduledTaskCountdownCard(
                    task = scheduledTask,
                    nowMillis = nowMillis,
                    onRunNow = { onRunTaskNow(scheduledTask.id) },
                    onCancel = { onCancelTask(scheduledTask.id) }
                )
            }
        }
    }
}

@Composable
private fun ScheduledTaskCountdownCard(
    task: ScheduledTask,
    nowMillis: Long,
    onRunNow: () -> Unit,
    onCancel: () -> Unit
) {
    val remainingMs = (task.triggerAtMillis - nowMillis).coerceAtLeast(0L)
    val totalSeconds = (remainingMs / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val formattedTime = if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    val progress = if (task.totalDelayMs > 0L) {
        (remainingMs.toFloat() / task.totalDelayMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val accent = when (task.status) {
        TaskStatus.PENDING -> CyberAmber
        TaskStatus.EXECUTED -> CyberEmerald
        TaskStatus.CANCELLED -> CyberDanger
    }

    val actionIcon = when (task.actionType) {
        TaskActionType.CALL -> Icons.Default.Call
        TaskActionType.WHATSAPP -> Icons.Default.Chat
        TaskActionType.OPEN_APP -> Icons.Default.OpenInNew
        TaskActionType.REMINDER -> Icons.Default.Alarm
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CyberVoid.copy(alpha = 0.88f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("scheduled_task_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (task.status == TaskStatus.EXECUTED) Icons.Default.CheckCircle else actionIcon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (task.status) {
                        TaskStatus.PENDING -> "⏳ $formattedTime शेष"
                        TaskStatus.EXECUTED -> "✓ ट्रिगर हो गया"
                        TaskStatus.CANCELLED -> "✕ रद्द किया गया"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = accent
                )
                Text(
                    text = task.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyberTextPrimary
                )
            }
        }

        if (task.status == TaskStatus.PENDING) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = CyberCyan,
                trackColor = CyberSurfaceElevated
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancel) {
                    Icon(Icons.Default.Cancel, contentDescription = null, tint = CyberDanger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("रद्द करें", color = CyberDanger, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onRunNow) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("अभी चलाएँ", color = CyberCyan, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
