package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MayaSpeechController(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
    private val onStatusError: (String) -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private var liveModeActive = false
    private var isPausedForSpeech = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startSingleListening() {
        liveModeActive = false
        isPausedForSpeech = false
        startInternal()
    }

    fun startLiveMode() {
        liveModeActive = true
        isPausedForSpeech = false
        startInternal()
    }

    fun pauseForAssistantSpeech() {
        isPausedForSpeech = true
        stopInternal()
    }

    fun resumeLiveModeIfActive() {
        if (liveModeActive) {
            isPausedForSpeech = false
            mainHandler.postDelayed({
                if (liveModeActive && !isPausedForSpeech) {
                    startInternal()
                }
            }, 350L)
        }
    }

    fun stopAll() {
        liveModeActive = false
        isPausedForSpeech = false
        stopInternal()
    }

    private fun startInternal() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _isListening.value = false
                onStatusError("इस डिवाइस पर इन-बिल्ट Speech Recognizer उपलब्ध नहीं है।")
                return@post
            }

            destroyRecognizerInternal()
            _partialTranscript.value = ""

            val sr = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {
                    _isListening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Normalize typical Android rmsdB (-2f .. 10f) to 0f .. 1f
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _rmsLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _rmsLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    _partialTranscript.value = ""
                    if (liveModeActive && !isPausedForSpeech) {
                        val retryDelay = when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 900L
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 450L
                            else -> 1200L
                        }
                        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            liveModeActive = false
                            onStatusError("माइक परमिशन (RECORD_AUDIO) दें ताकि माया सुन सके।")
                        } else {
                            mainHandler.postDelayed({
                                if (liveModeActive && !isPausedForSpeech) {
                                    startInternal()
                                }
                            }, retryDelay)
                        }
                    } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        onStatusError("माइक परमिशन (RECORD_AUDIO) दें ताकि माया सुन सके।")
                    } else if (error != SpeechRecognizer.ERROR_CLIENT &&
                        error != SpeechRecognizer.ERROR_NO_MATCH &&
                        error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    ) {
                        onStatusError("आवाज़ सुनने में समस्या आई, कृपया दोबारा बोलें।")
                    }
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    _partialTranscript.value = ""

                    if (best.isNotBlank()) {
                        if (liveModeActive) {
                            isPausedForSpeech = true
                            val cleaned = stripWakeWordIfFollowedByCommand(best)
                            onFinalTranscript(cleaned)
                        } else {
                            onFinalTranscript(best)
                        }
                    } else if (liveModeActive && !isPausedForSpeech) {
                        mainHandler.postDelayed({
                            if (liveModeActive && !isPausedForSpeech) startInternal()
                        }, 450L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }

            runCatching {
                sr.startListening(intent)
                _isListening.value = true
            }.onFailure {
                _isListening.value = false
                onStatusError("SpeechRecognizer शुरू नहीं हो पाया।")
            }
        }
    }

    private fun stripWakeWordIfFollowedByCommand(spoken: String): String {
        val trimmed = spoken.trim()
        val wakePatterns = listOf(
            Regex("^(?:हे\\s+माया|हेलो\\s+माया|माया|hey\\s+maya|hello\\s+maya|ok\\s+maya|maya)[,\\s]+(.+)$", RegexOption.IGNORE_CASE)
        )
        for (pattern in wakePatterns) {
            val match = pattern.find(trimmed)
            if (match != null) {
                val remainder = match.groupValues[1].trim()
                if (remainder.isNotBlank()) return remainder
            }
        }
        return trimmed
    }

    private fun stopInternal() {
        mainHandler.post {
            _isListening.value = false
            _rmsLevel.value = 0f
            _partialTranscript.value = ""
            destroyRecognizerInternal()
        }
    }

    private fun destroyRecognizerInternal() {
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun release() {
        stopAll()
    }
}
