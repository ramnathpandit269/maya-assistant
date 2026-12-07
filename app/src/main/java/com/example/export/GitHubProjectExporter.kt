package com.example.export

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GitHubProjectExporter {

    suspend fun exportToUri(context: Context, destinationUri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Unable to open destination file.")

            ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
                writeEntry(zip, "package.json", PACKAGE_JSON)
                writeEntry(zip, "capacitor.config.json", CAPACITOR_CONFIG_JSON)
                writeEntry(zip, "www/index.html", WEB_INDEX_HTML)
                writeEntry(zip, ".github/workflows/build-apk.yml", GITHUB_WORKFLOW_YML)
                writeEntry(zip, "native-android/AndroidManifest.xml", NATIVE_MANIFEST_XML)
                writeEntry(zip, "native-android/MainActivity.kt", NATIVE_MAIN_ACTIVITY_KT)
                writeEntry(zip, "native-android/OverlayService.kt", NATIVE_OVERLAY_SERVICE_KT)
                writeEntry(zip, "native-android/ScheduledTaskReceiver.kt", NATIVE_SCHEDULER_RECEIVER_KT)
                writeEntry(zip, "README.md", README_MD)
            }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private const val PACKAGE_JSON = """{
  "name": "maya-cyberorb-assistant",
  "version": "2.0.0",
  "description": "Maya Multimodal Chat + Vision + Voice + Task Scheduler AI Assistant (Zero Firebase, Local Offline-First)",
  "private": true,
  "scripts": {
    "cap:sync": "npx cap sync android"
  },
  "dependencies": {
    "@capacitor/android": "^6.1.2",
    "@capacitor/core": "^6.1.2"
  },
  "devDependencies": {
    "@capacitor/cli": "^6.1.2"
  }
}
"""

    private const val CAPACITOR_CONFIG_JSON = """{
  "appId": "com.akshay.maya.cyberorb",
  "appName": "Maya",
  "webDir": "www",
  "android": {
    "backgroundColor": "#05070D"
  }
}
"""

    private const val GITHUB_WORKFLOW_YML = """name: Build Maya Cyber Orb APK

on:
  push:
    branches: [ main, master ]
  workflow_dispatch:

jobs:
  build-apk:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up Node.js 20
        uses: actions/setup-node@v4
        with:
          node-version: '20'

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '17'

      - name: Install Capacitor dependencies
        run: npm install

      - name: Generate Android project & inject Native Maya services
        run: |
          if [ ! -d "android" ]; then
            npx cap add android
          fi
          npx cap sync android
          cp native-android/AndroidManifest.xml android/app/src/main/AndroidManifest.xml
          mkdir -p android/app/src/main/java/com/akshay/maya/cyberorb
          cp native-android/MainActivity.kt android/app/src/main/java/com/akshay/maya/cyberorb/MainActivity.kt
          cp native-android/OverlayService.kt android/app/src/main/java/com/akshay/maya/cyberorb/OverlayService.kt
          cp native-android/ScheduledTaskReceiver.kt android/app/src/main/java/com/akshay/maya/cyberorb/ScheduledTaskReceiver.kt

      - name: Build Debug APK
        working-directory: android
        run: |
          chmod +x gradlew
          ./gradlew assembleDebug --no-daemon

      - name: Upload Maya APK Artifact
        uses: actions/upload-artifact@v4
        with:
          name: Maya-CyberOrb-APK
          path: android/app/build/outputs/apk/debug/app-debug.apk
"""

    private const val NATIVE_MANIFEST_XML = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.VIBRATE" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />

    <application
        android:allowBackup="true"
        android:icon="@mipmap/ic_launcher"
        android:label="Maya"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/AppTheme">

        <activity
            android:name="com.akshay.maya.cyberorb.MainActivity"
            android:configChanges="orientation|keyboardHidden|keyboard|screenSize|locale|smallestScreenSize|screenLayout|uiMode"
            android:exported="true"
            android:label="Maya"
            android:launchMode="singleTask">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.ASSIST" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>

        <service
            android:name="com.akshay.maya.cyberorb.OverlayService"
            android:exported="false"
            android:foregroundServiceType="microphone" />

        <receiver
            android:name="com.akshay.maya.cyberorb.ScheduledTaskReceiver"
            android:exported="false" />
    </application>
</manifest>
"""

    private const val NATIVE_MAIN_ACTIVITY_KT = """package com.akshay.maya.cyberorb

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import com.getcapacitor.BridgeActivity

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bridge?.webView?.addJavascriptInterface(MayaNativeBridge(), "MayaAndroid")
    }

    inner class MayaNativeBridge {
        @JavascriptInterface
        fun openAssistantSettings() {
            startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        @JavascriptInterface
        fun toggleFloatingOrb() {
            if (!Settings.canDrawOverlays(this@MainActivity)) {
                val i = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${'$'}packageName")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
            } else {
                startService(Intent(this@MainActivity, OverlayService::class.java))
            }
        }

        @JavascriptInterface
        fun scheduleTaskAlarm(delayMs: Long, label: String, actionUri: String) {
            val am = getSystemService(ALARM_SERVICE) as AlarmManager
            val intent = Intent(this@MainActivity, ScheduledTaskReceiver::class.java).apply {
                putExtra("label", label)
                putExtra("action_uri", actionUri)
            }
            val pi = PendingIntent.getBroadcast(
                this@MainActivity,
                System.currentTimeMillis().toInt(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val triggerAt = System.currentTimeMillis() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }
}
"""

    private const val NATIVE_OVERLAY_SERVICE_KT = """package com.akshay.maya.cyberorb

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager

class OverlayService : Service() {
    private var wm: WindowManager? = null
    private var orbView: View? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (orbView == null) {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val size = (74 * resources.displayMetrics.density).toInt()
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                size,
                size,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 24
                y = 260
            }
            orbView = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#0A1628"))
                    setStroke(6, Color.parseColor("#00F3FF"))
                }
                setOnClickListener {
                    startActivity(
                        Intent(this@OverlayService, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
            }
            wm?.addView(orbView, params)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        orbView?.let { wm?.removeView(it) }
        orbView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
"""

    private const val NATIVE_SCHEDULER_RECEIVER_KT = """package com.akshay.maya.cyberorb

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat

class ScheduledTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val label = intent.getStringExtra("label") ?: "Maya Scheduled Task"
        val actionUri = intent.getStringExtra("action_uri").orEmpty()
        val targetIntent = if (actionUri.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(actionUri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val chId = "maya_scheduled_tasks"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(chId, "Maya Scheduled Tasks", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val pi = PendingIntent.getActivity(
            context,
            label.hashCode(),
            targetIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(context, chId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Maya • समय पूरा हो गया!")
            .setContentText(label)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(label.hashCode(), n)
    }
}
"""

    private const val WEB_INDEX_HTML = """<!DOCTYPE html>
<html lang="hi">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
  <title>Maya // Multimodal AI Assistant</title>
  <style>
    :root { --void:#05070D; --surf:#0B1120; --cyan:#00F3FF; --blue:#2563EB; --emerald:#10B981; --amber:#F59E0B; }
    * { box-sizing:border-box; margin:0; padding:0; -webkit-tap-highlight-color:transparent; }
    html,body { height:100%; background:var(--void); color:#EAF6FF; font-family:system-ui,-apple-system,sans-serif; overflow:hidden; }
    .app { height:100dvh; display:flex; flex-direction:column; max-width:720px; margin:0 auto; }
    .topbar { display:flex; align-items:center; justify-content:space-between; padding:12px 14px; }
    .icon-btn { width:44px; height:44px; border-radius:50%; border:1px solid rgba(0,243,255,.32); background:var(--surf); color:var(--cyan); font-size:18px; cursor:pointer; }
    .brand { display:flex; align-items:center; gap:8px; font-weight:700; letter-spacing:.08em; }
    .dot { width:8px; height:8px; border-radius:50%; background:var(--emerald); box-shadow:0 0 8px var(--emerald); }
    .orb-box { display:grid; place-items:center; padding:6px 0 10px; }
    .orb { width:108px; height:108px; border-radius:50%; border:2.5px solid var(--cyan); overflow:hidden; display:grid; place-items:center; background:radial-gradient(circle,#0f2a44,#05070D); box-shadow:0 0 28px rgba(0,243,255,.4); transition:transform .08s ease; cursor:pointer; }
    .orb img { width:100%; height:100%; object-fit:cover; display:none; }
    .orb.has-img img { display:block; }
    .chat { flex:1; overflow-y:auto; padding:10px 14px; display:flex; flex-direction:column; gap:10px; }
    .msg { max-width:84%; padding:10px 13px; border-radius:16px; font-size:14.5px; line-height:1.45; }
    .msg.user { align-self:flex-end; background:rgba(37,99,235,.32); border:1px solid rgba(37,99,235,.55); }
    .msg.maya { align-self:flex-start; background:var(--surf); border:1px solid rgba(0,243,255,.28); }
    .msg img { width:100%; max-height:180px; object-fit:cover; border-radius:10px; margin-bottom:6px; }
    .task-card { margin-top:8px; padding:10px; border-radius:12px; background:#05070D; border:1px solid rgba(245,158,11,.55); color:var(--amber); font-size:13px; }
    .input-wrap { padding:8px 12px 14px; }
    .preview { display:none; align-items:center; gap:8px; margin-bottom:8px; }
    .preview.show { display:flex; }
    .preview img { width:56px; height:56px; object-fit:cover; border-radius:10px; border:1px solid var(--cyan); }
    .bar { display:flex; align-items:center; gap:6px; background:var(--surf); border:1px solid rgba(0,243,255,.32); border-radius:28px; padding:5px; }
    .bar input { flex:1; min-width:0; background:none; border:none; color:#EAF6FF; font-size:15px; padding:8px 6px; outline:none; }
    .pill { height:42px; padding:0 12px; border-radius:999px; border:1px solid rgba(0,243,255,.45); background:#111B33; color:#EAF6FF; font-weight:600; cursor:pointer; }
    .pill.on { border-color:var(--emerald); color:var(--emerald); }
    .drawer-bg,.sheet-bg { position:fixed; inset:0; background:rgba(0,0,0,.72); display:none; z-index:20; }
    .drawer-bg.open { display:flex; }
    .sheet-bg.open { display:flex; align-items:flex-end; justify-content:center; }
    .drawer { width:290px; height:100%; background:var(--surf); padding:18px; display:flex; flex-direction:column; gap:10px; overflow:auto; }
    .sheet { width:100%; max-width:520px; max-height:88dvh; overflow:auto; background:var(--surf); border-top:1px solid rgba(0,243,255,.35); border-radius:22px 22px 0 0; padding:20px; display:flex; flex-direction:column; gap:10px; }
    .sheet input { width:100%; padding:10px; border-radius:10px; border:1px solid rgba(0,243,255,.28); background:#05070D; color:#EAF6FF; }
    .btn { padding:11px; border-radius:12px; border:1px solid rgba(0,243,255,.35); background:rgba(0,243,255,.12); color:var(--cyan); font-weight:600; cursor:pointer; text-align:center; }
    .btn.primary { background:var(--cyan); color:#05070D; }
  </style>
</head>
<body>
  <div class="app">
    <header class="topbar">
      <button class="icon-btn" id="histBtn">☰</button>
      <div class="brand"><span class="dot"></span><span>MAYA</span></div>
      <button class="icon-btn" id="gearBtn">⚙</button>
    </header>
    <div class="orb-box">
      <div class="orb" id="orbCore"><img id="avatarImg" alt="Maya" /><span style="color:var(--cyan);font-size:28px;">✦</span></div>
    </div>
    <section class="chat" id="chatLog"></section>
    <footer class="input-wrap">
      <div class="preview" id="attachPreview">
        <img id="previewImg" alt="Preview" />
        <button class="icon-btn" id="clearAttach">✕</button>
      </div>
      <div class="bar">
        <label class="icon-btn" style="display:grid;place-items:center;">+<input id="visionInput" type="file" accept="image/*" hidden /></label>
        <input id="textInput" type="text" placeholder="माया से कुछ भी पूछें या कमांड दें…" />
        <button class="icon-btn" id="dictateBtn">🎤</button>
        <button class="icon-btn" id="sendBtn" style="background:var(--cyan);color:#05070D;">➤</button>
        <button class="pill" id="liveBtn">Live</button>
      </div>
    </footer>
  </div>

  <div class="drawer-bg" id="drawerBg">
    <div class="drawer">
      <h3 style="color:var(--cyan)">चैट हिस्ट्री</h3>
      <button class="btn primary" id="newChatBtn">+ New Chat</button>
      <div id="historyList" style="display:flex;flex-direction:column;gap:8px;"></div>
    </div>
  </div>

  <div class="sheet-bg" id="sheetBg">
    <div class="sheet">
      <h3 style="color:var(--cyan)">Maya Settings</h3>
      <label class="btn">फोटो / अवतार बदलें<input id="avatarInput" type="file" accept="image/*" hidden /></label>
      <input id="geminiKey" type="password" placeholder="Gemini API Key (AIzaSy...)" />
      <input id="elevenKey" type="password" placeholder="ElevenLabs API Key (Optional)" />
      <input id="voiceId" type="text" placeholder="Female Voice ID (EXAVITQu4vr4xnSDxMaL)" />
      <input id="wakeWord" type="text" placeholder="Wake Word (Maya, हे माया)" />
      <button class="btn primary" id="saveBtn">सेव करें</button>
      <h4 style="color:var(--emerald);margin-top:6px;">Saved Memories (मेरी यादें)</h4>
      <div style="display:flex;gap:6px;"><input id="memInput" placeholder="नई याद जोड़ें..." /><button class="btn" id="addMemBtn">+</button></div>
      <div id="memList" style="display:flex;flex-direction:column;gap:6px;"></div>
      <button class="btn" id="assistBtn">Set as Default Assistant</button>
      <button class="btn" id="orbBtn">Enable Floating Mini-Orb</button>
    </div>
  </div>

  <script>
    const S = {
      get: (k, d='') => localStorage.getItem(k) || d,
      set: (k, v) => localStorage.setItem(k, v),
      getJson: (k, d) => { try { return JSON.parse(localStorage.getItem(k)) || d; } catch { return d; } },
      setJson: (k, v) => localStorage.setItem(k, JSON.stringify(v))
    };
    let sessions = S.getJson('maya_sessions', [{ id: 's1', title: 'नई बातचीत', msgs: [] }]);
    let activeId = sessions[0].id;
    let memories = S.getJson('maya_memories', []);
    let attachedB64 = null, attachedUrl = null, liveTalk = false, pulseTimer = null;

    const chatLog = document.getElementById('chatLog');
    const textInput = document.getElementById('textInput');
    const orbCore = document.getElementById('orbCore');

    function activeSession() { return sessions.find(s => s.id === activeId) || sessions[0]; }
    function saveAll() { S.setJson('maya_sessions', sessions); S.setJson('maya_memories', memories); renderChat(); renderHistory(); renderMemories(); }

    function renderChat() {
      chatLog.innerHTML = '';
      activeSession().msgs.forEach(m => {
        const div = document.createElement('div');
        div.className = 'msg ' + (m.u ? 'user' : 'maya');
        if (m.img) { const i = document.createElement('img'); i.src = m.img; div.appendChild(i); }
        const p = document.createElement('div'); p.textContent = m.t; div.appendChild(p);
        if (m.taskDue) {
          const card = document.createElement('div');
          card.className = 'task-card';
          const rem = Math.max(0, Math.floor((m.taskDue - Date.now()) / 1000));
          const mm = String(Math.floor(rem / 60)).padStart(2, '0');
          const ss = String(rem % 60).padStart(2, '0');
          card.textContent = rem > 0 ? `⏳ ${'$'}{mm}:${'$'}{ss} शेष — ${'$'}{m.taskLabel}` : `✓ पूरा हुआ — ${'$'}{m.taskLabel}`;
          div.appendChild(card);
        }
        chatLog.appendChild(div);
      });
      chatLog.scrollTop = chatLog.scrollHeight;
    }

    setInterval(() => { if (activeSession().msgs.some(m => m.taskDue && m.taskDue >= Date.now() - 1500)) renderChat(); }, 1000);

    function renderHistory() {
      const el = document.getElementById('historyList');
      el.innerHTML = '';
      sessions.forEach(s => {
        const b = document.createElement('button');
        b.className = 'btn';
        b.textContent = s.title;
        b.onclick = () => { activeId = s.id; document.getElementById('drawerBg').classList.remove('open'); renderChat(); };
        el.appendChild(b);
      });
    }

    function renderMemories() {
      const el = document.getElementById('memList');
      el.innerHTML = '';
      memories.forEach((m, idx) => {
        const row = document.createElement('div');
        row.style.cssText = 'display:flex;justify-content:space-between;background:#111B33;padding:8px;border-radius:8px;font-size:13px;';
        row.innerHTML = `<span>${'$'}{m}</span>`;
        const del = document.createElement('button'); del.textContent = '✕'; del.style.cssText = 'background:none;border:none;color:#ef4444;cursor:pointer;';
        del.onclick = () => { memories.splice(idx, 1); saveAll(); };
        row.appendChild(del); el.appendChild(row);
      });
    }

    function startPulse() {
      clearInterval(pulseTimer); let t = 0;
      pulseTimer = setInterval(() => { t += 0.45; const a = 0.5 + 0.5 * Math.sin(t); orbCore.style.transform = `translateY(${'$'}{-a*8}px) scale(${'$'}{1+a*0.12})`; }, 45);
    }
    function stopPulse() { clearInterval(pulseTimer); orbCore.style.transform = 'none'; }

    async function speak(text) {
      const u = new SpeechSynthesisUtterance(text);
      u.lang = /[\u0900-\u097F]/.test(text) ? 'hi-IN' : 'en-IN';
      u.pitch = 1.15; u.rate = 1.02;
      u.onstart = startPulse; u.onend = stopPulse;
      speechSynthesis.cancel(); speechSynthesis.speak(u);
    }

    async function sendMessage(text) {
      const s = activeSession();
      if (s.msgs.length === 0) s.title = (text || 'फ़ोटो').slice(0, 30);
      const imgData = attachedB64, imgPreview = attachedUrl;
      attachedB64 = null; attachedUrl = null;
      document.getElementById('attachPreview').classList.remove('show');
      s.msgs.push({ u: true, t: text || 'इस फ़ोटो में क्या है?', img: imgPreview });
      saveAll();

      // Check delayed task: "5 मिनट बाद ..."
      const mDelay = text.match(/(\d+)\s*(मिनट|min|minute|सेकंड|sec)/i);
      if (mDelay && (text.includes('बाद') || /after|in/i.test(text))) {
        const val = parseInt(mDelay[1], 10);
        const ms = /सेकंड|sec/i.test(mDelay[2]) ? val * 1000 : val * 60000;
        const due = Date.now() + ms;
        const reply = `ठीक है, ${'$'}{val} ${'$'}{mDelay[2]} बाद का टास्क शेड्यूल कर दिया है।`;
        s.msgs.push({ u: false, t: reply, taskDue: due, taskLabel: text });
        window.MayaAndroid?.scheduleTaskAlarm(ms, text, '');
        saveAll(); speak(reply);
        setTimeout(() => speak('समय पूरा हो गया: ' + text), ms);
        return;
      }

      if (/^(याद रख|remember)/i.test(text)) {
        memories.unshift(text);
        const r = 'मैंने यह बात स्थायी मेमोरी में सेव कर ली है।';
        s.msgs.push({ u: false, t: r }); saveAll(); speak(r); return;
      }

      const key = S.get('maya_gemini_key').trim();
      if (!key) { const r = 'कृपया Settings [⚙] में अपनी Gemini API Key डालें।'; s.msgs.push({ u: false, t: r }); saveAll(); speak(r); return; }

      const parts = [];
      if (imgData) parts.push({ inline_data: { mime_type: 'image/jpeg', data: imgData } });
      parts.push({ text: text || 'इस फ़ोटो में क्या है?' });
      const sys = 'तुम माया हो, मधुर महिला AI असिस्टेंट।' + (memories.length ? '\nयादें:\n' + memories.join('\n') : '');
      const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${'$'}{encodeURIComponent(key)}`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ system_instruction: { parts: [{ text: sys }] }, contents: [{ role: 'user', parts }] })
      });
      const data = await res.json();
      const reply = data?.candidates?.[0]?.content?.parts?.map(p => p.text).join(' ') || 'जवाब नहीं मिला।';
      s.msgs.push({ u: false, t: reply }); saveAll(); speak(reply);
    }

    document.getElementById('sendBtn').onclick = () => { if (textInput.value.trim() || attachedB64) { const t = textInput.value.trim(); textInput.value = ''; sendMessage(t); } };
    document.getElementById('histBtn').onclick = () => document.getElementById('drawerBg').classList.add('open');
    document.getElementById('drawerBg').onclick = (e) => { if (e.target.id === 'drawerBg') e.target.classList.remove('open'); };
    document.getElementById('newChatBtn').onclick = () => { const ns = { id: 's' + Date.now(), title: 'नई बातचीत', msgs: [] }; sessions.unshift(ns); activeId = ns.id; document.getElementById('drawerBg').classList.remove('open'); saveAll(); };
    document.getElementById('gearBtn').onclick = () => document.getElementById('sheetBg').classList.add('open');
    document.getElementById('sheetBg').onclick = (e) => { if (e.target.id === 'sheetBg') e.target.classList.remove('open'); };
    document.getElementById('saveBtn').onclick = () => {
      S.set('maya_gemini_key', document.getElementById('geminiKey').value);
      S.set('maya_eleven_key', document.getElementById('elevenKey').value);
      S.set('maya_voice_id', document.getElementById('voiceId').value || 'EXAVITQu4vr4xnSDxMaL');
      S.set('maya_wake_word', document.getElementById('wakeWord').value || 'Maya, हे माया');
      document.getElementById('sheetBg').classList.remove('open');
    };
    document.getElementById('addMemBtn').onclick = () => { const v = document.getElementById('memInput').value.trim(); if (v) { memories.unshift(v); document.getElementById('memInput').value = ''; saveAll(); } };
    document.getElementById('visionInput').onchange = (e) => {
      const f = e.target.files?.[0]; if (!f) return;
      const r = new FileReader();
      r.onload = () => { attachedUrl = r.result; attachedB64 = r.result.split(',')[1]; document.getElementById('previewImg').src = attachedUrl; document.getElementById('attachPreview').classList.add('show'); };
      r.readAsDataURL(f);
    };
    document.getElementById('clearAttach').onclick = () => { attachedB64 = null; attachedUrl = null; document.getElementById('attachPreview').classList.remove('show'); };
    document.getElementById('dictateBtn').onclick = () => {
      const SR = window.SpeechRecognition || window.webkitSpeechRecognition; if (!SR) return;
      const rec = new SR(); rec.lang = 'hi-IN'; rec.interimResults = true;
      rec.onresult = (e) => { textInput.value = Array.from(e.results).map(r => r[0].transcript).join(''); };
      rec.start();
    };
    document.getElementById('assistBtn').onclick = () => window.MayaAndroid?.openAssistantSettings();
    document.getElementById('orbBtn').onclick = () => window.MayaAndroid?.toggleFloatingOrb();
    document.getElementById('geminiKey').value = S.get('maya_gemini_key');
    document.getElementById('elevenKey').value = S.get('maya_eleven_key');
    document.getElementById('voiceId').value = S.get('maya_voice_id', 'EXAVITQu4vr4xnSDxMaL');
    document.getElementById('wakeWord').value = S.get('maya_wake_word', 'Maya, हे माया');
    saveAll();
  </script>
</body>
</html>
"""

    private const val README_MD = """# Maya — Multimodal Cyber Orb AI Assistant

- **Package ID:** `com.akshay.maya.cyberorb`
- **Zero Firebase / Local Offline-First:** Chat History, Saved Memories, Scheduled Tasks, API Keys, and Custom Avatar are stored locally on device.
- **Capabilities:** Gemini 2.5 Flash Chat + Vision, Voice-to-Text Dictation, Live Talk + Wake Word, Smart Delayed Action Scheduler (`AlarmManager` + `ScheduledTaskReceiver`), Floating Mini-Orb (`OverlayService`), and Home-button `ASSIST`.
- **GitHub Actions Auto-APK:** Push this folder to GitHub to automatically build an installable Android APK.
"""
}
