package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sin

class MayaSpeechEngine(
    context: Context,
    private val onAmplitude: (Float) -> Unit,
    private val onSpeakingStarted: () -> Unit,
    private val onSpeakingFinished: () -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var pendingTtsText: String? = null

    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var pulseJob: Job? = null
    private var speakJob: Job? = null

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                configureFemaleTts(isHindi = true)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            onSpeakingStarted()
                            startSyntheticSpeechPulse()
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            stopPulse()
                            onAmplitude(0f)
                            onSpeakingFinished()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            stopPulse()
                            onAmplitude(0f)
                            onSpeakingFinished()
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post {
                            stopPulse()
                            onAmplitude(0f)
                            onSpeakingFinished()
                        }
                    }
                })
                pendingTtsText?.let { queued ->
                    pendingTtsText = null
                    speakWithOfflineTts(queued)
                }
            }
        }
    }

    fun speak(
        text: String,
        elevenLabsApiKey: String,
        voiceId: String
    ) {
        stopSpeaking(notifyFinished = false)
        val cleanText = text.trim()
        if (cleanText.isBlank()) {
            onSpeakingFinished()
            return
        }

        val apiKey = elevenLabsApiKey.trim()
        if (apiKey.isBlank()) {
            speakWithOfflineTts(cleanText)
            return
        }

        speakJob = scope.launch {
            val audioFile = fetchElevenLabsAudio(cleanText, apiKey, voiceId.trim())
            if (audioFile != null && audioFile.exists() && audioFile.length() > 256L) {
                playAudioFile(audioFile)
            } else {
                // Auto-fallback to offline Hindi/English female TTS
                speakWithOfflineTts(cleanText)
            }
        }
    }

    private suspend fun fetchElevenLabsAudio(
        text: String,
        apiKey: String,
        voiceId: String
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedVoice = voiceId.ifBlank { "EXAVITQu4vr4xnSDxMaL" }
            val url = "https://api.elevenlabs.io/v1/text-to-speech/$resolvedVoice"
            val payload = JSONObject().apply {
                put("text", text)
                put("model_id", "eleven_multilingual_v2")
                put(
                    "voice_settings",
                    JSONObject().apply {
                        put("stability", 0.45)
                        put("similarity_boost", 0.78)
                        put("style", 0.35)
                        put("use_speaker_boost", true)
                    }
                )
            }
            val request = Request.Builder()
                .url(url)
                .header("xi-api-key", apiKey)
                .header("Accept", "audio/mpeg")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val bytes = response.body?.bytes() ?: return@withContext null
                val outFile = File(appContext.cacheDir, "maya_elevenlabs_tts.mp3")
                FileOutputStream(outFile).use { it.write(bytes) }
                outFile
            }
        }.getOrNull()
    }

    private fun playAudioFile(file: File) {
        try {
            releaseMediaPlayer()
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    onSpeakingStarted()
                    attachVisualizerOrPulse(mp.audioSessionId)
                    mp.start()
                }
                setOnCompletionListener {
                    releaseMediaPlayer()
                    stopPulse()
                    onAmplitude(0f)
                    onSpeakingFinished()
                }
                setOnErrorListener { _, _, _ ->
                    releaseMediaPlayer()
                    stopPulse()
                    onAmplitude(0f)
                    onSpeakingFinished()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (_: Exception) {
            releaseMediaPlayer()
            speakWithOfflineTts("")
            onSpeakingFinished()
        }
    }

    private fun attachVisualizerOrPulse(audioSessionId: Int) {
        val attached = runCatching {
            val viz = Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0]
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            v: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (waveform == null || waveform.isEmpty()) return
                            var sum = 0f
                            for (b in waveform) {
                                sum += abs((b.toInt() and 0xFF) - 128)
                            }
                            val avg = sum / waveform.size
                            val normalized = (avg / 44f).coerceIn(0.08f, 1f)
                            mainHandler.post { onAmplitude(normalized) }
                        }

                        override fun onFftDataCapture(
                            v: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) = Unit
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    true,
                    false
                )
                enabled = true
            }
            visualizer = viz
            true
        }.getOrDefault(false)

        if (!attached) {
            startSyntheticSpeechPulse()
        }
    }

    private fun speakWithOfflineTts(text: String) {
        if (text.isBlank()) return
        if (!isTtsReady) {
            pendingTtsText = text
            return
        }
        val containsDevanagari = text.any { ch -> ch in '\u0900'..'\u097F' }
        configureFemaleTts(isHindi = containsDevanagari)
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    private fun configureFemaleTts(isHindi: Boolean) {
        val engine = tts ?: return
        val targetLocale = if (isHindi) Locale("hi", "IN") else Locale("en", "IN")
        val langResult = engine.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }

        // Pick a sweet female voice if available on device
        runCatching {
            val voices = engine.voices.orEmpty()
            val langCode = if (isHindi) "hi" else "en"
            val preferred = voices
                .filter { it.locale.language.equals(langCode, ignoreCase = true) && !it.isNetworkConnectionRequired }
                .firstOrNull { voice ->
                    val name = voice.name.lowercase()
                    name.contains("female") || name.contains("hid") || name.contains("hie") ||
                        name.contains("iol") || name.contains("sfg") || name.contains("ind")
                }
                ?: voices.firstOrNull { it.locale.language.equals(langCode, ignoreCase = true) }
            if (preferred != null) {
                engine.voice = preferred
            }
        }

        // User-specified warm female vocal parameters
        engine.setPitch(1.15f)
        engine.setSpeechRate(1.02f)
    }

    private fun startSyntheticSpeechPulse() {
        stopPulse()
        pulseJob = scope.launch {
            var phase = 0.0
            while (isActive) {
                phase += 0.38
                val syllable = (0.5 + 0.5 * sin(phase)).toFloat()
                val harmonic = (0.5 + 0.5 * sin(phase * 2.37 + 0.9)).toFloat()
                val level = (0.24f + syllable * 0.48f + harmonic * 0.28f).coerceIn(0.15f, 1f)
                onAmplitude(level)
                delay(42L)
            }
        }
    }

    private fun stopPulse() {
        pulseJob?.cancel()
        pulseJob = null
    }

    fun stopSpeaking(notifyFinished: Boolean = false) {
        speakJob?.cancel()
        speakJob = null
        stopPulse()
        releaseMediaPlayer()
        tts?.stop()
        onAmplitude(0f)
        if (notifyFinished) {
            onSpeakingFinished()
        }
    }

    private fun releaseMediaPlayer() {
        runCatching {
            visualizer?.enabled = false
            visualizer?.release()
        }
        visualizer = null
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    fun release() {
        stopSpeaking(notifyFinished = false)
        tts?.shutdown()
        tts = null
    }
}
