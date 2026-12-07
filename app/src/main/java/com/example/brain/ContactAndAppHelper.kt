package com.example.brain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.URLEncoder

object ContactAndAppHelper {

    fun normalizeDigits(input: String): String {
        val devanagariMap = mapOf(
            '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
            '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
        )
        return buildString(input.length) {
            for (ch in input) {
                append(devanagariMap[ch] ?: ch)
            }
        }
    }

    fun extractPhoneNumber(raw: String): String? {
        val normalized = normalizeDigits(raw)
        val match = Regex("(\\+?\\d[\\d\\s-]{6,14}\\d)").find(normalized)
        val digits = match?.value?.replace(Regex("[\\s-]"), "") ?: return null
        return if (digits.count { it.isDigit() } >= 7) digits else null
    }

    fun findContactByName(context: Context, queryName: String): Pair<String, String>? {
        val cleaned = queryName.trim()
        if (cleaned.length < 2) return null
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return null

        return runCatching {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("%$cleaned%")
            context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0) ?: cleaned
                    val number = cursor.getString(1)?.replace(Regex("[^+0-9]"), "") ?: ""
                    if (number.isNotBlank()) Pair(name, number) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    fun openWhatsApp(context: Context, phoneNumber: String? = null, message: String? = null): Boolean {
        if (!phoneNumber.isNullOrBlank()) {
            val digits = phoneNumber.replace(Regex("[^0-9]"), "")
            val finalDigits = if (digits.length == 10) "91$digits" else digits
            val encodedMsg = if (!message.isNullOrBlank()) {
                "?text=${URLEncoder.encode(message, "UTF-8")}"
            } else {
                ""
            }
            val uri = Uri.parse("https://wa.me/$finalDigits$encodedMsg")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                return true
            }
        }
        return launchPackage(context, "com.whatsapp") || launchPackage(context, "com.whatsapp.w4b")
    }

    fun openAppByQuery(context: Context, lowerText: String): String? {
        data class AppTarget(
            val label: String,
            val keywords: List<String>,
            val packages: List<String>,
            val fallbackAction: (() -> Intent)? = null
        )

        val targets = listOf(
            AppTarget(
                label = "YouTube",
                keywords = listOf("youtube", "यूट्यूब", "यू ट्यूब"),
                packages = listOf("com.google.android.youtube"),
                fallbackAction = {
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
                }
            ),
            AppTarget(
                label = "WhatsApp",
                keywords = listOf("whatsapp", "व्हाट्सएप", "व्हाट्सऐप", "वाट्सएप"),
                packages = listOf("com.whatsapp", "com.whatsapp.w4b")
            ),
            AppTarget(
                label = "Camera",
                keywords = listOf("camera", "कैमरा", "केमरा"),
                packages = emptyList(),
                fallbackAction = { Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) }
            ),
            AppTarget(
                label = "Phone",
                keywords = listOf("phone", "dialer", "फ़ोन", "फोन", "डायलर"),
                packages = emptyList(),
                fallbackAction = { Intent(Intent.ACTION_DIAL) }
            ),
            AppTarget(
                label = "Settings",
                keywords = listOf("device settings", "फोन सेटिंग", "फ़ोन सेटिंग", "settings", "सेटिंग्स", "सेटिंग"),
                packages = emptyList(),
                fallbackAction = { Intent(Settings.ACTION_SETTINGS) }
            ),
            AppTarget(
                label = "Gallery",
                keywords = listOf("gallery", "photos", "गैलरी", "फ़ोटो", "फोटो"),
                packages = listOf("com.google.android.apps.photos"),
                fallbackAction = {
                    Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
                }
            ),
            AppTarget(
                label = "Chrome",
                keywords = listOf("chrome", "browser", "क्रोम", "ब्राउज़र"),
                packages = listOf("com.android.chrome"),
                fallbackAction = { Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")) }
            ),
            AppTarget(
                label = "Google Maps",
                keywords = listOf("maps", "मैप्स", "मैप", "नक्शा"),
                packages = listOf("com.google.android.apps.maps"),
                fallbackAction = { Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")) }
            ),
            AppTarget(
                label = "Gmail",
                keywords = listOf("gmail", "जीमेल", "ईमेल", "mail"),
                packages = listOf("com.google.android.gm"),
                fallbackAction = { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_EMAIL) }
            ),
            AppTarget(
                label = "Instagram",
                keywords = listOf("instagram", "इंस्टाग्राम", "इंस्टा"),
                packages = listOf("com.instagram.android")
            ),
            AppTarget(
                label = "Spotify",
                keywords = listOf("spotify", "स्पॉटिफाई"),
                packages = listOf("com.spotify.music")
            ),
            AppTarget(
                label = "Play Store",
                keywords = listOf("play store", "प्ले स्टोर"),
                packages = listOf("com.android.vending")
            ),
            AppTarget(
                label = "Calculator",
                keywords = listOf("calculator", "कैलकुलेटर"),
                packages = listOf("com.google.android.calculator", "com.android.calculator2"),
                fallbackAction = { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR) }
            ),
            AppTarget(
                label = "Messages",
                keywords = listOf("messages", "sms", "मैसेज", "एसएमएस"),
                packages = emptyList(),
                fallbackAction = { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING) }
            )
        )

        val matched = targets.firstOrNull { target ->
            target.keywords.any { kw -> lowerText.contains(kw) }
        } ?: return null

        for (pkg in matched.packages) {
            if (launchPackage(context, pkg)) return matched.label
        }

        val fallback = matched.fallbackAction?.invoke()
        if (fallback != null) {
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
            if (launched) return matched.label
        }
        return null
    }

    private fun launchPackage(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
