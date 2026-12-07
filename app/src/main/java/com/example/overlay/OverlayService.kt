package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ai.ChatTurn
import com.example.ai.GeminiRestClient
import com.example.commands.CommandResult
import com.example.commands.VoiceCommandProcessor
import com.example.data.MayaSettingsStore
import com.example.voice.MayaSpeechEngine
import com.example.voice.MayaVoiceRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class OverlayService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var miniOrbView: MayaMiniOrbView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private lateinit var settingsStore: MayaSettingsStore
    private lateinit var commandProcessor: VoiceCommandProcessor
    private val geminiClient = GeminiRestClient()
    private val chatHistory = mutableListOf<ChatTurn>()

    private var speechEngine: MayaSpeechEngine? = null
    private var voiceRecognizer: MayaVoiceRecognizer? = null
    private var currentState: MiniOrbState = MiniOrbState.IDLE

    override fun onCreate() {
        super.onCreate()
        settingsStore = MayaSettingsStore.getInstance(this)
        commandProcessor = VoiceCommandProcessor(this)

        speechEngine = MayaSpeechEngine(
            context = this,
            onAmplitude = { amp -> miniOrbView?.setAmplitude(amp) },
            onSpeakingStarted = { updateOrbState(MiniOrbState.SPEAKING) },
            onSpeakingFinished = { updateOrbState(MiniOrbState.IDLE) }
        )

        voiceRecognizer = MayaVoiceRecognizer(
            context = this,
            onReady = { updateOrbState(MiniOrbState.LISTENING) },
            onRmsNormalized = { amp -> miniOrbView?.setAmplitude(amp) },
            onPartialResult = {},
            onFinalResult = { transcript -> handleVoiceInput(transcript) },
            onError = { _, _ -> updateOrbState(MiniOrbState.IDLE) }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely()
        showFloatingMiniOrb()
        _isRunning.value = true

        serviceScope.launch {
            settingsStore.settings.collect { settings ->
                miniOrbView?.loadAvatar(settings.avatarPath)
            }
        }

        return START_STICKY
    }

    private fun startForegroundSafely() {
        createNotificationChannel()
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "बंद करें", stopPending)
            .build()

        val hasMicPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPermission) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingMiniOrb() {
        if (miniOrbView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val orbSizePx = (86f * density).toInt()
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            orbSizePx,
            orbSizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (14f * density).toInt()
            y = (220f * density).toInt()
        }
        layoutParams = params

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val orb = MayaMiniOrbView(this).apply {
            contentDescription = getString(R.string.orb_cd)
            loadAvatar(settingsStore.settings.value.avatarPath)

            var initialX = 0
            var initialY = 0
            var downRawX = 0f
            var downRawY = 0f
            var downTime = 0L
            var isDragging = false

            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        downTime = System.currentTimeMillis()
                        isDragging = false
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            isDragging = true
                        }
                        if (isDragging) {
                            // Gravity is TOP|END, so moving left increases x
                            params.x = (initialX - dx).coerceAtLeast(0)
                            params.y = (initialY + dy).coerceAtLeast(0)
                            runCatching { wm.updateViewLayout(this, params) }
                        }
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        val pressDuration = System.currentTimeMillis() - downTime
                        if (!isDragging) {
                            if (pressDuration >= 550L) {
                                openMainApp()
                            } else {
                                onOrbTapped()
                            }
                        }
                        true
                    }

                    else -> false
                }
            }
        }

        miniOrbView = orb
        runCatching { wm.addView(orb, params) }
    }

    private fun onOrbTapped() {
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            openMainApp()
            return
        }

        when (currentState) {
            MiniOrbState.LISTENING -> {
                voiceRecognizer?.stopListening()
                updateOrbState(MiniOrbState.IDLE)
            }
            MiniOrbState.SPEAKING -> {
                speechEngine?.stopSpeaking(notifyFinished = false)
                voiceRecognizer?.startListening()
            }
            MiniOrbState.THINKING -> Unit
            MiniOrbState.IDLE -> {
                voiceRecognizer?.startListening()
            }
        }
    }

    private fun handleVoiceInput(transcript: String) {
        updateOrbState(MiniOrbState.THINKING)
        val settings = settingsStore.settings.value

        when (val cmd = commandProcessor.process(transcript)) {
            is CommandResult.Handled -> {
                speechEngine?.speak(cmd.spokenReply, settings.elevenLabsApiKey, settings.elevenLabsVoiceId)
                return
            }
            is CommandResult.NeedsContactsPermission -> {
                speechEngine?.speak(cmd.spokenPrompt, settings.elevenLabsApiKey, settings.elevenLabsVoiceId)
                openMainApp()
                return
            }
            CommandResult.NotHandled -> Unit
        }

        if (settings.geminiApiKey.isBlank()) {
            speechEngine?.speak(
                getString(R.string.gemini_key_missing),
                settings.elevenLabsApiKey,
                settings.elevenLabsVoiceId
            )
            return
        }

        serviceScope.launch {
            val savedMemories = com.example.data.MayaLocalRepository.getInstance(this@OverlayService)
                .memories.value.map { it.text }
            val result = geminiClient.askMaya(
                apiKey = settings.geminiApiKey,
                userPrompt = transcript,
                history = chatHistory,
                memories = savedMemories
            )
            result.onSuccess { reply ->
                chatHistory.add(ChatTurn("user", transcript))
                chatHistory.add(ChatTurn("model", reply))
                if (chatHistory.size > 12) chatHistory.removeAt(0)
                speechEngine?.speak(reply, settings.elevenLabsApiKey, settings.elevenLabsVoiceId)
            }.onFailure { err ->
                speechEngine?.speak(
                    err.message ?: "अभी जवाब नहीं मिल सका।",
                    settings.elevenLabsApiKey,
                    settings.elevenLabsVoiceId
                )
            }
        }
    }

    private fun updateOrbState(state: MiniOrbState) {
        currentState = state
        miniOrbView?.setOrbState(state)
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(intent) }
    }

    override fun onDestroy() {
        _isRunning.value = false
        voiceRecognizer?.destroy()
        speechEngine?.release()
        miniOrbView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        miniOrbView = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "maya_mini_orb_channel"
        private const val NOTIFICATION_ID = 7071
        const val ACTION_STOP = "com.akshay.maya.cyberorb.STOP_OVERLAY"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }
    }
}
