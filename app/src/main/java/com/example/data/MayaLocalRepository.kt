package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class TaskActionType {
    CALL, WHATSAPP, OPEN_APP, REMINDER
}

enum class TaskStatus {
    PENDING, EXECUTED, CANCELLED
}

data class ScheduledTask(
    val id: String = UUID.randomUUID().toString(),
    val actionType: TaskActionType,
    val label: String,
    val targetName: String = "",
    val targetPhone: String = "",
    val messageText: String = "",
    val appPackage: String = "",
    val triggerAtMillis: Long,
    val totalDelayMs: Long,
    val status: TaskStatus = TaskStatus.PENDING
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val imagePath: String? = null,
    val scheduledTaskId: String? = null,
    val memorySavedNote: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "नई बातचीत",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList()
)

data class PersonalMemory(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

class MayaLocalRepository(context: Context) {
    private val appContext = context.applicationContext
    private val chatsFile = File(appContext.filesDir, "maya_chat_sessions.json")
    private val memoriesFile = File(appContext.filesDir, "maya_personal_memories.json")
    private val tasksFile = File(appContext.filesDir, "maya_scheduled_tasks.json")
    private val chatImagesDir = File(appContext.filesDir, "chat_images").apply { mkdirs() }

    private val _sessions = MutableStateFlow(loadSessions())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _memories = MutableStateFlow(loadMemories())
    val memories: StateFlow<List<PersonalMemory>> = _memories.asStateFlow()

    private val _tasks = MutableStateFlow(loadTasks())
    val tasks: StateFlow<List<ScheduledTask>> = _tasks.asStateFlow()

    // --- Chat Sessions ---

    fun createNewSession(): ChatSession {
        val fresh = ChatSession()
        val updated = listOf(fresh) + _sessions.value
        _sessions.value = updated
        persistSessions(updated)
        return fresh
    }

    fun appendMessage(sessionId: String, message: ChatMessage) {
        val current = _sessions.value
        val exists = current.any { it.id == sessionId }
        val updated = if (exists) {
            current.map { session ->
                if (session.id != sessionId) session
                else {
                    val newTitle = if (session.messages.isEmpty() && message.isUser) {
                        val candidate = message.text.trim().ifBlank { "फ़ोटो विश्लेषण" }
                        if (candidate.length > 36) candidate.take(36) + "…" else candidate
                    } else {
                        session.title
                    }
                    session.copy(
                        title = newTitle,
                        updatedAtMillis = message.timestampMillis,
                        messages = session.messages + message
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }
        } else {
            val title = if (message.isUser) {
                message.text.trim().ifBlank { "फ़ोटो विश्लेषण" }.take(36)
            } else {
                "नई बातचीत"
            }
            listOf(
                ChatSession(
                    id = sessionId,
                    title = title,
                    createdAtMillis = message.timestampMillis,
                    updatedAtMillis = message.timestampMillis,
                    messages = listOf(message)
                )
            ) + current
        }
        _sessions.value = updated
        persistSessions(updated)
    }

    fun deleteSession(sessionId: String) {
        val updated = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = updated
        persistSessions(updated)
    }

    // --- Personal Memory Vault ---

    fun addMemory(rawText: String): PersonalMemory? {
        val clean = rawText.trim()
        if (clean.isBlank()) return null
        if (_memories.value.any { it.text.equals(clean, ignoreCase = true) }) {
            return _memories.value.first { it.text.equals(clean, ignoreCase = true) }
        }
        val item = PersonalMemory(text = clean)
        val updated = listOf(item) + _memories.value
        _memories.value = updated
        persistMemories(updated)
        return item
    }

    fun deleteMemory(memoryId: String) {
        val updated = _memories.value.filterNot { it.id == memoryId }
        _memories.value = updated
        persistMemories(updated)
    }

    fun extractAutoMemory(userText: String): String? {
        val trimmed = userText.trim()
        val lower = trimmed.lowercase()

        // Explicit Hindi / Hinglish / English memory commands
        val explicitPrefixes = listOf(
            "याद रखना कि", "याद रखना", "याद रखो कि", "याद रखो", "मेमोरी में सेव करो",
            "yaad rakhna ki", "yaad rakhna", "yaad rakho ki", "yaad rakho",
            "remember that", "remember my", "remember ", "save to memory", "don't forget that"
        )
        for (prefix in explicitPrefixes) {
            if (lower.startsWith(prefix)) {
                val remainder = trimmed.drop(prefix.length).trim(' ', ':', ',', '-', '।')
                if (remainder.length >= 3) return remainder
            }
        }

        // Implicit personal profile facts ("मेरा नाम ... है", "my name is ...")
        if (lower.startsWith("मेरा नाम ") || lower.startsWith("my name is ") ||
            lower.startsWith("मैं ") && (lower.contains("में रहता") || lower.contains("में रहती") || lower.contains("पसंद"))
        ) {
            if (trimmed.length in 8..140 && !trimmed.endsWith("?")) {
                return trimmed
            }
        }
        return null
    }

    // --- Scheduled Tasks ---

    fun saveTask(task: ScheduledTask) {
        val updated = listOf(task) + _tasks.value.filterNot { it.id == task.id }
        _tasks.value = updated
        persistTasks(updated)
    }

    fun updateTaskStatus(taskId: String, status: TaskStatus) {
        val updated = _tasks.value.map { task ->
            if (task.id == taskId) task.copy(status = status) else task
        }
        _tasks.value = updated
        persistTasks(updated)
    }

    fun getTaskById(taskId: String): ScheduledTask? = _tasks.value.firstOrNull { it.id == taskId }

    // --- Image Helpers for Vision ---

    suspend fun saveAttachmentAndEncodeBase64(uri: Uri): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext null

            val scaled = scaleBitmap(bitmap, 1024)
            val file = File(chatImagesDir, "img_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

            if (scaled !== bitmap) bitmap.recycle()
            scaled.recycle()

            file.absolutePath to base64
        }.getOrNull()
    }

    suspend fun encodeLocalImageToBase64(path: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (!file.exists()) return@withContext null
            val bytes = file.readBytes()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    // --- JSON Persistence ---

    private fun loadSessions(): List<ChatSession> {
        if (!chatsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(chatsFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                    val msgs = buildList {
                        for (j in 0 until msgsArr.length()) {
                            val m = msgsArr.getJSONObject(j)
                            add(
                                ChatMessage(
                                    id = m.optString("id", UUID.randomUUID().toString()),
                                    isUser = m.optBoolean("isUser", false),
                                    text = m.optString("text", ""),
                                    imagePath = m.optString("imagePath", "").ifBlank { null },
                                    scheduledTaskId = m.optString("scheduledTaskId", "").ifBlank { null },
                                    memorySavedNote = m.optString("memorySavedNote", "").ifBlank { null },
                                    timestampMillis = m.optLong("timestampMillis", System.currentTimeMillis())
                                )
                            )
                        }
                    }
                    add(
                        ChatSession(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            title = obj.optString("title", "नई बातचीत"),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                            messages = msgs
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }
        }.getOrDefault(emptyList())
    }

    private fun persistSessions(list: List<ChatSession>) {
        runCatching {
            val arr = JSONArray()
            list.take(40).forEach { session ->
                val msgsArr = JSONArray()
                session.messages.takeLast(120).forEach { msg ->
                    msgsArr.put(
                        JSONObject().apply {
                            put("id", msg.id)
                            put("isUser", msg.isUser)
                            put("text", msg.text)
                            put("imagePath", msg.imagePath ?: "")
                            put("scheduledTaskId", msg.scheduledTaskId ?: "")
                            put("memorySavedNote", msg.memorySavedNote ?: "")
                            put("timestampMillis", msg.timestampMillis)
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", session.id)
                        put("title", session.title)
                        put("createdAtMillis", session.createdAtMillis)
                        put("updatedAtMillis", session.updatedAtMillis)
                        put("messages", msgsArr)
                    }
                )
            }
            chatsFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun loadMemories(): List<PersonalMemory> {
        if (!memoriesFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(memoriesFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        PersonalMemory(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            text = obj.optString("text", ""),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }.filter { it.text.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun persistMemories(list: List<PersonalMemory>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { mem ->
                arr.put(
                    JSONObject().apply {
                        put("id", mem.id)
                        put("text", mem.text)
                        put("createdAtMillis", mem.createdAtMillis)
                    }
                )
            }
            memoriesFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun loadTasks(): List<ScheduledTask> {
        if (!tasksFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(tasksFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        ScheduledTask(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            actionType = runCatching {
                                TaskActionType.valueOf(obj.optString("actionType", "REMINDER"))
                            }.getOrDefault(TaskActionType.REMINDER),
                            label = obj.optString("label", ""),
                            targetName = obj.optString("targetName", ""),
                            targetPhone = obj.optString("targetPhone", ""),
                            messageText = obj.optString("messageText", ""),
                            appPackage = obj.optString("appPackage", ""),
                            triggerAtMillis = obj.optLong("triggerAtMillis", 0L),
                            totalDelayMs = obj.optLong("totalDelayMs", 60_000L),
                            status = runCatching {
                                TaskStatus.valueOf(obj.optString("status", "PENDING"))
                            }.getOrDefault(TaskStatus.PENDING)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistTasks(list: List<ScheduledTask>) {
        runCatching {
            val arr = JSONArray()
            list.take(50).forEach { task ->
                arr.put(
                    JSONObject().apply {
                        put("id", task.id)
                        put("actionType", task.actionType.name)
                        put("label", task.label)
                        put("targetName", task.targetName)
                        put("targetPhone", task.targetPhone)
                        put("messageText", task.messageText)
                        put("appPackage", task.appPackage)
                        put("triggerAtMillis", task.triggerAtMillis)
                        put("totalDelayMs", task.totalDelayMs)
                        put("status", task.status.name)
                    }
                )
            }
            tasksFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    companion object {
        @Volatile
        private var instance: MayaLocalRepository? = null

        fun getInstance(context: Context): MayaLocalRepository {
            return instance ?: synchronized(this) {
                instance ?: MayaLocalRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
