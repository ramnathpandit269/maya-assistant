package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.MayaBottomInputBar
import com.example.ui.components.MayaChatArea
import com.example.ui.components.MayaCyberOrb
import com.example.ui.components.MayaHistoryDrawer
import com.example.ui.theme.CyberAmber
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.CyberBorder
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberSurface
import com.example.ui.theme.CyberSurfaceElevated
import com.example.ui.theme.CyberTextPrimary
import com.example.ui.theme.CyberVoid
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MayaHomeScreen(
    uiState: MayaUiState,
    onOrbTap: () -> Unit,
    onInputTextChange: (String) -> Unit,
    onPickGalleryPhoto: () -> Unit,
    onCaptureCameraPhoto: () -> Unit,
    onClearAttachment: () -> Unit,
    onToggleDictation: () -> Unit,
    onSend: () -> Unit,
    onToggleLiveTalk: () -> Unit,
    onOpenSettings: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onReplaySpeech: (String) -> Unit,
    onRunTaskNow: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onNoticeShown: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    var showAttachmentChooser by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusNotice) {
        val notice = uiState.statusNotice
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            onNoticeShown()
        }
    }

    val statusDotColor by animateColorAsState(
        targetValue = when (uiState.orbState) {
            MayaOrbState.IDLE -> CyberEmerald
            MayaOrbState.LISTENING -> CyberAmber
            MayaOrbState.THINKING -> CyberBlue
            MayaOrbState.SPEAKING -> CyberCyan
        },
        animationSpec = tween(250),
        label = "statusDotColor"
    )

    val orbHeight by animateDpAsState(
        targetValue = when {
            uiState.activeMessages.isEmpty() -> 210.dp
            uiState.isLiveTalkEnabled || uiState.orbState == MayaOrbState.SPEAKING || uiState.orbState == MayaOrbState.LISTENING -> 142.dp
            else -> 112.dp
        },
        animationSpec = tween(300),
        label = "adaptiveOrbHeight"
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MayaHistoryDrawer(
                sessions = uiState.sessions,
                activeSessionId = uiState.activeSessionId,
                onNewChat = {
                    onNewChat()
                    coroutineScope.launch { drawerState.close() }
                },
                onSelectSession = { id ->
                    onSelectSession(id)
                    coroutineScope.launch { drawerState.close() }
                },
                onDeleteSession = onDeleteSession
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CyberVoid)
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                CyberCyan.copy(alpha = 0.08f + uiState.amplitude * 0.07f),
                                CyberBlue.copy(alpha = 0.04f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.24f),
                            radius = size.minDimension * 0.78f
                        )
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Clean Gemini-Style Top Bar: [☰] History | Maya + Live Status Dot | [⚙] Settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { coroutineScope.launch { drawerState.open() } },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(CyberSurface.copy(alpha = 0.65f))
                            .border(1.dp, CyberBorder, CircleShape)
                            .testTag("history_drawer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = stringResource(R.string.history_cd),
                            tint = CyberCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            color = CyberTextPrimary
                        )
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(CyberSurface.copy(alpha = 0.65f))
                            .border(1.dp, CyberBorder, CircleShape)
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.settings_cd),
                            tint = CyberCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Compact Audio-Reactive Cyber Orb Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(orbHeight),
                    contentAlignment = Alignment.Center
                ) {
                    MayaCyberOrb(
                        orbState = uiState.orbState,
                        amplitude = uiState.amplitude,
                        avatarPath = uiState.settings.avatarPath,
                        avatarVersion = uiState.settings.avatarVersion,
                        onTap = onOrbTap,
                        modifier = Modifier.size(orbHeight)
                    )
                }

                // Scrollable Chat Area (Text, Vision Photos, Memory Badges & Live Scheduled Task Cards)
                MayaChatArea(
                    messages = uiState.activeMessages,
                    tasksById = uiState.tasksById,
                    nowMillis = uiState.nowMillis,
                    orbState = uiState.orbState,
                    liveSubtitle = uiState.liveSubtitle,
                    onReplaySpeech = onReplaySpeech,
                    onRunTaskNow = onRunTaskNow,
                    onCancelTask = onCancelTask,
                    modifier = Modifier.weight(1f)
                )

                // Gemini-Style Bottom Input Bar ([+] + Text + [🎤] Dictate + [➤] Send + [🎙️ Live])
                MayaBottomInputBar(
                    inputText = uiState.inputText,
                    attachedImagePath = uiState.attachedImagePath,
                    isDictating = uiState.isDictating,
                    isLiveTalkEnabled = uiState.isLiveTalkEnabled,
                    onInputChange = onInputTextChange,
                    onOpenAttachmentChooser = { showAttachmentChooser = true },
                    onClearAttachment = onClearAttachment,
                    onToggleDictation = onToggleDictation,
                    onSend = onSend,
                    onToggleLiveTalk = onToggleLiveTalk
                )
            }

            // Subtle Top Snackbar Host
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
            )
        }
    }

    // [+] Attachment Source Sheet (Gallery Photo Picker / Camera)
    if (showAttachmentChooser) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentChooser = false },
            containerColor = CyberSurface,
            contentColor = CyberTextPrimary,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        showAttachmentChooser = false
                        onPickGalleryPhoto()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("attach_gallery_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberSurfaceElevated,
                        contentColor = CyberCyan
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.attach_gallery), style = MaterialTheme.typography.titleMedium)
                }

                Button(
                    onClick = {
                        showAttachmentChooser = false
                        onCaptureCameraPhoto()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("attach_camera_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberSurfaceElevated,
                        contentColor = CyberCyan
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.attach_camera), style = MaterialTheme.typography.titleMedium)
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
