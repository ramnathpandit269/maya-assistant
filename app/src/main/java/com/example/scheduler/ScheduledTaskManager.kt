package com.example.scheduler

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.data.ScheduledTask
import com.example.data.TaskActionType
import java.net.URLEncoder
import java.util.Locale

data class ParsedScheduledCommand(
    val task: ScheduledTask,
    val confirmationReply: String
)

class ScheduledTaskManager(private val context: Context) {

    fun parseDelayedCommand(rawText: String): ParsedScheduledCommand? {
        val trimmed = rawText.trim()
        val delayMatch = extractDelay(trimmed) ?: return null
        val (delayMs, durationLabel, remainingCommand) = delayMatch
        if (delayMs < 1_000L || remainingCommand.isBlank()) return null

        val lower = remainingCommand.lowercase(Locale.ROOT)
        val triggerAt = System.currentTimeMillis() + delayMs

        // 1. Scheduled WhatsApp Message
        if (lower.contains("whatsapp") || lower.contains("व्हाट्सएप") || lower.contains("वाट्सएप")) {
            val (recipientName, messageText) = parseWhatsAppParts(remainingCommand)
            val resolvedContact = if (recipientName.isNotBlank()) lookupContactPhone(recipientName) else null
            val displayTarget = resolvedContact?.first ?: recipientName.ifBlank { "WhatsApp" }
            val label = if (messageText.isNotBlank()) {
                "$displayTarget को WhatsApp: \"$messageText\""
            } else {
                "$displayTarget को WhatsApp मैसेज"
            }
            val task = ScheduledTask(
                actionType = TaskActionType.WHATSAPP,
                label = label,
                targetName = displayTarget,
                targetPhone = resolvedContact?.second.orEmpty(),
                messageText = messageText.ifBlank { "नमस्ते!" },
                triggerAtMillis = triggerAt,
                totalDelayMs = delayMs
            )
            return ParsedScheduledCommand(
                task = task,
                confirmationReply = "ठीक है, $durationLabel बाद $label शेड्यूल कर दिया है।"
            )
        }

        // 2. Scheduled Call
        if (lower.contains("कॉल") || lower.contains("फोन") || lower.contains("फ़ोन") ||
            lower.contains("call") || lower.contains("dial")
        ) {
            val digits = remainingCommand.filter { it.isDigit() || it == '+' }
            val contactName = extractCallTargetName(remainingCommand)
            val resolvedContact = if (digits.length >= 5) {
                digits to digits
            } else if (contactName.isNotBlank()) {
                lookupContactPhone(contactName)
            } else {
                null
            }
            val displayTarget = resolvedContact?.first ?: contactName.ifBlank { "कॉल" }
            val label = "$displayTarget को कॉल"
            val task = ScheduledTask(
                actionType = TaskActionType.CALL,
                label = label,
                targetName = displayTarget,
                targetPhone = resolvedContact?.second.orEmpty(),
                triggerAtMillis = triggerAt,
                totalDelayMs = delayMs
            )
            return ParsedScheduledCommand(
                task = task,
                confirmationReply = "ठीक है, $durationLabel बाद $label शेड्यूल कर दिया है।"
            )
        }

        // 3. Scheduled Open App
        val appTarget = matchKnownApp(lower)
        if (appTarget != null && (lower.contains("खोल") || lower.contains("ओपन") || lower.contains("open") || lower.contains("launch"))) {
            val (pkg, appName) = appTarget
            val label = "$appName खोलना"
            val task = ScheduledTask(
                actionType = TaskActionType.OPEN_APP,
                label = label,
                targetName = appName,
                appPackage = pkg,
                triggerAtMillis = triggerAt,
                totalDelayMs = delayMs
            )
            return ParsedScheduledCommand(
                task = task,
                confirmationReply = "ठीक है, $durationLabel बाद $appName खोलने का टाइमर लगा दिया है।"
            )
        }

        // 4. General Reminder ("याद दिलाना कि पढ़ाई करनी है", "remind me to ...")
        val reminderBody = cleanReminderText(remainingCommand)
        val label = "रिमाइंडर: $reminderBody"
        val task = ScheduledTask(
            actionType = TaskActionType.REMINDER,
            label = label,
            messageText = reminderBody,
            triggerAtMillis = triggerAt,
            totalDelayMs = delayMs
        )
        return ParsedScheduledCommand(
            task = task,
            confirmationReply = "ज़रूर! $durationLabel बाद मैं आपको याद दिला दूँगी: $reminderBody।"
        )
    }

    fun scheduleAlarm(task: ScheduledTask) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = createReceiverPendingIntent(task)

        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    task.triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    task.triggerAtMillis,
                    pendingIntent
                )
            }
        }
    }

    fun cancelAlarm(task: ScheduledTask) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            alarmManager.cancel(createReceiverPendingIntent(task))
        }
    }

    fun executeNow(task: ScheduledTask): String {
        val intent = buildActionIntent(
            context = context,
            actionType = task.actionType,
            targetPhone = task.targetPhone,
            messageText = task.messageText,
            appPackage = task.appPackage
        )
        if (intent != null) {
            runCatching { context.startActivity(intent) }
        }
        return when (task.actionType) {
            TaskActionType.CALL -> "समय पूरा हो गया! ${task.targetName} को कॉल लगा रही हूँ।"
            TaskActionType.WHATSAPP -> "समय पूरा हो गया! ${task.targetName} को WhatsApp मैसेज खोल रही हूँ।"
            TaskActionType.OPEN_APP -> "समय पूरा हो गया! ${task.targetName} खोल रही हूँ।"
            TaskActionType.REMINDER -> "रिमाइंडर! समय पूरा हो गया है: ${task.messageText}"
        }
    }

    private fun createReceiverPendingIntent(task: ScheduledTask): PendingIntent {
        val intent = Intent(context, ScheduledTaskReceiver::class.java).apply {
            putExtra(ScheduledTaskReceiver.EXTRA_TASK_ID, task.id)
            putExtra(ScheduledTaskReceiver.EXTRA_ACTION_TYPE, task.actionType.name)
            putExtra(ScheduledTaskReceiver.EXTRA_LABEL, task.label)
            putExtra(ScheduledTaskReceiver.EXTRA_TARGET_PHONE, task.targetPhone)
            putExtra(ScheduledTaskReceiver.EXTRA_MESSAGE_TEXT, task.messageText)
            putExtra(ScheduledTaskReceiver.EXTRA_APP_PACKAGE, task.appPackage)
        }
        return PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private data class DelayExtraction(
        val delayMs: Long,
        val displayLabel: String,
        val remainingText: String
    )

    private fun extractDelay(text: String): DelayExtraction? {
        // Matches: "5 मिनट बाद ...", "2 min baad ...", "10 सेकंड बाद ...", "1 घंटे बाद ..."
        val hindiPattern = Regex(
            """(\d+)\s*(सेकंड|सेकेंड|sec|secs|second|seconds|मिनट|min|mins|minute|minutes|घंटे|घंटा|hr|hrs|hour|hours)\s*(बाद|baad|mein|में|ke baad|के बाद)""",
            RegexOption.IGNORE_CASE
        )
        hindiPattern.find(text)?.let { match ->
            val value = match.groupValues[1].toLongOrNull() ?: return null
            val unit = match.groupValues[2].lowercase(Locale.ROOT)
            val (ms, label) = toMillisAndLabel(value, unit)
            val remaining = text.removeRange(match.range).trim(' ', ',', '-', '।')
            return DelayExtraction(ms, label, remaining)
        }

        // Matches: "in 5 minutes ...", "after 2 minutes ..."
        val englishPattern = Regex(
            """\b(in|after)\s+(\d+)\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours)\b""",
            RegexOption.IGNORE_CASE
        )
        englishPattern.find(text)?.let { match ->
            val value = match.groupValues[2].toLongOrNull() ?: return null
            val unit = match.groupValues[3].lowercase(Locale.ROOT)
            val (ms, label) = toMillisAndLabel(value, unit)
            val remaining = text.removeRange(match.range).trim(' ', ',', '-', '।')
            return DelayExtraction(ms, label, remaining)
        }

        // "आधे घंटे बाद"
        if (text.contains("आधे घंटे बाद")) {
            val remaining = text.replace("आधे घंटे बाद", "").trim(' ', ',', '।')
            return DelayExtraction(30 * 60_000L, "30 मिनट", remaining)
        }

        return null
    }

    private fun toMillisAndLabel(value: Long, unit: String): Pair<Long, String> {
        return when {
            unit.startsWith("सेक") || unit.startsWith("sec") -> (value * 1_000L) to "$value सेकंड"
            unit.startsWith("घंट") || unit.startsWith("hr") || unit.startsWith("hour") -> (value * 3_600_000L) to "$value घंटे"
            else -> (value * 60_000L) to "$value मिनट"
        }
    }

    private fun parseWhatsAppParts(command: String): Pair<String, String> {
        val messageSplitters = listOf(" कि ", " ki ", " saying ", " message ", ":")
        var recipientPart = command
        var bodyPart = ""
        for (splitter in messageSplitters) {
            val idx = command.lowercase(Locale.ROOT).indexOf(splitter)
            if (idx >= 0) {
                recipientPart = command.substring(0, idx)
                bodyPart = command.substring(idx + splitter.length).trim(' ', '"', '\'', '।')
                break
            }
        }
        val recipient = recipientPart
            .replace(Regex("(?i)\\b(whatsapp|send|message|msg|to|on|pe|ko|bhejo|karo|maya|hey)\\b"), "")
            .replace("व्हाट्सएप", "")
            .replace("वाट्सएप", "")
            .replace("मैसेज", "")
            .replace("भेजो", "")
            .replace("भेजना", "")
            .replace("को", "")
            .trim()
        return recipient to bodyPart
    }

    private fun extractCallTargetName(command: String): String {
        return command
            .replace(Regex("(?i)\\b(call|dial|phone|maya|hey|to|please)\\b"), "")
            .replace("को कॉल लगाओ", "")
            .replace("को कॉल करो", "")
            .replace("को फोन लगाओ", "")
            .replace("को फ़ोन लगाओ", "")
            .replace("कॉल लगाओ", "")
            .replace("कॉल करो", "")
            .replace("फोन लगाओ", "")
            .replace("फ़ोन लगाओ", "")
            .replace("लगाओ", "")
            .replace("करो", "")
            .replace("को", "")
            .trim()
    }

    private fun cleanReminderText(command: String): String {
        val cleaned = command
            .replace(Regex("(?i)\\b(remind me to|remind me that|remind me|set reminder for|reminder|maya|hey)\\b"), "")
            .replace("याद दिलाना कि", "")
            .replace("याद दिला देना कि", "")
            .replace("याद दिलाना", "")
            .replace("याद दिलाओ कि", "")
            .replace("याद दिलाओ", "")
            .replace("मुझे याद दिलाना कि", "")
            .replace("रिमाइंडर लगाओ", "")
            .trim(' ', ':', ',', '।')
        return cleaned.ifBlank { command.trim() }
    }

    private fun matchKnownApp(lower: String): Pair<String, String>? = when {
        lower.contains("youtube") || lower.contains("यूट्यूब") -> "com.google.android.youtube" to "YouTube"
        lower.contains("instagram") || lower.contains("इंस्टाग्राम") -> "com.instagram.android" to "Instagram"
        lower.contains("chrome") || lower.contains("क्रोम") -> "com.android.chrome" to "Chrome"
        lower.contains("spotify") || lower.contains("स्पॉटिफाई") -> "com.spotify.music" to "Spotify"
        lower.contains("maps") || lower.contains("मैप") -> "com.google.android.apps.maps" to "Google Maps"
        lower.contains("telegram") || lower.contains("टेलीग्राम") -> "org.telegram.messenger" to "Telegram"
        else -> null
    }

    private fun lookupContactPhone(queryName: String): Pair<String, String>? {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return null

        val clean = queryName.lowercase(Locale.ROOT).trim()
        val aliases = mutableListOf(clean)
        val noJi = clean.replace("जी", "").replace("ji", "").trim()
        if (noJi.isNotBlank()) aliases.add(noJi)
        if (clean.contains("पापा") || clean.contains("papa") || clean.contains("dad")) {
            aliases.addAll(listOf("papa", "dad", "father", "पापा"))
        } else if (clean.contains("मम्मी") || clean.contains("mom") || clean.contains("mummy")) {
            aliases.addAll(listOf("mom", "mummy", "mother", "मम्मी"))
        }

        return runCatching {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameIdx < 0 || numIdx < 0) return@use null
                while (cursor.moveToNext()) {
                    val display = cursor.getString(nameIdx)?.trim().orEmpty()
                    val num = cursor.getString(numIdx)?.trim().orEmpty()
                    val displayLower = display.lowercase(Locale.ROOT)
                    if (num.isNotBlank() && aliases.any { displayLower.contains(it) }) {
                        return@use display to num
                    }
                }
                null
            }
        }.getOrNull()
    }

    companion object {
        fun buildActionIntent(
            context: Context,
            actionType: TaskActionType,
            targetPhone: String,
            messageText: String,
            appPackage: String
        ): Intent? {
            return when (actionType) {
                TaskActionType.CALL -> {
                    Intent(Intent.ACTION_DIAL).apply {
                        data = Uri.parse("tel:${Uri.encode(targetPhone)}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }

                TaskActionType.WHATSAPP -> {
                    val sanitizedDigits = targetPhone.filter { it.isDigit() }
                    val encodedMsg = URLEncoder.encode(messageText.ifBlank { "नमस्ते!" }, "UTF-8")
                    if (sanitizedDigits.length >= 10) {
                        val waNumber = if (sanitizedDigits.length == 10) "91$sanitizedDigits" else sanitizedDigits
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/$waNumber?text=$encodedMsg")
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    } else {
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, messageText.ifBlank { "नमस्ते!" })
                            setPackage("com.whatsapp")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                }

                TaskActionType.OPEN_APP -> {
                    if (appPackage.isNotBlank()) {
                        context.packageManager.getLaunchIntentForPackage(appPackage)?.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    } else null
                }

                TaskActionType.REMINDER -> null
            }
        }
    }
}
