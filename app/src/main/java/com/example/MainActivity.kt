package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.overlay.OverlayService
import com.example.scheduler.ScheduledTaskReceiver
import com.example.ui.MayaHomeScreen
import com.example.ui.MayaViewModel
import com.example.ui.components.MayaSettingsSheet
import com.example.ui.theme.MayaTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val viewModel: MayaViewModel by viewModels()
    private val assistWakeTrigger = mutableStateOf(0)
    private var pendingCameraUri: Uri? = null

    private val taskTriggeredReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val taskId = intent?.getStringExtra(ScheduledTaskReceiver.EXTRA_TASK_ID) ?: return
            viewModel.onTaskTriggeredFromReceiver(taskId)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        ContextCompat.registerReceiver(
            this,
            taskTriggeredReceiver,
            IntentFilter(ScheduledTaskReceiver.ACTION_TASK_TRIGGERED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        if (intent?.action == Intent.ACTION_ASSIST) {
            assistWakeTrigger.value += 1
        }

        setContent {
            MayaTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var showSettings by remember { mutableStateOf(false) }
                var pendingActionAfterMic by remember { mutableStateOf<(() -> Unit)?>(null) }

                val hasMicPermission = {
                    ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        val next = pendingActionAfterMic
                        pendingActionAfterMic = null
                        next?.invoke()
                    } else {
                        pendingActionAfterMic = null
                        viewModel.postNotice(getString(R.string.mic_permission_needed))
                    }
                }

                val contactsPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    viewModel.onContactsPermissionResult(granted)
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { _ ->
                    if (Settings.canDrawOverlays(this)) {
                        OverlayService.start(this)
                    }
                }

                // Zero-permission Android Photo Picker for Maya Orb Avatar
                val avatarPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) viewModel.onAvatarSelected(uri)
                }

                // Zero-permission Android Photo Picker for Gemini Vision Chat Attachment
                val visionGalleryLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) viewModel.onAttachImageUri(uri)
                }

                // System Camera Capture via FileProvider for Gemini Vision
                val visionCameraLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.TakePicture()
                ) { success ->
                    val captured = pendingCameraUri
                    pendingCameraUri = null
                    if (success && captured != null) {
                        viewModel.onAttachImageUri(captured)
                    }
                }

                // Zero-permission SAF ZIP Saver for GitHub Project Export
                val zipExportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/zip")
                ) { uri ->
                    if (uri != null) viewModel.exportGitHubProjectZip(uri)
                }

                LaunchedEffect(uiState.pendingContactQuery) {
                    if (uiState.pendingContactQuery != null) {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                }

                LaunchedEffect(assistWakeTrigger.value) {
                    if (assistWakeTrigger.value > 0) {
                        if (hasMicPermission()) {
                            viewModel.wakeFromAssistIntent(true)
                        } else {
                            pendingActionAfterMic = { viewModel.wakeFromAssistIntent(true) }
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }

                MayaHomeScreen(
                    uiState = uiState,
                    onOrbTap = {
                        viewModel.onOrbTapped(
                            hasMicPermission = hasMicPermission(),
                            requestMicPermission = {
                                pendingActionAfterMic = { viewModel.onOrbTapped(true) {} }
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        )
                    },
                    onInputTextChange = viewModel::onInputTextChanged,
                    onPickGalleryPhoto = {
                        visionGalleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onCaptureCameraPhoto = {
                        val photoUri = createCameraTempUri()
                        if (photoUri != null) {
                            pendingCameraUri = photoUri
                            visionCameraLauncher.launch(photoUri)
                        }
                    },
                    onClearAttachment = viewModel::clearAttachedImage,
                    onToggleDictation = {
                        viewModel.toggleVoiceDictation(
                            hasMicPermission = hasMicPermission(),
                            requestMicPermission = {
                                pendingActionAfterMic = { viewModel.toggleVoiceDictation(true) {} }
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        )
                    },
                    onSend = viewModel::sendCurrentInput,
                    onToggleLiveTalk = {
                        viewModel.toggleLiveTalk(
                            hasMicPermission = hasMicPermission(),
                            requestMicPermission = {
                                pendingActionAfterMic = { viewModel.toggleLiveTalk(true) {} }
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        )
                    },
                    onOpenSettings = { showSettings = true },
                    onNewChat = viewModel::startNewChat,
                    onSelectSession = viewModel::selectChat,
                    onDeleteSession = viewModel::deleteChat,
                    onReplaySpeech = viewModel::replayMessageSpeech,
                    onRunTaskNow = viewModel::runScheduledTaskNow,
                    onCancelTask = viewModel::cancelScheduledTask,
                    onNoticeShown = viewModel::clearNotice
                )

                if (showSettings) {
                    MayaSettingsSheet(
                        settings = uiState.settings,
                        memories = uiState.memories,
                        isOverlayRunning = uiState.isOverlayRunning,
                        isExportingZip = uiState.isExportingZip,
                        onDismiss = { showSettings = false },
                        onPickPhoto = {
                            avatarPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onResetPhoto = { viewModel.resetAvatar() },
                        onSaveKeys = { gemini, eleven, voice, wake ->
                            viewModel.saveSettings(gemini, eleven, voice, wake)
                        },
                        onAddMemory = viewModel::addManualMemory,
                        onDeleteMemory = viewModel::deleteMemory,
                        onOpenDefaultAssistantSettings = { openDefaultAssistantSettings() },
                        onToggleFloatingOrb = {
                            if (uiState.isOverlayRunning) {
                                OverlayService.stop(this)
                            } else if (!Settings.canDrawOverlays(this)) {
                                openOverlayPermissionSettings()
                            } else if (!hasMicPermission()) {
                                pendingActionAfterMic = {
                                    startOverlayWithNotificationCheck(notificationPermissionLauncher::launch)
                                }
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                startOverlayWithNotificationCheck(notificationPermissionLauncher::launch)
                            }
                        },
                        onExportGitHubZip = {
                            zipExportLauncher.launch("Maya-CyberOrb-GitHub-Project.zip")
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(taskTriggeredReceiver) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST) {
            assistWakeTrigger.value += 1
        }
    }

    private fun createCameraTempUri(): Uri? {
        return runCatching {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(dir, "maya_cam_${System.currentTimeMillis()}.jpg")
            FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", photoFile)
        }.getOrNull()
    }

    private fun startOverlayWithNotificationCheck(requestNotificationPerm: (String) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPerm(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            OverlayService.start(this)
        }
    }

    private fun openDefaultAssistantSettings() {
        val primary = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        val fallback = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        val launched = runCatching { startActivity(primary) }.isSuccess ||
            runCatching { startActivity(fallback) }.isSuccess ||
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }.isSuccess
        if (!launched) {
            viewModel.postNotice("Default Assistant सेटिंग्स नहीं खोली जा सकीं")
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(intent) }
        viewModel.postNotice("कृपया 'Display over other apps' अनुमति ऑन करें, फिर Mini-Orb चालू करें")
    }
}
