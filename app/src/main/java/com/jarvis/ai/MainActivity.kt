package com.jarvis.ai

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

class MainActivity : Activity() {
    private lateinit var statusTv: TextView
    private lateinit var workerUrlInput: EditText
    private lateinit var appTokenInput: EditText
    private lateinit var cmdInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(40, 60, 40, 40)
        }

        val title = TextView(this).apply {
            text = "🤖 J.A.R.V.I.S AI"
            textSize = 26f
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
        }

        statusTv = TextView(this).apply {
            text = "Status: Ready"
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 24)
        }

        val dashboardTitle = TextView(this).apply {
            text = "◈ JARVIS COMMAND CENTER"
            textSize = 18f
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }

        val dashboardPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 22, 22, 22)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111C32"))
                setStroke(2, Color.parseColor("#087EAA"))
                cornerRadius = 28f
            }
        }
        fun dashboardLine(label: String, value: String, valueColor: String = "#E2E8F0"): TextView {
            return TextView(this).apply {
                text = "$label   $value"
                textSize = 15f
                setTextColor(Color.parseColor(valueColor))
                setPadding(4, 12, 4, 12)
            }
        }
        val serverStatus = dashboardLine("☁ SERVER", if (prefs.getString("worker_url", "").isNullOrBlank()) "NOT CONFIGURED" else "URL SAVED", "#FBBF24")
        val aiStatus = dashboardLine("◉ AI CONNECTION", "NOT CHECKED", "#FBBF24")
        val voiceStatus = dashboardLine("🎙 VOICE", if (prefs.getBoolean("mr_voice", false)) "MARATHI SELECTED" else "ENGLISH SELECTED", "#22D3EE")
        val accessStatus = dashboardLine("⌘ PHONE CONTROL", if (JarvisAccessibilityService.instance != null) "ACTIVE" else "ACCESSIBILITY OFF", "#FBBF24")
        dashboardPanel.addView(serverStatus)
        dashboardPanel.addView(aiStatus)
        dashboardPanel.addView(voiceStatus)
        dashboardPanel.addView(accessStatus)

        val checkServerBtn = makeBtn("⟳ CHECK SERVER CONNECTION", "#075985") {
            val base = workerUrlInput.text.toString().trim().trimEnd('/')
            if (!base.startsWith("https://")) {
                Toast.makeText(this, "आधी Cloudflare Worker URL सेव्ह करा", Toast.LENGTH_LONG).show()
            } else {
                aiStatus.text = "◉ AI CONNECTION   CHECKING..."
                Thread {
                    var result = "SERVER UNREACHABLE"
                    var color = "#F87171"
                    try {
                        val c = (URL("$base/health").openConnection() as HttpURLConnection)
                        c.connectTimeout = 10000
                        c.readTimeout = 10000
                        val code = c.responseCode
                        val stream = if (code in 200..299) c.inputStream else c.errorStream
                        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        val health = try { JSONObject(body) } catch (_: Exception) { JSONObject() }
                        result = if (code in 200..299) {
                            val keyOk = health.optBoolean("apiKeyConfigured", false)
                            val tokenOk = health.optBoolean("appTokenConfigured", false)
                            "SERVER " + code + " • Gemini key: " + (if (keyOk) "OK" else "MISSING") + " • App token: " + (if (tokenOk) "OK" else "MISSING")
                        } else "HTTP $code"
                        color = if (code in 200..299 && health.optBoolean("apiKeyConfigured") && health.optBoolean("appTokenConfigured")) "#34D399" else "#F87171"
                        c.disconnect()
                    } catch (_: Exception) { }
                    val finalResult = result
                    val finalColor = color
                    runOnUiThread {
                        aiStatus.text = "◉ SERVER CHECK   $finalResult"
                        aiStatus.setTextColor(Color.parseColor(finalColor))
                    }
                }.start()
            }
        }

        workerUrlInput = EditText(this).apply {
            hint = "Cloudflare Worker URL (https://…workers.dev)"
            setText(prefs.getString("worker_url", ""))
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }

        appTokenInput = EditText(this).apply {
            hint = "JARVIS App Token (Cloudflare Secret)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("app_token", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }

        val saveBtn = makeBtn("💾 Secure Server सेटिंग सेव्ह करा", "#0284C7") {
            val workerUrl = workerUrlInput.text.toString().trim().trimEnd('/')
            val appToken = appTokenInput.text.toString().trim()
            if (!workerUrl.startsWith("https://") || !workerUrl.contains(".workers.dev")) {
                Toast.makeText(this, "योग्य Cloudflare Worker HTTPS URL टाका", Toast.LENGTH_LONG).show()
            } else if (appToken.length < 24) {
                Toast.makeText(this, "Cloudflare मधील JARVIS_APP_TOKEN टाका", Toast.LENGTH_LONG).show()
            } else {
                prefs.edit().putString("worker_url", workerUrl).putString("app_token", appToken).apply()
                Toast.makeText(this, "Secure Server सेटिंग सेव्ह झाली", Toast.LENGTH_SHORT).show()
            }
        }

        val permBtn = makeBtn("🔐 Mic, Call & Contacts परवानगी द्या", "#0F766E") {
            requestAllPerms()
        }

        val accBtn = makeBtn("⚙️ Accessibility Service चालू करा (महत्त्वाचे)", "#D97706") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        cmdInput = EditText(this).apply {
            hint = "उदा: Open WhatsApp and show status"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }

        val runCmdBtn = makeBtn("💬 JARVIS ला विचारा / Ask JARVIS", "#16A34A") {
            val txt = cmdInput.text.toString().trim()
            if (txt.isNotEmpty()) {
                val svc = JarvisAccessibilityService.instance
                if (svc != null) {
                    if (svc.isPhoneActionCommand(txt)) svc.executeGoal(txt) else svc.askJarvis(txt)
                } else Toast.makeText(this, "आधी Accessibility Service चालू करा!", Toast.LENGTH_LONG).show()
            }
        }

        val micBtn = makeBtn("🎙️ बोला / Speak to JARVIS", "#00B4D8") {
            val svc = JarvisAccessibilityService.instance
            if (svc == null) {
                Toast.makeText(this, "आधी Accessibility Service चालू करा!", Toast.LENGTH_LONG).show()
            } else {
                svc.listenAndExecute()
            }
        }

        val langSwitch = Button(this).apply {
            val isMr = prefs.getBoolean("mr_voice", false)
            text = if (isMr) "🌐 आवाज भाषा: मराठी (बदलण्यासाठी दाबा)" else "🌐 Voice Language: English-IN (Tap to Switch)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#334155"))
            setOnClickListener {
                val next = !prefs.getBoolean("mr_voice", false)
                prefs.edit().putBoolean("mr_voice", next).apply()
                text = if (next) "🌐 आवाज भाषा: मराठी (बदलण्यासाठी दाबा)" else "🌐 Voice Language: English-IN (Tap to Switch)"
            }
        }

        listOf(title, statusTv, dashboardTitle, dashboardPanel, checkServerBtn, workerUrlInput, appTokenInput, saveBtn, permBtn, accBtn, langSwitch, cmdInput, runCmdBtn, micBtn).forEach {
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, 20)
            root.addView(it, lp)
        }

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        val active = JarvisAccessibilityService.instance != null
        statusTv.text = if (active) "✅ JARVIS Active & Floating Mic ON" else "⚠️ Accessibility Service बंद आहे"
    }

    private fun makeBtn(label: String, hex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hex))
                cornerRadius = 24f
            }
            setPadding(20, 24, 20, 24)
            setOnClickListener { onClick() }
        }
    }

    private fun requestAllPerms() {
        val perms = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_CONTACTS
        )
        val missing = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 101)
        else Toast.makeText(this, "सर्व परवानग्या दिल्या आहेत!", Toast.LENGTH_SHORT).show()
    }
}

class CallReceiver : BroadcastReceiver() {
    companion object {
        private var lastRingTime = 0L
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
        if (state == TelephonyManager.EXTRA_STATE_RINGING) {
            val now = System.currentTimeMillis()
            if (now - lastRingTime < 6000) return
            lastRingTime = now

            @Suppress("DEPRECATION")
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: "Unknown number"
            val callerName = lookupContact(context, number) ?: number
            JarvisAccessibilityService.instance?.handleIncomingCall(callerName)
        }
    }

    private fun lookupContact(ctx: Context, number: String): String? {
        if (number == "Unknown number" || ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
    }
}

class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        var instance: JarvisAccessibilityService? = null
    }

    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var floatBtn: TextView? = null
    private var speechRecognizer: SpeechRecognizer? = null
    @Volatile private var lastApiError: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
            }
        }
        addFloatingMic()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        tts?.shutdown()
        try {
            floatBtn?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        } catch (_: Exception) {}
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addFloatingMic() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val btn = TextView(this).apply {
            text = "🤖 J"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(28, 22, 28, 22)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC0284C7"))
                setStroke(4, Color.parseColor("#00E5FF"))
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 350
        }

        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f; var moved = false
        btn.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (touchX - e.rawX).toInt()
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = startX + dx; params.y = startY + dy
                    wm.updateViewLayout(btn, params); true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) listenAndExecute()
                    true
                }
                else -> false
            }
        }
        wm.addView(btn, params)
        floatBtn = btn
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val isMr = getSharedPreferences("jarvis_prefs", MODE_PRIVATE).getBoolean("mr_voice", false)
        tts?.language = if (isMr) Locale("mr", "IN") else Locale("en", "IN")
        val id = System.currentTimeMillis().toString()
        if (onDone != null) {
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) mainHandler.post { onDone() }
                }
                @Deprecated("Deprecated")
                override fun onError(utteranceId: String?) {
                    mainHandler.post { onDone() }
                }
            })
        }
        val res = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) ?: TextToSpeech.ERROR
        if (res != TextToSpeech.SUCCESS && onDone != null) {
            mainHandler.postDelayed({ onDone() }, 500)
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun handleIncomingCall(caller: String) {
        speak("Incoming call from $caller. Answer or cut?") {
            startListening { heard ->
                val cmd = heard.lowercase()
                val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                if (cmd.contains("answer") || cmd.contains("pick") || cmd.contains("uthao") || cmd.contains("uchal") || cmd.contains("yes") || cmd.contains("उचल")) {
                    if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                        tm.acceptRingingCall()
                    }
                } else if (cmd.contains("cut") || cmd.contains("reject") || cmd.contains("band") || cmd.contains("no") || cmd.contains("कट")) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                        checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                        tm.endCall()
                    }
                }
            }
        }
    }

    fun listenAndExecute() {
        startListening { heard ->
            if (isPhoneActionCommand(heard)) executeGoal(heard) else askJarvis(heard)
        }
    }

    fun isPhoneActionCommand(command: String): Boolean {
        val q = command.lowercase(Locale.ROOT)
        val actionWords = listOf(
            "open ", "launch ", "tap ", "click ", "type ", "scroll ", "go back", "go home",
            "call ", "uninstall ", "उघड", "उघडा", "चालू कर", "उघडून", "दाब", "क्लिक",
            "लिही ", "टाइप", "टाईप", "मागे जा", "होमला जा", "कॉल कर", "फोन कर", "स्क्रोल"
        )
        return actionWords.any { q.contains(it) }
    }

    fun askJarvis(question: String) {
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        val workerUrl = prefs.getString("worker_url", "")?.trim().orEmpty()
        val appToken = prefs.getString("app_token", "")?.trim().orEmpty()
        if (workerUrl.isBlank() || appToken.isBlank()) {
            speak("कृपया आधी सुरक्षित सर्व्हर सेट करा")
            return
        }
        speak("हो, ऐकतोय")
        Thread {
            val prompt = """
                You are JARVIS, a helpful conversational phone assistant.
                Reply directly to the user's actual message; never give a fixed response such as "Yes sir".
                Detect the language of the user's message. If it is Marathi, reply naturally in Marathi using Devanagari.
                If Hindi, reply in Hindi. If English, reply in English.
                For ordinary questions, answer conversationally and clearly. Do not return JSON.
                Do not claim to perform phone actions. If the user asks for a phone action, explain that command execution is handled separately.
                User message: $question
            """.trimIndent()
            val answer = callSecureWorker(workerUrl, appToken, prompt)
            mainHandler.post {
                if (!answer.isNullOrBlank()) speak(answer)
                else speak("माफ करा, AI कडून उत्तर मिळाले नाही. $lastApiError")
            }
        }.start()
    }

    private fun startListening(onResult: (String) -> Unit) {
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
                val lang = if (prefs.getBoolean("mr_voice", false)) "mr-IN" else "en-IN"
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                }
                speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p0: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(p0: Float) {}
                    override fun onBufferReceived(p0: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(err: Int) {}
                    override fun onPartialResults(p0: Bundle?) {}
                    override fun onEvent(p0: Int, p1: Bundle?) {}
                    override fun onResults(res: Bundle?) {
                        val list = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = list?.firstOrNull() ?: return
                        onResult(text)
                    }
                })
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {}
        }
    }

    fun executeGoal(goal: String) {
        val low = goal.lowercase().trim()
        if (low.startsWith("type ") || low.startsWith("लिही ")) {
            val toType = goal.substringAfter(" ")
            if (typeIntoFocusedOrEditable(toType)) speak("Typed") else speak("No text box found")
            return
        }
        if (low == "go home" || low == "home") {
            performGlobalAction(GLOBAL_ACTION_HOME); return
        }
        if (low == "go back" || low == "back") {
            performGlobalAction(GLOBAL_ACTION_BACK); return
        }
        Thread { runAgentLoop(goal, 0, mutableListOf()) }.start()
    }

    private fun runAgentLoop(goal: String, step: Int, history: MutableList<String>) {
        if (step >= 10) { speak("Task stopped"); return }
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        val workerUrl = prefs.getString("worker_url", "")?.trim().orEmpty()
        val appToken = prefs.getString("app_token", "")?.trim().orEmpty()
        if (workerUrl.isBlank() || appToken.isBlank()) {
            speak("Please configure the secure server URL and app token first")
            return
        }

        val capturedNodes = mutableListOf<AccessibilityNodeInfo>()
        val screenDesc = dumpScreenNodes(capturedNodes)
        val appsList = if (step == 0) getInstalledAppNames() else ""

        val prompt = """
            You are JARVIS, an Android phone automation agent.
            User Goal (may be in Marathi/Hindi/English): "$goal"
            Step: $step
            Previous Actions: $history
            ${if (appsList.isNotEmpty()) "Installed Apps: $appsList" else ""}
            Current Screen UI Elements:
            $screenDesc

            Return ONLY valid JSON with one action:
            {"action": "open_app"|"click"|"type"|"scroll"|"back"|"home"|"call"|"uninstall"|"done", "target": "app name or contact", "nodeIndex": -1, "text": "text to type", "reply": "short spoken feedback"}
            Rules:
            - To open ChatGPT/WhatsApp/any app, use "open_app" with target app name.
            - To tap a button/tab/status/project on screen, use "click" with exact "nodeIndex" from UI Elements.
            - To type in a chat/search box, use "type" with "nodeIndex" of editable node and "text". (After typing, next step click Send button).
            - To uninstall an app, use "uninstall" with app name, then click OK/Uninstall in next step.
            - Once goal is finished, return "done".
        """.trimIndent()

        val jsonReply = callSecureWorker(workerUrl, appToken, prompt) ?: run { speak("Gemini API error. $lastApiError"); return }
        try {
            val clean = "{" + jsonReply.substringAfter("{").substringBeforeLast("}") + "}"
            val obj = JSONObject(clean)
            val action = obj.optString("action", "done")
            val target = obj.optString("target", "")
            val idx = obj.optInt("nodeIndex", -1)
            val text = obj.optString("text", "")
            val reply = obj.optString("reply", "")

            history.add("$action($target,$idx)")

            when (action) {
                "open_app" -> {
                    if (launchAppByName(target)) {
                        Thread.sleep(2200)
                        runAgentLoop(goal, step + 1, history)
                    } else speak("App $target not found")
                }
                "click" -> {
                    if (idx in capturedNodes.indices && clickNodeOrParent(capturedNodes[idx])) {
                        Thread.sleep(1600)
                        runAgentLoop(goal, step + 1, history)
                    } else speak("Button not found")
                }
                "type" -> {
                    val typed = if (idx in capturedNodes.indices) setNodeText(capturedNodes[idx], text)
                    else typeIntoFocusedOrEditable(text)
                    if (typed) {
                        Thread.sleep(1000)
                        runAgentLoop(goal, step + 1, history)
                    } else speak("Could not type")
                }
                "scroll" -> {
                    rootInActiveWindow?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    Thread.sleep(1000)
                    runAgentLoop(goal, step + 1, history)
                }
                "back" -> {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    Thread.sleep(1000)
                    runAgentLoop(goal, step + 1, history)
                }
                "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                "call" -> callContactByName(target)
                "uninstall" -> {
                    uninstallAppByName(target)
                    Thread.sleep(1500)
                    runAgentLoop(goal, step + 1, history)
                }
                "done" -> if (reply.isNotEmpty()) speak(reply) else speak("Done sir")
            }
        } catch (_: Exception) {
            speak("Could not understand step")
        }
    }

    private fun callSecureWorker(workerUrl: String, appToken: String, prompt: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$workerUrl/api/generate")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $appToken")
                doOutput = true
                connectTimeout = 20000
                readTimeout = 90000
            }
            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(response) } catch (_: Exception) { JSONObject() }

            if (code !in 200..299) {
                val error = json.optString("error", "Server request failed")
                lastApiError = when (code) {
                    401 -> "Server authentication failed. Check JARVIS_APP_TOKEN."
                    429 -> "Server rate limit reached. Please wait and try again."
                    502, 503, 504 -> "Gemini server is temporarily unavailable (HTTP $code). Try again later."
                    else -> "Secure server HTTP $code: $error".take(300)
                }
                return null
            }

            val candidates = json.optJSONArray("candidates")
            val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val resultText = parts?.optJSONObject(0)?.optString("text")
            if (resultText.isNullOrBlank()) {
                lastApiError = "Gemini returned no text. Check server logs or quota."
                null
            } else {
                lastApiError = ""
                resultText
            }
        } catch (_: java.net.UnknownHostException) {
            lastApiError = "No internet connection. Connect to Wi-Fi or mobile data."
            null
        } catch (_: java.net.SocketTimeoutException) {
            lastApiError = "Secure server connection timed out. Try again."
            null
        } catch (e: Exception) {
            lastApiError = "Secure server connection failed: " + e.javaClass.simpleName
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun dumpScreenNodes(outNodes: MutableList<AccessibilityNodeInfo>): String {
        val root = rootInActiveWindow ?: return "Empty screen"
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || outNodes.size >= 60) return
            val txt = n.text?.toString()?.trim() ?: ""
            val desc = n.contentDescription?.toString()?.trim() ?: ""
            if (txt.isNotEmpty() || desc.isNotEmpty() || n.isEditable || n.isClickable) {
                val i = outNodes.size
                outNodes.add(n)
                sb.append("[$i] text=\"$txt\" desc=\"$desc\" click=${n.isClickable} edit=${n.isEditable}\n")
            }
            for (c in 0 until n.childCount) walk(n.getChild(c))
        }
        walk(root)
        return sb.toString()
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        while (cur != null) {
            if (cur.isClickable) return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            cur = cur.parent
        }
        return false
    }

    private fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun typeIntoFocusedOrEditable(text: String): Boolean {
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        dumpScreenNodes(nodes)
        val edit = nodes.firstOrNull { it.isFocused && it.isEditable } ?: nodes.firstOrNull { it.isEditable } ?: return false
        return setNodeText(edit, text)
    }

    private fun getInstalledAppNames(): String {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(i, 0).take(50)
            .joinToString(", ") { it.loadLabel(packageManager).toString() }
    }

    private fun launchAppByName(name: String): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(i, 0).firstOrNull {
            it.loadLabel(packageManager).toString().contains(name, ignoreCase = true)
        } ?: return false
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
        return true
    }

    private fun uninstallAppByName(name: String) {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(i, 0).firstOrNull {
            it.loadLabel(packageManager).toString().contains(name, ignoreCase = true)
        } ?: return
        val del = Intent(Intent.ACTION_DELETE, Uri.parse("package:${match.activityInfo.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(del)
    }

    @SuppressLint("MissingPermission")
    private fun callContactByName(name: String) {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"), null
        )?.use { c ->
            if (c.moveToFirst()) {
                val num = c.getString(1)
                val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                startActivity(callIntent)
                speak("Calling ${c.getString(0)}")
            } else speak("Contact $name not found")
        }
    }
}