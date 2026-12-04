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
    private lateinit var apiInput: EditText
    private lateinit var modelInput: EditText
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

        apiInput = EditText(this).apply {
            hint = "Gemini API Key येथे पेस्ट करा..."
            setText(prefs.getString("api_key", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 24, 24, 24)
        }

        modelInput = EditText(this).apply {
            hint = "Model (e.g. gemini-3.8-flash)"
            setText(prefs.getString("model_id", "gemini-3.8-flash"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(24, 20, 24, 20)
        }

        val saveBtn = makeBtn("💾 API Key व Model सेव्ह करा", "#0284C7") {
            prefs.edit()
                .putString("api_key", apiInput.text.toString().trim())
                .putString("model_id", modelInput.text.toString().trim().ifEmpty { "gemini-3.8-flash" })
                .apply()
            Toast.makeText(this, "Saved!", Toast.LENGTH_SHORT).show()
        }

        val permBtn = makeBtn("🔐 Mic, Call & Contacts परवानगी द्या", "#0F766E") {
            requestAllPerms()
        }

        val wakeBtn = makeBtn("🎧 Hey JARVIS सतत ऐकणे सुरू / बंद", "#7C3AED") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 102)
            } else {
                val running = getSharedPreferences("jarvis_prefs", MODE_PRIVATE).getBoolean("wake_enabled", false)
                if (running) {
                    stopService(Intent(this, JarvisWakeWordService::class.java))
                    getSharedPreferences("jarvis_prefs", MODE_PRIVATE).edit().putBoolean("wake_enabled", false).apply()
                    Toast.makeText(this, "Wake listening बंद केले", Toast.LENGTH_SHORT).show()
                } else {
                    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 103)
                    }
                    startForegroundService(Intent(this, JarvisWakeWordService::class.java))
                    getSharedPreferences("jarvis_prefs", MODE_PRIVATE).edit().putBoolean("wake_enabled", true).apply()
                    Toast.makeText(this, "JARVIS wake listening सुरू केले", Toast.LENGTH_SHORT).show()
                }
            }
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

        val runCmdBtn = makeBtn("🚀 कमांड चालवा (Run Text Command)", "#16A34A") {
            val txt = cmdInput.text.toString().trim()
            val svc = JarvisAccessibilityService.instance
            if (svc == null) {
                Toast.makeText(this, "आधी Accessibility Service चालू करा!", Toast.LENGTH_LONG).show()
            } else if (txt.isNotEmpty()) {
                svc.executeGoal(txt)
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

        listOf(title, statusTv, apiInput, modelInput, saveBtn, permBtn, wakeBtn, accBtn, langSwitch, cmdInput, runCmdBtn, micBtn).forEach {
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
        speak("Yes sir") {
            startListening { heard -> executeGoal(heard) }
        }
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

        // Handle explicit calls to spoken numeric phone numbers locally.
        // If no digits were recognized, let Gemini resolve a saved contact name instead.
        val numberMatch = Regex("""(?<!\d)\+?\d[\d\s().-]{7,}\d(?!\d)""").find(goal)
        val asksToCallNumber = listOf(
            "call", "phone", "dial", "फोन लाव", "फोन कर", "कॉल कर", "कॉल लाव",
            "या नंबरवर", "या नंबरला", "या क्रमांकावर", "या क्रमांकाला",
            "is number par call", "is number ko call", "number par phone"
        ).any { low.contains(it) }
        if (asksToCallNumber && numberMatch != null) {
            val number = numberMatch.value.replace(Regex("""[\s().-]"""), "")
            if (number.removePrefix("+").length in 10..13) {
                callPhoneNumber(number)
            } else {
                speak("कृपया योग्य फोन नंबर पुन्हा सांगा")
            }
            return
        }

        val typePrefixes = listOf("type ", "type:", "लिही ", "लिहा ", "टाइप ", "टाईप ", "मजकूर लिही ", "मजकूर टाइप करा ")
        val typePrefix = typePrefixes.firstOrNull { low.startsWith(it) }
        if (typePrefix != null) {
            val toType = goal.substring(typePrefix.length).trim()
            if (toType.isNotEmpty()) {
                if (typeIntoFocusedOrEditable(toType)) speak("Typed") else speak("No text box found")
            } else speak("What should I type?")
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
        val apiKey = prefs.getString("api_key", "") ?: ""
        val modelId = prefs.getString("model_id", "gemini-3.8-flash")?.trim()?.ifEmpty { "gemini-3.8-flash" } ?: "gemini-3.8-flash"
        if (apiKey.isEmpty()) { speak("Please save Gemini API key first"); return }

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
            {"action": "open_app"|"click"|"type"|"scroll"|"scroll_back"|"back"|"home"|"call"|"uninstall"|"done", "target": "app name or contact", "nodeIndex": -1, "text": "text to type", "reply": "short spoken feedback"}
            Rules:
            - Understand Marathi, Hindi, and English commands, including natural mixed-language speech.
            - For requests to open YouTube, use "open_app" with target "YouTube".
            - For "Shorts", "short video", "shorts दाखव", or similar, open YouTube if needed, then locate and click the visible Shorts tab or search for the user's requested Shorts topic using the visible search field.
            - For "next video", "पुढचा video", or "पुढचा short", use "scroll" on the active Shorts/video feed to move forward one item, then inspect the new screen.
            - For "previous video", "मागचा video", or "मागचा short", use "scroll_back" on the active Shorts/video feed to move backward one item, then inspect the new screen.
            - Do not claim a video changed unless the screen visibly changes; YouTube may use gesture-based feeds that do not expose accessibility scrolling, in which case explain the limitation.
            - For requests such as "open ChatGPT and ask it [question]", first use "open_app" with target "ChatGPT".
            - After opening an app, inspect the NEW screen UI on the next step; do not assume the old screen is still active.
            - Find the message/search/editable field and use "type" with its exact nodeIndex and the complete requested text.
            - If the user explicitly asked to ask/send/submit the message, then on the next step click the visible Send/Submit button. Do not send if the user only asked to draft or type.
            - After sending, wait for the app response; inspect the screen again and scroll if needed. Read the visible response text and give the user a concise spoken summary in "reply".
            - If a screen has no editable field or Send button, explain that instead of claiming success.
            - To tap a button/tab/status/project on screen, use "click" with exact "nodeIndex" from UI Elements.
            - To uninstall an app, use "uninstall" with app name, then click OK/Uninstall in next step only when the user explicitly requested uninstall.
            - Never enter or submit banking credentials, PINs, passwords, or OTPs; never initiate payments, transfers, purchases, or financial approvals. Leave those actions to the user.
            - Never claim an action succeeded unless the UI confirms it.
            - Once goal is finished, return "done".
        """.trimIndent()

        val jsonReply = callGeminiWithFallback(apiKey, modelId, prompt) ?: run { speak("Gemini API error. $lastApiError"); return }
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
                "scroll_back" -> {
                    rootInActiveWindow?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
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

    private fun callGeminiWithFallback(apiKey: String, primary: String, prompt: String): String? {
        lastApiError = "No response from Gemini."
        // Try the selected model first, then the supported low-latency Flash-Lite fallback.
        val models = listOf(primary, "gemini-3.5-flash-lite").distinct()
        for (m in models) {
            for (attempt in 0..2) {
                val res = callGemini(apiKey, m, prompt)
                if (res != null) return res

                val modelMissing = lastApiError.startsWith("MODEL_NOT_FOUND:")
                val retryable = lastApiError.startsWith("HTTP 503") ||
                    lastApiError.startsWith("HTTP 502") ||
                    lastApiError.startsWith("HTTP 504") ||
                    lastApiError.startsWith("HTTP 500") ||
                    lastApiError.startsWith("Connection timed out.")
                if (modelMissing) break
                if (!retryable) return null

                if (attempt < 2) {
                    try { Thread.sleep(2000L * (1 shl attempt)) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        lastApiError = "Request cancelled."
                        return null
                    }
                }
            }
            // If this model stayed overloaded or was not found, move to the fallback model.
        }
        if (lastApiError.startsWith("MODEL_NOT_FOUND:")) {
            lastApiError = "No supported Gemini model responded. Check model availability in Google AI Studio."
        } else {
            lastApiError = "Gemini models are temporarily unavailable. Please try again later. Last error: $lastApiError"
        }
        return null
    }

    private fun callGemini(apiKey: String, model: String, prompt: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
                doOutput = true
                // Allow slower mobile networks and Gemini response generation.
                connectTimeout = 30000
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
                val error = json.optJSONObject("error")
                val status = error?.optString("status", "") ?: ""
                val message = error?.optString("message", "") ?: ""
                lastApiError = when {
                    code == 401 || message.contains("API key", true) -> "Invalid API key. Check it in Google AI Studio and save it again."
                    code == 403 -> "Access denied. Check API enablement and API-key restrictions."
                    code == 429 -> {
                        val detail = when {
                            status.equals("RESOURCE_EXHAUSTED", true) -> "Google Gemini quota संपली आहे किंवा request limit पूर्ण झाली आहे."
                            message.contains("per minute", true) -> "Gemini प्रति-मिनिट request limit पूर्ण झाली आहे."
                            message.contains("per day", true) -> "Gemini आजची quota limit पूर्ण झाली आहे."
                            else -> "Gemini quota किंवा rate limit पूर्ण झाली आहे."
                        }
                        "$detail Google AI Studio मधील Usage / Rate limits तपासा. $message".take(450)
                    }
                    code == 404 -> "MODEL_NOT_FOUND: $model"
                    else -> "HTTP $code " + (if (status.isNotBlank()) status else message).take(180)
                }
                return null
            }

            val candidates = json.optJSONArray("candidates")
            val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val resultText = parts?.optJSONObject(0)?.optString("text")
            if (resultText.isNullOrBlank()) {
                lastApiError = "Gemini returned no text. Check response or safety settings."
                null
            } else {
                lastApiError = ""
                resultText
            }
        } catch (e: java.net.UnknownHostException) {
            lastApiError = "No internet connection. Connect to Wi-Fi or mobile data."
            null
        } catch (e: java.net.SocketTimeoutException) {
            lastApiError = "Connection timed out. Try again."
            null
        } catch (e: Exception) {
            lastApiError = "Connection failed: " + e.javaClass.simpleName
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
    private fun callPhoneNumber(number: String) {
        val uri = Uri.fromParts("tel", number, null)
        try {
            if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                speak("Calling $number")
            } else {
                // If direct-call permission was not granted, open the dialer without placing the call.
                startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                speak("Dialer opened. Please tap call to continue.")
            }
        } catch (_: SecurityException) {
            startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            speak("Dialer opened. Please tap call to continue.")
        } catch (_: Exception) {
            speak("Could not open phone dialer")
        }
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