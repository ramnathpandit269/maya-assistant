package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class MayaSettings(
    val geminiApiKey: String = "",
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = DEFAULT_VOICE_ID,
    val wakeWordsRaw: String = DEFAULT_WAKE_WORDS,
    val avatarPath: String? = null,
    val avatarVersion: Long = 0L
) {
    val wakeWords: List<String>
        get() = wakeWordsRaw
            .split(",", "،", "\n")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf("maya", "माया", "हे माया", "hey maya") }

    companion object {
        const val DEFAULT_VOICE_ID = "EXAVITQu4vr4xnSDxMaL"
        const val DEFAULT_WAKE_WORDS = "Maya, हे माया"
    }
}

class MayaSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadFromPrefs())
    val settings: StateFlow<MayaSettings> = _settings.asStateFlow()

    private fun loadFromPrefs(): MayaSettings {
        val savedAvatar = prefs.getString(KEY_AVATAR_PATH, null)?.takeIf { File(it).exists() }
        return MayaSettings(
            geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
            elevenLabsApiKey = prefs.getString(KEY_ELEVENLABS_API_KEY, "") ?: "",
            elevenLabsVoiceId = prefs.getString(KEY_VOICE_ID, MayaSettings.DEFAULT_VOICE_ID)
                ?.ifBlank { MayaSettings.DEFAULT_VOICE_ID }
                ?: MayaSettings.DEFAULT_VOICE_ID,
            wakeWordsRaw = prefs.getString(KEY_WAKE_WORDS, MayaSettings.DEFAULT_WAKE_WORDS)
                ?.ifBlank { MayaSettings.DEFAULT_WAKE_WORDS }
                ?: MayaSettings.DEFAULT_WAKE_WORDS,
            avatarPath = savedAvatar,
            avatarVersion = prefs.getLong(KEY_AVATAR_VERSION, 0L)
        )
    }

    fun reload() {
        _settings.value = loadFromPrefs()
    }

    fun saveKeysAndPersonality(
        geminiApiKey: String,
        elevenLabsApiKey: String,
        elevenLabsVoiceId: String,
        wakeWordsRaw: String
    ) {
        val cleanVoiceId = elevenLabsVoiceId.trim().ifBlank { MayaSettings.DEFAULT_VOICE_ID }
        val cleanWakeWords = wakeWordsRaw.trim().ifBlank { MayaSettings.DEFAULT_WAKE_WORDS }
        prefs.edit()
            .putString(KEY_GEMINI_API_KEY, geminiApiKey.trim())
            .putString(KEY_ELEVENLABS_API_KEY, elevenLabsApiKey.trim())
            .putString(KEY_VOICE_ID, cleanVoiceId)
            .putString(KEY_WAKE_WORDS, cleanWakeWords)
            .apply()
        _settings.value = _settings.value.copy(
            geminiApiKey = geminiApiKey.trim(),
            elevenLabsApiKey = elevenLabsApiKey.trim(),
            elevenLabsVoiceId = cleanVoiceId,
            wakeWordsRaw = cleanWakeWords
        )
    }

    suspend fun saveAvatarFromUri(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val rawBitmap = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext false

            val scaled = scaleBitmapForOrb(rawBitmap, 768)
            val destFile = File(appContext.filesDir, AVATAR_FILENAME)
            FileOutputStream(destFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (scaled !== rawBitmap) rawBitmap.recycle()
            scaled.recycle()

            val version = System.currentTimeMillis()
            prefs.edit()
                .putString(KEY_AVATAR_PATH, destFile.absolutePath)
                .putLong(KEY_AVATAR_VERSION, version)
                .apply()

            _settings.value = _settings.value.copy(
                avatarPath = destFile.absolutePath,
                avatarVersion = version
            )
            true
        }.getOrDefault(false)
    }

    fun resetAvatar() {
        val destFile = File(appContext.filesDir, AVATAR_FILENAME)
        if (destFile.exists()) destFile.delete()
        val version = System.currentTimeMillis()
        prefs.edit()
            .remove(KEY_AVATAR_PATH)
            .putLong(KEY_AVATAR_VERSION, version)
            .apply()
        _settings.value = _settings.value.copy(
            avatarPath = null,
            avatarVersion = version
        )
    }

    private fun scaleBitmapForOrb(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return source
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    companion object {
        private const val PREFS_NAME = "maya_local_storage"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_ELEVENLABS_API_KEY = "elevenlabs_api_key"
        private const val KEY_VOICE_ID = "elevenlabs_voice_id"
        private const val KEY_WAKE_WORDS = "wake_words"
        private const val KEY_AVATAR_PATH = "avatar_path"
        private const val KEY_AVATAR_VERSION = "avatar_version"
        private const val AVATAR_FILENAME = "maya_custom_avatar.jpg"

        @Volatile
        private var instance: MayaSettingsStore? = null

        fun getInstance(context: Context): MayaSettingsStore {
            return instance ?: synchronized(this) {
                instance ?: MayaSettingsStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
