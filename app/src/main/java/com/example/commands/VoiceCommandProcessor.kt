package com.example.commands

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface CommandResult {
    data object NotHandled : CommandResult
    data class Handled(val spokenReply: String) : CommandResult
    data class NeedsContactsPermission(val originalQuery: String, val spokenPrompt: String) : CommandResult
}

class VoiceCommandProcessor(private val context: Context) {

    fun process(rawInput: String): CommandResult {
        val text = rawInput.trim()
        val lower = text.lowercase(Locale.ROOT)

        // 1. Flashlight / Torch
        if (matchesTorchOn(lower)) {
            return setFlashlight(true)
        }
        if (matchesTorchOff(lower)) {
            return setFlashlight(false)
        }

        // 2. Call Contact or Number ("पापा जी को कॉल लगाओ", "Call Papa", "call 9876543210")
        if (isCallCommand(lower)) {
            return handleCallCommand(text, lower)
        }

        // 3. YouTube Search ("YouTube पर ... चलाओ" / "play ... on youtube")
        extractYouTubeSearch(text, lower)?.let { query ->
            return openYouTubeSearch(query)
        }

        // 4. Open popular Android apps
        handleOpenAppCommand(lower)?.let { return it }

        // 5. Instant local Time / Date / Battery
        if (lower.contains("टाइम") || lower.contains("समय") || lower.contains("what time") || lower.contains("current time")) {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return CommandResult.Handled("अभी समय $timeStr हो रहा है।")
        }
        if (lower.contains("तारीख") || lower.contains("आज कौन सा दिन") || lower.contains("today's date") || lower.contains("what date")) {
            val dateStr = SimpleDateFormat("EEEE, d MMMM yyyy", Locale("hi", "IN")).format(Date())
            return CommandResult.Handled("आज $dateStr है।")
        }
        if (lower.contains("बैटरी") || lower.contains("battery")) {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (pct in 0..100) {
                return CommandResult.Handled("आपके फ़ोन की बैटरी अभी $pct प्रतिशत है।")
            }
        }

        return CommandResult.NotHandled
    }

    private fun matchesTorchOn(lower: String): Boolean {
        val hasTorchWord = lower.contains("टॉर्च") || lower.contains("torch") ||
            lower.contains("फ्लैश") || lower.contains("flashlight") || lower.contains("लाइट")
        val hasOnWord = lower.contains("जला") || lower.contains("ऑन") || lower.contains("चालू") ||
            lower.contains("on") || lower.contains("start") || lower.contains("खोल")
        return hasTorchWord && hasOnWord && !lower.contains("बंद") && !lower.contains("off")
    }

    private fun matchesTorchOff(lower: String): Boolean {
        val hasTorchWord = lower.contains("टॉर्च") || lower.contains("torch") ||
            lower.contains("फ्लैश") || lower.contains("flashlight") || lower.contains("लाइट")
        val hasOffWord = lower.contains("बंद") || lower.contains("ऑफ") || lower.contains("बुझा") ||
            lower.contains("off") || lower.contains("stop")
        return hasTorchWord && hasOffWord
    }

    private fun setFlashlight(enable: Boolean): CommandResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId != null) {
                cameraManager.setTorchMode(cameraId, enable)
                CommandResult.Handled(if (enable) "टॉर्च जला दी गई है।" else "टॉर्च बंद कर दी गई है।")
            } else {
                CommandResult.Handled("इस डिवाइस में फ्लैशलाइट उपलब्ध नहीं है।")
            }
        } catch (_: Exception) {
            CommandResult.Handled("टॉर्च कंट्रोल करने में समस्या आई।")
        }
    }

    private fun isCallCommand(lower: String): Boolean {
        return lower.contains("कॉल लगा") ||
            lower.contains("कॉल कर") ||
            lower.contains("फोन लगा") ||
            lower.contains("फ़ोन लगा") ||
            lower.contains("फोन कर") ||
            lower.contains("फ़ोन कर") ||
            lower.startsWith("call ") ||
            lower.contains(" call ") ||
            lower.contains("dial ")
    }

    private fun handleCallCommand(rawText: String, lower: String): CommandResult {
        val digitsOnly = rawText.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 5) {
            openDialer(digitsOnly)
            return CommandResult.Handled("$digitsOnly पर कॉल डायल कर रही हूँ।")
        }

        val targetName = extractContactTarget(rawText)
        if (targetName.isBlank()) {
            openDialer("")
            return CommandResult.Handled("डायलर खोल रही हूँ। कृपया नंबर या नाम बताएं।")
        }

        val hasContactsPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasContactsPerm) {
            return CommandResult.NeedsContactsPermission(
                originalQuery = rawText,
                spokenPrompt = "$targetName को कॉल लगाने के लिए कृपया कॉन्टैक्ट्स की अनुमति दें।"
            )
        }

        val match = findContactPhone(targetName)
        return if (match != null) {
            openDialer(match.second)
            CommandResult.Handled("${match.first} को कॉल लगा रही हूँ।")
        } else {
            CommandResult.Handled("मुझे आपकी कॉन्टैक्ट लिस्ट में $targetName नहीं मिला।")
        }
    }

    private fun extractContactTarget(raw: String): String {
        return raw
            .replace(Regex("(?i)\\b(maya|hey maya|call|dial|please|phone|to)\\b"), "")
            .replace("हे माया", "")
            .replace("माया", "")
            .replace("को कॉल लगाओ", "")
            .replace("को कॉल करो", "")
            .replace("को फोन लगाओ", "")
            .replace("को फ़ोन लगाओ", "")
            .replace("को फोन करो", "")
            .replace("को फ़ोन करो", "")
            .replace("कॉल लगाओ", "")
            .replace("कॉल करो", "")
            .replace("फोन लगाओ", "")
            .replace("फ़ोन लगाओ", "")
            .replace("लगाओ", "")
            .replace("करो", "")
            .trim()
    }

    private fun findContactPhone(queryName: String): Pair<String, String>? {
        val candidates = expandHindiKinshipAliases(queryName)
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return runCatching {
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
                    val displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                    val number = cursor.getString(numIdx)?.trim().orEmpty()
                    val displayLower = displayName.lowercase(Locale.ROOT)
                    if (number.isNotBlank() && candidates.any { alias -> displayLower.contains(alias) }) {
                        return@use displayName to number
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun expandHindiKinshipAliases(name: String): List<String> {
        val clean = name.lowercase(Locale.ROOT).trim()
        val aliases = mutableListOf(clean)
        val strippedJi = clean.replace("जी", "").replace("ji", "").trim()
        if (strippedJi.isNotBlank() && strippedJi != clean) aliases.add(strippedJi)

        when {
            clean.contains("पापा") || clean.contains("papa") || clean.contains("पिता") || clean.contains("dad") -> {
                aliases.addAll(listOf("papa", "dad", "father", "पापा"))
            }
            clean.contains("मम्मी") || clean.contains("माँ") || clean.contains("मां") || clean.contains("mom") || clean.contains("mummy") -> {
                aliases.addAll(listOf("mom", "mummy", "mother", "maa", "मम्मी", "माँ"))
            }
            clean.contains("भैया") || clean.contains("भाई") || clean.contains("bhai") -> {
                aliases.addAll(listOf("bhai", "bhaiya", "brother", "भैया"))
            }
            clean.contains("दीदी") || clean.contains("बहन") || clean.contains("didi") -> {
                aliases.addAll(listOf("didi", "sister", "sis", "दीदी"))
            }
        }
        return aliases.distinct()
    }

    private fun openDialer(number: String) {
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:${Uri.encode(number)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun extractYouTubeSearch(raw: String, lower: String): String? {
        val hasYoutube = lower.contains("youtube") || lower.contains("यूट्यूब")
        if (!hasYoutube) return null
        val isSearchOrPlay = lower.contains("चलाओ") || lower.contains("सर्च") ||
            lower.contains("बजाओ") || lower.contains("play") || lower.contains("search")
        if (!isSearchOrPlay) return null

        val query = raw
            .replace(Regex("(?i)\\b(youtube|on|play|search|open|maya|hey)\\b"), "")
            .replace("यूट्यूब", "")
            .replace("पर", "")
            .replace("में", "")
            .replace("चलाओ", "")
            .replace("बजाओ", "")
            .replace("सर्च करो", "")
            .replace("सर्च", "")
            .trim()
        return query.takeIf { it.isNotBlank() }
    }

    private fun openYouTubeSearch(query: String): CommandResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
        return CommandResult.Handled("YouTube पर $query चला रही हूँ।")
    }

    private fun handleOpenAppCommand(lower: String): CommandResult? {
        val wantsOpen = lower.contains("खोल") || lower.contains("ओपन") || lower.contains("चलाओ") ||
            lower.contains("open ") || lower.contains("launch ") || lower.contains("start ")
        if (!wantsOpen) return null

        return when {
            lower.contains("youtube") || lower.contains("यूट्यूब") ->
                launchAppOrWeb("com.google.android.youtube", "https://m.youtube.com", "YouTube")

            lower.contains("whatsapp") || lower.contains("व्हाट्सएप") || lower.contains("वाट्सएप") ->
                launchAppOrWeb("com.whatsapp", "https://wa.me", "WhatsApp", altPackage = "com.whatsapp.w4b")

            lower.contains("instagram") || lower.contains("इंस्टाग्राम") ->
                launchAppOrWeb("com.instagram.android", "https://www.instagram.com", "Instagram")

            lower.contains("chrome") || lower.contains("क्रोम") || lower.contains("ब्राउज़र") ->
                launchAppOrWeb("com.android.chrome", "https://www.google.com", "Chrome")

            lower.contains("spotify") || lower.contains("स्पॉटिफाई") ->
                launchAppOrWeb("com.spotify.music", "https://open.spotify.com", "Spotify")

            lower.contains("maps") || lower.contains("मैप") ->
                launchAppOrWeb("com.google.android.apps.maps", "https://maps.google.com", "Google Maps")

            lower.contains("gmail") || lower.contains("जीमेल") ->
                launchAppOrWeb("com.google.android.gm", "https://mail.google.com", "Gmail")

            lower.contains("telegram") || lower.contains("टेलीग्राम") ->
                launchAppOrWeb("org.telegram.messenger", "https://t.me", "Telegram")

            lower.contains("camera") || lower.contains("कैमरा") -> {
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
                CommandResult.Handled("कैमरा खोल रही हूँ।")
            }

            lower.contains("settings") || lower.contains("सेटिंग") -> {
                val intent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
                CommandResult.Handled("फ़ोन की सेटिंग्स खोल रही हूँ।")
            }

            else -> null
        }
    }

    private fun launchAppOrWeb(
        packageName: String,
        fallbackUrl: String,
        displayName: String,
        altPackage: String? = null
    ): CommandResult {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: altPackage?.let { pm.getLaunchIntentForPackage(it) }
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launchIntent) }
            return CommandResult.Handled("$displayName खोल रही हूँ।")
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(webIntent) }
        return CommandResult.Handled("$displayName खोल रही हूँ।")
    }
}
