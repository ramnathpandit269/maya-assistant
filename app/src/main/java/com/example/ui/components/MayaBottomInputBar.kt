package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberBorder
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberSurface
import com.example.ui.theme.CyberSurfaceElevated
import com.example.ui.theme.CyberTextPrimary
import com.example.ui.theme.CyberTextSecondary
import com.example.ui.theme.CyberVoid
import java.io.File

@Composable
fun MayaBottomInputBar(
    inputText: String,
    attachedImagePath: String?,
    isDictating: Boolean,
    isLiveTalkEnabled: Boolean,
    onInputChange: (String) -> Unit,
    onOpenAttachmentChooser: () -> Unit,
    onClearAttachment: () -> Unit,
    onToggleDictation: () -> Unit,
    onSend: () -> Unit,
    onToggleLiveTalk: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canSend = inputText.isNotBlank() || attachedImagePath != null

    val micColor by animateColorAsState(
        targetValue = if (isDictating) CyberAmber else CyberCyan,
        animationSpec = tween(220),
        label = "dictateMicColor"
    )
    val liveColor by animateColorAsState(
        targetValue = if (isLiveTalkEnabled) CyberEmerald else CyberCyan,
        animationSpec = tween(220),
        label = "liveButtonColor"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Attached Photo Preview Strip above the Gemini Input Box
        AnimatedVisibility(visible = attachedImagePath != null) {
            val file = attachedImagePath?.let { File(it) }
            if (file != null && file.exists()) {
                Box(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(76.dp)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(file)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Selected photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .align(Alignment.BottomStart)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, CyberCyan, RoundedCornerShape(14.dp))
                    )
                    IconButton(
                        onClick = onClearAttachment,
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(CyberVoid)
                            .border(1.dp, CyberCyan, CircleShape)
                            .testTag("remove_attachment_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove photo",
                            tint = CyberCyan,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Main Gemini-Style Command Capsule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(CyberSurface)
                .border(
                    width = 1.2.dp,
                    color = if (isDictating) CyberAmber.copy(alpha = 0.8f) else CyberBorder,
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // [+] Attach Photo (Gallery / Camera)
            IconButton(
                onClick = onOpenAttachmentChooser,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(CyberSurfaceElevated)
                    .testTag("attach_photo_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.attach_cd),
                    tint = CyberCyan,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Text Input Box
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = if (isDictating) {
                            stringResource(R.string.subtitle_dictating)
                        } else {
                            stringResource(R.string.input_placeholder)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isDictating) CyberAmber else CyberTextSecondary.copy(alpha = 0.7f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = CyberTextPrimary),
                    cursorBrush = SolidColor(CyberCyan),
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_text_input")
                )
            }

            // [🎤] Voice-to-Text Dictation into Input Box
            IconButton(
                onClick = onToggleDictation,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isDictating) CyberAmber.copy(alpha = 0.2f) else CyberSurfaceElevated.copy(alpha = 0.6f))
                    .testTag("dictate_mic_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = stringResource(R.string.dictate_cd),
                    tint = micColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            // [➤] Send Button when text/photo ready, OR compact [🎙️ Live] Pill
            if (canSend) {
                IconButton(
                    onClick = onSend,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CyberCyan)
                        .testTag("send_message_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.send_cd),
                        tint = CyberVoid,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // [🎙️ Live] Continuous Live Talk Button
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isLiveTalkEnabled) liveColor.copy(alpha = 0.22f)
                        else CyberSurfaceElevated
                    )
                    .border(
                        width = if (isLiveTalkEnabled) 1.5.dp else 1.dp,
                        color = liveColor.copy(alpha = if (isLiveTalkEnabled) 0.9f else 0.45f),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable(onClick = onToggleLiveTalk)
                    .padding(horizontal = 12.dp)
                    .testTag("live_talk_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = liveColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = stringResource(
                        if (isLiveTalkEnabled) R.string.live_talk_on else R.string.live_talk_off
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLiveTalkEnabled) liveColor else CyberTextPrimary
                )
            }
        }
    }
}
