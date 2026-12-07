package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.ChatTurn
import com.example.ai.GeminiRestClient
import com.example.commands.CommandResult
import com.example.commands.VoiceCommandProcessor
import com.example.data.ChatMessage
import com.example.data.ChatSession
import com.example.data.MayaLocalRepository
import com.example.data.MayaSettings
import com.example.data.MayaSettingsStore
import com.example.data.PersonalMemory
import com.example.data.ScheduledTask
import com.example.data.TaskStatus
import com.example.export.GitHubProjectExporter
import com.example.overlay.OverlayService
import com.example.scheduler.ScheduledTaskManager
import com.example.voice.MayaSpeechEngine
import com.example.voice.MayaVoiceRecognizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class MayaOrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

data class MayaUiState(
    val orbState: MayaOrbState = MayaOrbState.IDLE,
    val amplitude: Float = 0f,
    val liveSubtitle: String = "",
    val isLiveTalkEnabled: Boolean = false,
    val isDictating: Boolean = false,
    val inputText: String = "",
    val attachedImagePath: String? = null,
    val attachedImageBase64: String? = null,
    val activeSessionId: String = "",
    val sessions: List<ChatSession> = emptyList(),
    val memories: List<PersonalMemory> = emptyList(),
    val tasksById: Map<String, ScheduledTask> = emptyMap(),
    val nowMillis: Long = System.currentTimeMillis(),
    val settings: MayaSettings = MayaSettings(),
    val isOverlayRunning: Boolean = false,
    val isExportingZip: Boolean = false,
    val pendingContactQuery: String? = null,
    val statusNotice: String? = null
) {
    val activeMessages: List<ChatMessage>
        get() = sessions.firstOrNull { it.id == activeSessionId }?.messages.orEmpty()
}

class MayaViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val settingsStore = MayaSettingsStore.getInstance(appContext)
    private val localRepo = MayaLocalRepository.getInstance(appContext)
    private val commandProcessor = VoiceCommandProcessor(appContext)
    private val taskManager = ScheduledTaskManager(appContext)
    private val geminiClient = GeminiRestClient()

    private val initialSession: ChatSession =
        localRepo.sessions.value.firstOrNull() ?: localRepo.createNewSession()

    private val _uiState = MutableStateFlow(
        MayaUiState(
            liveSubtitle = appContext.getString(R.string.subtitle_idle),
            activeSessionId = initialSession.id,
            sessions = localRepo.sessions.value,
            memories = localRepo.memories.value,
            tasksById = localRepo.tasks.value.associateBy { it.id },
            settings = settingsStore.settings.value,
            isOverlayRunning = OverlayService.isRunning.value
        )
    )
    val uiState: StateFlow<MayaUiState> = _uiState.asStateFlow()

    private var liveLoopRestartJob: Job? = null
    private var aiJob: Job? = null
    private var dictationBaseText: String = ""

    private val speechEngine = MayaSpeechEngine(
        context = appContext,
        onAmplitude = { amp -> _uiState.update { it.copy(amplitude = amp) } },
        onSpeakingStarted = { _uiState.update { it.copy(orbState = MayaOrbState.SPEAKING) } },
        onSpeakingFinished = {
            _uiState.update { it.copy(orbState = MayaOrbState.IDLE, amplitude = 0f) }
            if (_uiState.value.isLiveTalkEnabled) {
                scheduleLiveTalkResume(450L)
            }
        }
    )

    private val voiceRecognizer = MayaVoiceRecognizer(
        context = appContext,
        onReady = {
            val dictating = _uiState.value.isDictating
            _uiState.update {
                it.copy(
                    orbState = MayaOrbState.LISTENING,
                    liveSubtitle = appContext.getString(
                        if (dictating) R.string.subtitle_dictating else R.string.subtitle_listening
                    )
                )
            }
        },
        onRmsNormalized = { rms -> _uiState.update { it.copy(amplitude = rms) } },
        onPartialResult = { partial ->
            if (_uiState.value.isDictating) {
                val combined = mergeDictation(dictationBaseText, partial)
                _uiState.update { it.copy(inputText = combined, liveSubtitle = partial) }
            } else {
                _uiState.update { it.copy(liveSubtitle = partial) }
            }
        },
        onFinalResult = { transcript ->
            if (_uiState.value.isDictating) {
                val combined = mergeDictation(dictationBaseText, transcript)
                _uiState.update {
                    it.copy(
                        isDictating = false,
                        orbState = MayaOrbState.IDLE,
                        amplitude = 0f,
                        inputText = combined,
                        liveSubtitle = appContext.getString(R.string.subtitle_idle)
                    )
                }
            } else {
                handleLiveVoiceTranscript(transcript)
            }
        },
        onError = { _, isFatal ->
            val wasDictating = _uiState.value.isDictating
            _uiState.update {
                it.copy(
                    orbState = MayaOrbState.IDLE,
                    amplitude = 0f,
                    isDictating = false
                )
            }
            if (!wasDictating && _uiState.value.isLiveTalkEnabled && !isFatal) {
                scheduleLiveTalkResume(650L)
            } else if (isFatal && !wasDictating) {
                _uiState.update {
                    it.copy(
                        isLiveTalkEnabled = false,
                        liveSubtitle = appContext.getString(R.string.subtitle_idle)
                    )
                }
            }
        }
    )

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { latest ->
                _uiState.update { it.copy(settings = latest) }
            }
        }
        viewModelScope.launch {
            localRepo.sessions.collect { latestSessions ->
                val currentActive = _uiState.value.activeSessionId
                val resolvedActive = if (latestSessions.any { it.id == currentActive }) {
                    currentActive
                } else {
                    latestSessions.firstOrNull()?.id ?: localRepo.createNewSession().id
                }
                _uiState.update {
                    it.copy(
                        sessions = latestSessions,
                        activeSessionId = resolvedActive
                    )
                }
            }
        }
        viewModelScope.launch {
            localRepo.memories.collect { latestMemories ->
                _uiState.update { it.copy(memories = latestMemories) }
            }
        }
        viewModelScope.launch {
            localRepo.tasks.collect { latestTasks ->
                _uiState.update { it.copy(tasksById = latestTasks.associateBy { t -> t.id }) }
            }
        }
        viewModelScope.launch {
            OverlayService.isRunning.collect { running ->
                _uiState.update { it.copy(isOverlayRunning = running) }
            }
        }

        // 1-second live countdown ticker for scheduled action cards & foreground auto-execution
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val pendingTasks = _uiState.value.tasksById.values.filter { it.status == TaskStatus.PENDING }
                if (pendingTasks.isNotEmpty()) {
                    _uiState.update { it.copy(nowMillis = now) }
                    pendingTasks.filter { it.triggerAtMillis <= now }.forEach { dueTask ->
                        triggerScheduledTaskInForeground(dueTask)
                    }
                }
                delay(1000L)
            }
        }
    }

    // --- Input Bar & Multimodal Attachments ---

    fun onInputTextChanged(newText: String) {
        _uiState.update { it.copy(inputText = newText) }
    }

    fun onAttachImageUri(uri: Uri) {
        viewModelScope.launch {
            val result = localRepo.saveAttachmentAndEncodeBase64(uri)
            if (result != null) {
                _uiState.update {
                    it.copy(
                        attachedImagePath = result.first,
                        attachedImageBase64 = result.second
                    )
                }
            } else {
                postNotice("फ़ोटो लोड नहीं हो सकी")
            }
        }
    }

    fun clearAttachedImage() {
        _uiState.update { it.copy(attachedImagePath = null, attachedImageBase64 = null) }
    }

    fun toggleVoiceDictation(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        vibratePulse(28L)
        liveLoopRestartJob?.cancel()

        if (_uiState.value.isDictating) {
            voiceRecognizer.stopListening()
            _uiState.update { it.copy(isDictating = false, orbState = MayaOrbState.IDLE, amplitude = 0f) }
            return
        }

        speechEngine.stopSpeaking(notifyFinished = false)
        dictationBaseText = _uiState.value.inputText.trim()
        _uiState.update {
            it.copy(
                isLiveTalkEnabled = false,
                isDictating = true
            )
        }
        voiceRecognizer.startListening()
    }

    fun sendCurrentInput() {
        val state = _uiState.value
        val text = state.inputText.trim()
        val imgPath = state.attachedImagePath
        val imgBase64 = state.attachedImageBase64
        if (text.isBlank() && imgPath == null) return

        if (state.isDictating) {
            voiceRecognizer.stopListening()
        }
        _uiState.update {
            it.copy(
                inputText = "",
                attachedImagePath = null,
                attachedImageBase64 = null,
                isDictating = false
            )
        }
        submitUserMessage(
            userText = text,
            imagePath = imgPath,
            imageBase64 = imgBase64
        )
    }

    // --- Orb Tap, Live Talk & Assist ---

    fun onOrbTapped(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        if (!hasMicPermission) {
            requestMicPermission()
            return
        }
        vibratePulse(30L)
        liveLoopRestartJob?.cancel()

        when (_uiState.value.orbState) {
            MayaOrbState.LISTENING -> {
                voiceRecognizer.stopListening()
                _uiState.update {
                    it.copy(
                        orbState = MayaOrbState.IDLE,
                        isDictating = false,
                        amplitude = 0f,
                        liveSubtitle = appContext.getString(R.string.subtitle_idle)
                    )
                }
            }

            MayaOrbState.SPEAKING -> {
                speechEngine.stopSpeaking(notifyFinished = false)
                _uiState.update { it.copy(isDictating = false) }
                voiceRecognizer.startListening()
            }

            MayaOrbState.THINKING -> {
                aiJob?.cancel()
                _uiState.update { it.copy(orbState = MayaOrbState.IDLE, amplitude = 0f) }
            }

            MayaOrbState.IDLE -> {
                _uiState.update { it.copy(isDictating = false) }
                voiceRecognizer.startListening()
            }
        }
    }

    fun toggleLiveTalk(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
        val nextEnabled = !_uiState.value.isLiveTalkEnabled
        if (nextEnabled && !hasMicPermission) {
            requestMicPermission()
            return
        }
        vibratePulse(35L)
        liveLoopRestartJob?.cancel()
        _uiState.update { it.copy(isLiveTalkEnabled = nextEnabled, isDictating = false) }

        if (nextEnabled) {
            speechEngine.stopSpeaking(notifyFinished = false)
            voiceRecognizer.startListening()
        } else {
            voiceRecognizer.stopListening()
            speechEngine.stopSpeaking(notifyFinished = false)
            _uiState.update {
                it.copy(
                    orbState = MayaOrbState.IDLE,
                    amplitude = 0f,
                    liveSubtitle = appContext.getString(R.string.subtitle_idle)
                )
            }
        }
    }

    fun wakeFromAssistIntent(hasMicPermission: Boolean) {
        if (!hasMicPermission) return
        vibratePulse(45L)
        liveLoopRestartJob?.cancel()
        speechEngine.stopSpeaking(notifyFinished = false)
        _uiState.update { it.copy(isLiveTalkEnabled = true, isDictating = false) }
        voiceRecognizer.startListening()
    }

    private fun handleLiveVoiceTranscript(rawTranscript: String) {
        val cleaned = rawTranscript.trim()
        if (cleaned.isEmpty()) {
            if (_uiState.value.isLiveTalkEnabled) scheduleLiveTalkResume(500L)
            return
        }

        val wakeWords = _uiState.value.settings.wakeWords
        val lower = cleaned.lowercase()
        val matchedWake = wakeWords.firstOrNull { w -> lower == w || lower.startsWith("$w ") }
        if (matchedWake != null) {
            val remainder = cleaned.drop(matchedWake.length).trim(' ', ',', '।', '.')
            if (remainder.isBlank()) {
                vibratePulse(45L)
                speakReply("जी हाँ, मैं माया सुन रही हूँ। बताइए क्या करना है?")
                return
            }
            submitUserMessage(userText = remainder, imagePath = null, imageBase64 = null)
            return
        }

        if (_uiState.value.isLiveTalkEnabled &&
            (lower == "स्टॉप" || lower == "रुक जाओ" || lower == "बंद करो" || lower == "stop maya")
        ) {
            _uiState.update { it.copy(isLiveTalkEnabled = false) }
            speakReply("ठीक है, मैं शांत हो रही हूँ।")
            return
        }

        submitUserMessage(userText = cleaned, imagePath = null, imageBase64 = null)
    }

    // --- Core Multimodal Processing Pipeline ---

    private fun submitUserMessage(
        userText: String,
        imagePath: String?,
        imageBase64: String?
    ) {
        val sessionId = _uiState.value.activeSessionId
        val displayPrompt = userText.ifBlank { "इस फ़ोटो का विश्लेषण करो" }
        val userMsg = ChatMessage(
            isUser = true,
            text = displayPrompt,
            imagePath = imagePath
        )
        localRepo.appendMessage(sessionId, userMsg)
        _uiState.update { it.copy(liveSubtitle = displayPrompt, amplitude = 0f) }

        // 1. Check Smart Delayed Task Scheduler ("5 मिनट बाद पापा जी को कॉल लगाओ")
        if (imagePath == null && userText.isNotBlank()) {
            taskManager.parseDelayedCommand(userText)?.let { parsed ->
                localRepo.saveTask(parsed.task)
                taskManager.scheduleAlarm(parsed.task)
                localRepo.appendMessage(
                    sessionId,
                    ChatMessage(
                        isUser = false,
                        text = parsed.confirmationReply,
                        scheduledTaskId = parsed.task.id
                    )
                )
                speakReply(parsed.confirmationReply)
                return
            }
        }

        // 2. Check Personal Memory Auto-Save ("याद रखना कि ...")
        val detectedMemory = if (userText.isNotBlank()) localRepo.extractAutoMemory(userText) else null
        var memoryBadge: String? = null
        if (detectedMemory != null) {
            localRepo.addMemory(detectedMemory)
            memoryBadge = "याद सेव हुई: $detectedMemory"
            val lower = userText.lowercase()
            val isExplicitMemoryOnly = lower.startsWith("याद रख") || lower.startsWith("yaad rakh") ||
                lower.startsWith("remember") || lower.startsWith("मेमोरी में") || lower.startsWith("don't forget")
            if (isExplicitMemoryOnly && imagePath == null) {
                val reply = "ठीक है, मैंने इसे अपनी स्थायी मेमोरी में सेव कर लिया है — मैं हमेशा याद रखूँगी: $detectedMemory।"
                localRepo.appendMessage(
                    sessionId,
                    ChatMessage(isUser = false, text = reply, memorySavedNote = memoryBadge)
                )
                speakReply(reply)
                return
            }
        }

        // 3. Check Immediate Native Android Voice Commands (only when no photo attached)
        if (imagePath == null && userText.isNotBlank()) {
            when (val cmd = commandProcessor.process(userText)) {
                is CommandResult.Handled -> {
                    localRepo.appendMessage(
                        sessionId,
                        ChatMessage(isUser = false, text = cmd.spokenReply, memorySavedNote = memoryBadge)
                    )
                    speakReply(cmd.spokenReply)
                    return
                }

                is CommandResult.NeedsContactsPermission -> {
                    _uiState.update { it.copy(pendingContactQuery = cmd.originalQuery) }
                    localRepo.appendMessage(
                        sessionId,
                        ChatMessage(isUser = false, text = cmd.spokenPrompt)
                    )
                    speakReply(cmd.spokenPrompt)
                    return
                }

                CommandResult.NotHandled -> Unit
            }
        }

        // 4. Call Gemini 2.5 Flash REST API (Text + Vision + Saved Memories, Zero Firebase)
        val apiKey = _uiState.value.settings.geminiApiKey
        if (apiKey.isBlank()) {
            val missingMsg = appContext.getString(R.string.gemini_key_missing)
            localRepo.appendMessage(
                sessionId,
                ChatMessage(isUser = false, text = missingMsg, memorySavedNote = memoryBadge)
            )
            speakReply(missingMsg)
            return
        }

        _uiState.update {
            it.copy(
                orbState = MayaOrbState.THINKING,
                liveSubtitle = appContext.getString(R.string.subtitle_thinking)
            )
        }

        val priorHistory = _uiState.value.activeMessages
            .dropLast(1)
            .takeLast(12)
            .map { ChatTurn(role = if (it.isUser) "user" else "model", text = it.text) }
        val savedMemoryTexts = _uiState.value.memories.map { it.text }

        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            val resolvedBase64 = imageBase64 ?: imagePath?.let { localRepo.encodeLocalImageToBase64(it) }
            val result = geminiClient.askMaya(
                apiKey = apiKey,
                userPrompt = displayPrompt,
                history = priorHistory,
                memories = savedMemoryTexts,
                imageBase64 = resolvedBase64
            )
            result.onSuccess { reply ->
                localRepo.appendMessage(
                    sessionId,
                    ChatMessage(isUser = false, text = reply, memorySavedNote = memoryBadge)
                )
                speakReply(reply)
            }.onFailure { err ->
                val message = err.message ?: "अभी जवाब नहीं मिल सका।"
                localRepo.appendMessage(
                    sessionId,
                    ChatMessage(isUser = false, text = message, memorySavedNote = memoryBadge)
                )
                speakReply(message)
            }
        }
    }

    // --- Scheduled Task Actions ---

    private fun triggerScheduledTaskInForeground(task: ScheduledTask) {
        if (task.status != TaskStatus.PENDING) return
        localRepo.updateTaskStatus(task.id, TaskStatus.EXECUTED)
        taskManager.cancelAlarm(task)
        vibratePulse(120L)
        val spoken = taskManager.executeNow(task)
        localRepo.appendMessage(
            _uiState.value.activeSessionId,
            ChatMessage(isUser = false, text = spoken)
        )
        speakReply(spoken)
    }

    fun runScheduledTaskNow(taskId: String) {
        val task = _uiState.value.tasksById[taskId] ?: return
        triggerScheduledTaskInForeground(task)
    }

    fun cancelScheduledTask(taskId: String) {
        val task = _uiState.value.tasksById[taskId] ?: return
        taskManager.cancelAlarm(task)
        localRepo.updateTaskStatus(taskId, TaskStatus.CANCELLED)
        postNotice("शेड्यूल टास्क रद्द कर दिया गया")
    }

    fun onTaskTriggeredFromReceiver(taskId: String) {
        val task = localRepo.getTaskById(taskId) ?: return
        vibratePulse(100L)
        val spoken = taskManager.executeNow(task)
        speakReply(spoken)
    }

    // --- Chat History & Memory Vault Controls ---

    fun startNewChat() {
        val fresh = localRepo.createNewSession()
        _uiState.update {
            it.copy(
                activeSessionId = fresh.id,
                liveSubtitle = appContext.getString(R.string.subtitle_idle)
            )
        }
    }

    fun selectChat(sessionId: String) {
        _uiState.update { it.copy(activeSessionId = sessionId) }
    }

    fun deleteChat(sessionId: String) {
        localRepo.deleteSession(sessionId)
        if (localRepo.sessions.value.isEmpty()) {
            val fresh = localRepo.createNewSession()
            _uiState.update { it.copy(activeSessionId = fresh.id) }
        }
    }

    fun addManualMemory(text: String) {
        if (localRepo.addMemory(text) != null) {
            postNotice("मेमोरी सेव हो गई")
        }
    }

    fun deleteMemory(memoryId: String) {
        localRepo.deleteMemory(memoryId)
    }

    // --- Permissions, Speech, Settings & Export ---

    fun onContactsPermissionResult(granted: Boolean) {
        val pending = _uiState.value.pendingContactQuery ?: return
        _uiState.update { it.copy(pendingContactQuery = null) }
        if (granted) {
            submitUserMessage(pending, null, null)
        } else {
            speakReply(appContext.getString(R.string.contacts_permission_needed))
        }
    }

    fun replayMessageSpeech(text: String) {
        speakReply(text)
    }

    private fun speakReply(reply: String) {
        val currentSettings = _uiState.value.settings
        _uiState.update { it.copy(liveSubtitle = reply) }
        speechEngine.speak(
            text = reply,
            elevenLabsApiKey = currentSettings.elevenLabsApiKey,
            voiceId = currentSettings.elevenLabsVoiceId
        )
    }

    private fun scheduleLiveTalkResume(delayMs: Long) {
        liveLoopRestartJob?.cancel()
        liveLoopRestartJob = viewModelScope.launch {
            delay(delayMs)
            if (_uiState.value.isLiveTalkEnabled &&
                _uiState.value.orbState == MayaOrbState.IDLE &&
                !_uiState.value.isDictating
            ) {
                voiceRecognizer.startListening()
            }
        }
    }

    fun saveSettings(
        geminiKey: String,
        elevenLabsKey: String,
        voiceId: String,
        wakeWords: String
    ) {
        settingsStore.saveKeysAndPersonality(
            geminiApiKey = geminiKey,
            elevenLabsApiKey = elevenLabsKey,
            elevenLabsVoiceId = voiceId,
            wakeWordsRaw = wakeWords
        )
        postNotice(appContext.getString(R.string.settings_saved_msg))
    }

    fun onAvatarSelected(uri: Uri) {
        viewModelScope.launch {
            if (settingsStore.saveAvatarFromUri(uri)) {
                postNotice("माया का नया अवतार अपडेट हो गया")
            }
        }
    }

    fun resetAvatar() {
        settingsStore.resetAvatar()
        postNotice("डिफ़ॉल्ट साइबर अवतार वापस सेट हो गया")
    }

    fun exportGitHubProjectZip(destinationUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingZip = true) }
            val result = GitHubProjectExporter.exportToUri(appContext, destinationUri)
            _uiState.update { it.copy(isExportingZip = false) }
            if (result.isSuccess) {
                postNotice(appContext.getString(R.string.export_success))
            } else {
                postNotice(appContext.getString(R.string.export_error))
            }
        }
    }

    fun postNotice(message: String) {
        _uiState.update { it.copy(statusNotice = message) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    private fun mergeDictation(base: String, spoken: String): String {
        val s = spoken.trim()
        if (base.isBlank()) return s
        if (s.isBlank()) return base
        return "$base $s"
    }

    private fun vibratePulse(durationMs: Long) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        }
    }

    override fun onCleared() {
        liveLoopRestartJob?.cancel()
        aiJob?.cancel()
        voiceRecognizer.destroy()
        speechEngine.release()
        super.onCleared()
    }
}
