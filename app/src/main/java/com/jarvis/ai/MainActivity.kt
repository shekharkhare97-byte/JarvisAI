package com.jarvis.ai

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

    private lateinit var networkTv: TextView
    private lateinit var batteryTv: TextView
    private lateinit var aiStatusTv: TextView
    private lateinit var phoneStatusTv: TextView
    private lateinit var voiceStatusTv: TextView
    private lateinit var activityTv: TextView
    private lateinit var clockTv: TextView
    private var chatTts: TextToSpeech? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0 && ::batteryTv.isInitialized) {
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1
                val healthText = when (health) {
                    BatteryManager.BATTERY_HEALTH_GOOD -> "Health: Good"
                    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
                    BatteryManager.BATTERY_HEALTH_DEAD -> "Health: Dead"
                    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
                    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Health issue"
                    else -> "Health: Unknown"
                }
                val powerText = when (status) {
                    BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
                    BatteryManager.BATTERY_STATUS_FULL -> "Full"
                    else -> "On battery"
                }
                batteryTv.text = "Battery ${level * 100 / scale}%  •  $powerText\n$healthText"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#06111E")
        window.navigationBarColor = Color.parseColor("#06111E")
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        chatTts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val isMr = prefs.getBoolean("mr_voice", true)
                chatTts?.language = if (isMr) Locale("mr", "IN") else Locale("en", "IN")
            }
        }
        if (prefs.getString("worker_url", "").isNullOrBlank()) {
            prefs.edit().putString("worker_url", "https://jarvis-ai.shekharkhare97.workers.dev").apply()
        }

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 24)
            setBackgroundColor(Color.parseColor("#06111E"))
        }
        scroll.addView(root)

        fun label(text: String, size: Float = 14f, color: String = "#DDF7FF", bold: Boolean = false): TextView =
            TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(Color.parseColor(color))
                if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            }

        fun panel(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#102238"))
                setStroke(1, Color.parseColor("#15506A"))
                cornerRadius = 24f
            }
        }

        fun addGap(height: Int = 12) {
            root.addView(android.view.View(this), LinearLayout.LayoutParams(1, height))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("J.A.R.V.I.S", 25f, "#51DFFF", true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(label("● DASHBOARD READY", 11f, "#4ADE80", true))
        root.addView(header)

        statusTv = label("Initializing your AI command center…", 12f, "#9BB8CC").apply {
            gravity = Gravity.CENTER
            setPadding(0, 7, 0, 4)
        }
        root.addView(statusTv)
        clockTv = label("LIVE  •  " + java.text.SimpleDateFormat("hh:mm a", Locale.getDefault()).format(java.util.Date()), 12f, "#6EDCF5", true).apply {
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 14)
        }
        root.addView(clockTv)

        val hero = panel().apply { gravity = Gravity.CENTER; setPadding(18, 18, 18, 20) }
        hero.addView(AiFaceView(this), LinearLayout.LayoutParams(-1, 190))
        hero.addView(label("काय करूया आज?", 23f, "#FFFFFF", true).apply { gravity = Gravity.CENTER; setPadding(0, 8, 0, 2) })
        hero.addView(label("बोला... मी ऐकतोय !", 15f, "#A9D9EA").apply { gravity = Gravity.CENTER })
        hero.addView(label("Hey Owner!", 17f, "#55DFFF", true).apply { gravity = Gravity.CENTER; setPadding(0, 10, 0, 2) })
        hero.addView(label("मी तुमच्यासाठी तयार आहे...", 13f, "#D6EAF4").apply { gravity = Gravity.CENTER })
        root.addView(hero)

        addGap()
        val liveRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val networkCard = panel()
        networkCard.addView(label("◉  NETWORK", 11f, "#7ECDE2", true))
        networkTv = label("Checking connection…", 15f, "#FFFFFF", true)
        networkCard.addView(networkTv)
        val batteryCard = panel()
        batteryCard.addView(label("▰  BATTERY STATUS", 11f, "#7ECDE2", true))
        batteryTv = label("Checking battery…", 15f, "#FFFFFF", true)
        batteryCard.addView(batteryTv)
        liveRow.addView(networkCard, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 6 })
        liveRow.addView(batteryCard, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 6 })
        root.addView(liveRow)

        addGap()
        val aiCard = panel()
        aiCard.addView(label("✦  AI CONNECTION", 12f, "#7ECDE2", true))
        aiStatusTv = label("Checking secure Gemini connection…", 17f, "#FBBF24", true)
        aiCard.addView(aiStatusTv)
        aiCard.addView(label("Smart AI Assistant  •  SECURE API  •  Key Protected", 11f, "#9BB8CC"))
        root.addView(aiCard)

        addGap()
        val twoCards = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val voiceCard = panel()
        voiceCard.addView(label("🎙  VOICE ASSISTANT", 11f, "#7ECDE2", true))
        voiceStatusTv = label(if (prefs.getBoolean("mr_voice", true)) "Marathi Ready" else "English Ready", 15f, "#FFFFFF", true)
        voiceCard.addView(voiceStatusTv)
        voiceCard.addView(label("मराठी, हिन्दी, English", 11f, "#9BB8CC"))
        val phoneCard = panel()
        phoneCard.addView(label("▣  PHONE CONTROL", 11f, "#7ECDE2", true))
        phoneStatusTv = label(if (JarvisAccessibilityService.instance != null) "Accessibility Active" else "Accessibility Off", 14f, "#FFFFFF", true)
        phoneCard.addView(phoneStatusTv)
        phoneCard.addView(label("Calls, Apps, Camera", 11f, "#9BB8CC"))
        twoCards.addView(voiceCard, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 6 })
        twoCards.addView(phoneCard, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 6 })
        root.addView(twoCards)

        addGap()
        val securityCard = panel()
        securityCard.addView(label("⬡  SECURITY", 12f, "#7ECDE2", true))
        securityCard.addView(label("Device security status", 16f, "#FFFFFF", true))
        securityCard.addView(label("Sensitive-action PIN verification is not enabled yet", 11f, "#FBBF24"))
        root.addView(securityCard)

        addGap()
        val logCard = panel()
        logCard.addView(label("▤  ACTIVITY LOG", 12f, "#7ECDE2", true))
        activityTv = label("Waiting for secure server check…", 13f, "#C7E4F0")
        logCard.addView(activityTv)
        root.addView(logCard)

        addGap(16)
        cmdInput = EditText(this).apply {
            hint = "JARVIS ला काही विचारा किंवा Command लिहा..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#83A9BC"))
            textSize = 15f
            setPadding(18, 16, 18, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D1D2E"))
                setStroke(1, Color.parseColor("#23718D"))
                cornerRadius = 22f
            }
            minLines = 1
            maxLines = 4
        }
        root.addView(cmdInput, LinearLayout.LayoutParams(-1, -2))

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val sendBtn = makeBtn("➤  SEND", "#087F9E") {
            val text = cmdInput.text.toString().trim()
            if (text.isNotEmpty()) {
                val svc = JarvisAccessibilityService.instance
                activityTv.text = "You: $text"
                if (svc != null && svc.isPhoneActionCommand(text)) svc.executeGoal(text)
                else sendChatMessage(text)
                cmdInput.text.clear()
            }
        }
        val micBtn = makeBtn("🎙  MIC", "#116B65") {
            startChatVoiceInput()
        }
        actionRow.addView(sendBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = 6 })
        actionRow.addView(micBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = 6 })
        root.addView(actionRow)

        addGap()
        val setupCard = panel()
        setupCard.addView(label("DEVICE SETUP", 11f, "#7ECDE2", true))
        setupCard.addView(makeBtn("🔐  Mic, Call & Contacts Permissions", "#155B65") { requestAllPerms() })
        setupCard.addView(makeBtn("⚙  Enable Phone Control", "#79521A") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        setupCard.addView(makeBtn("🌐  Voice Language: मराठी / हिन्दी / English", "#334B65") {
            val next = when (prefs.getString("voice_language", "mr-IN")) {
                "mr-IN" -> "hi-IN"
                "hi-IN" -> "en-IN"
                else -> "mr-IN"
            }
            prefs.edit().putString("voice_language", next).putBoolean("mr_voice", next == "mr-IN").apply()
            val label = when (next) { "mr-IN" -> "Marathi Ready"; "hi-IN" -> "Hindi Ready"; else -> "English Ready" }
            val toast = when (next) { "mr-IN" -> "मराठी आवाज निवडला"; "hi-IN" -> "हिन्दी आवाज निवडला"; else -> "English voice selected" }
            voiceStatusTv.text = label
            chatTts?.language = when (next) { "mr-IN" -> Locale("mr", "IN"); "hi-IN" -> Locale("hi", "IN"); else -> Locale("en", "IN") }
            Toast.makeText(this, toast, Toast.LENGTH_SHORT).show()
        })
        root.addView(setupCard)

        addGap(10)
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4, 12, 4, 8)
            background = GradientDrawable().apply { setColor(Color.parseColor("#0C1B2B")); cornerRadius = 20f }
        }
        val navItems = listOf("⌂\nHome", "🎙\nVoice", "▣\nDevices", "⬡\nSecurity", "⚙\nSettings")
        navItems.forEachIndexed { index, name ->
            val b = TextView(this).apply {
                text = name
                gravity = Gravity.CENTER
                textSize = 10f
                setTextColor(Color.parseColor(if (index == 0) "#55DFFF" else "#B7D0DE"))
                setPadding(3, 4, 3, 4)
                setOnClickListener {
                    when (index) {
                        0 -> scroll.smoothScrollTo(0, 0)
                        1 -> if (JarvisAccessibilityService.instance != null) JarvisAccessibilityService.instance?.listenAndExecute()
                             else Toast.makeText(this@MainActivity, "Accessibility चालू करा", Toast.LENGTH_SHORT).show()
                        2 -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        3 -> Toast.makeText(this@MainActivity, "Sensitive-action PIN protection is not enabled yet", Toast.LENGTH_LONG).show()
                        4 -> scroll.smoothScrollTo(0, setupCard.top)
                    }
                }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)

        setContentView(scroll)
        refreshLiveStatus()
        try { registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) {}
        refreshAiStatus()
    }

    private fun sendChatMessage(question: String) {
        val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
        val workerUrl = prefs.getString("worker_url", "")?.trim().orEmpty()
        val appToken = prefs.getString("app_token", "")?.trim().orEmpty()
        if (workerUrl.isBlank() || appToken.isBlank()) {
            activityTv.text = "AI not activated • Secure server credentials are missing"
            Toast.makeText(this, "Secure AI server is not activated yet", Toast.LENGTH_LONG).show()
            return
        }
        activityTv.text = "You: $question\nJARVIS is thinking…"
        Thread {
            val prompt = """
                You are JARVIS, a helpful conversational phone assistant.
                Reply to the user's actual message, never with a fixed acknowledgement.
                Detect the message language. Reply in natural Marathi (Devanagari), Hindi, or English matching the user.
                Answer ordinary questions clearly. Do not return JSON or claim phone actions were performed.
                User message: $question
            """.trimIndent()
            val response = requestSecureAi(workerUrl, appToken, prompt)
            runOnUiThread {
                if (response.first) {
                    activityTv.text = "JARVIS: ${response.second}"
                    val language = prefs.getString("voice_language", if (prefs.getBoolean("mr_voice", true)) "mr-IN" else "en-IN")
                    chatTts?.language = when (language) { "mr-IN" -> Locale("mr", "IN"); "hi-IN" -> Locale("hi", "IN"); else -> Locale("en", "IN") }
                    chatTts?.speak(response.second, TextToSpeech.QUEUE_FLUSH, null, "jarvis_chat_reply")
                } else {
                    activityTv.text = "AI reply failed • ${response.second}"
                    Toast.makeText(this, response.second, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun requestSecureAi(workerUrl: String, appToken: String, prompt: String): Pair<Boolean, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$workerUrl/api/generate").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $appToken")
                doOutput = true
                connectTimeout = 20000
                readTimeout = 90000
            }
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) return Pair(false, "Secure server HTTP $code")
            val parts = JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = parts?.optJSONObject(0)?.optString("text").orEmpty()
            if (answer.isBlank()) Pair(false, "Gemini returned an empty answer") else Pair(true, answer)
        } catch (_: java.net.UnknownHostException) {
            Pair(false, "Internet connection unavailable")
        } catch (_: java.net.SocketTimeoutException) {
            Pair(false, "Server connection timed out")
        } catch (e: Exception) {
            Pair(false, "AI connection failed: ${e.javaClass.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    private var chatSpeechRecognizer: SpeechRecognizer? = null

    private fun startChatVoiceInput() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 102)
            Toast.makeText(this, "Microphone permission द्या आणि पुन्हा MIC दाबा", Toast.LENGTH_LONG).show()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "या फोनवर Speech Recognition उपलब्ध नाही", Toast.LENGTH_LONG).show()
            return
        }
        try {
            chatSpeechRecognizer?.destroy()
            chatSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            chatSpeechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { activityTv.text = "JARVIS: ऐकतोय… बोला." }
                override fun onBeginningOfSpeech() { activityTv.text = "JARVIS: तुमचं बोलणं ऐकत आहे…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { activityTv.text = "JARVIS: तुमचा प्रश्न समजून घेत आहे…" }
                override fun onError(error: Int) {
                    activityTv.text = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "आवाज समजला नाही. पुन्हा प्रयत्न करा."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "काही ऐकू आले नाही. MIC पुन्हा दाबा."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission आवश्यक आहे."
                        else -> "Voice input error ($error). पुन्हा प्रयत्न करा."
                    }
                    chatSpeechRecognizer?.destroy()
                    chatSpeechRecognizer = null
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    chatSpeechRecognizer?.destroy()
                    chatSpeechRecognizer = null
                    if (spoken.isNotBlank()) {
                        cmdInput.setText(spoken)
                        sendChatMessage(spoken)
                    } else activityTv.text = "आवाज समजला नाही. पुन्हा MIC दाबा."
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                val selectedLanguage = getSharedPreferences("jarvis_prefs", MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, selectedLanguage)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "मराठी, हिन्दी किंवा English मध्ये बोला")
            }
            chatSpeechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            chatSpeechRecognizer?.destroy()
            chatSpeechRecognizer = null
            Toast.makeText(this, "Voice सुरू झाले नाही: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshLiveStatus() {
        if (::networkTv.isInitialized) {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val network = cm.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            networkTv.text = when {
                caps == null -> "Offline"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Connected"
            }
        }
        if (::phoneStatusTv.isInitialized) {
            phoneStatusTv.text = if (JarvisAccessibilityService.instance != null) "Accessibility Active" else "Accessibility Off"
        }
        if (::statusTv.isInitialized) {
            statusTv.text = if (JarvisAccessibilityService.instance != null) "JARVIS Active • Floating Assistant Ready" else "Dashboard Ready • Enable Accessibility for phone control"
        }
    }

    private fun refreshAiStatus() {
        if (!::aiStatusTv.isInitialized) return
        aiStatusTv.text = "Checking secure AI gateway…"
        aiStatusTv.setTextColor(Color.parseColor("#FBBF24"))
        val workerUrl = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
            .getString("worker_url", "https://jarvis-ai.shekharkhare97.workers.dev")?.trim().orEmpty()
        Thread {
            var conn: HttpURLConnection? = null
            val result = try {
                conn = (URL(workerUrl + "/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) "Gateway HTTP " + code
                else {
                    val data = JSONObject(raw)
                    val apiReady = data.optBoolean("apiKeyConfigured", false)
                    val tokenReady = data.optBoolean("appTokenConfigured", false)
                    when {
                        apiReady && tokenReady -> "Gateway online • Gemini key and server authentication configured"
                        !apiReady && !tokenReady -> "Gateway online • Gemini key and app authentication need setup"
                        !apiReady -> "Gateway online • Gemini API key needs setup"
                        else -> "Gateway online • App authentication needs setup"
                    }
                }
            } catch (_: Exception) {
                "Secure AI gateway is unreachable"
            } finally {
                conn?.disconnect()
            }
            runOnUiThread {
                val ready = result.contains("Gemini key and server authentication configured")
                aiStatusTv.text = result
                aiStatusTv.setTextColor(Color.parseColor(if (ready) "#4ADE80" else "#FBBF24"))
                activityTv.text = "Gateway health check • " + if (ready) "Server secrets configured" else "Setup or connection check required"
            }
        }.start()
    }
    override fun onResume() {
        super.onResume()
        if (::statusTv.isInitialized) refreshLiveStatus()
        if (::aiStatusTv.isInitialized) refreshAiStatus()
    }

    override fun onDestroy() {
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        chatSpeechRecognizer?.destroy()
        chatSpeechRecognizer = null
        chatTts?.shutdown()
        chatTts = null
        super.onDestroy()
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

private class AiFaceView(context: Context) : android.view.View(context) {
    private val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val face = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val rx = width.coerceAtMost(height).toFloat() * 0.27f
        val ry = height * 0.43f
        glow.color = Color.parseColor("#2437DDF5")
        canvas.drawCircle(cx, cy, rx * 1.48f, glow)
        face.color = Color.parseColor("#102D46")
        canvas.drawOval(android.graphics.RectF(cx-rx, cy-ry, cx+rx, cy+ry), face)
        line.color = Color.parseColor("#52DFFF")
        canvas.drawOval(android.graphics.RectF(cx-rx, cy-ry, cx+rx, cy+ry), line)
        line.color = Color.parseColor("#8DEBFF")
        canvas.drawLine(cx-rx*0.52f, cy-ry*0.18f, cx-rx*0.12f, cy-ry*0.18f, line)
        canvas.drawLine(cx+rx*0.12f, cy-ry*0.18f, cx+rx*0.52f, cy-ry*0.18f, line)
        glow.color = Color.parseColor("#FF52DFFF")
        canvas.drawCircle(cx-rx*0.32f, cy-ry*0.18f, rx*0.07f, glow)
        canvas.drawCircle(cx+rx*0.32f, cy-ry*0.18f, rx*0.07f, glow)
        line.color = Color.parseColor("#52DFFF")
        canvas.drawLine(cx, cy-ry*0.02f, cx-rx*0.08f, cy+ry*0.22f, line)
        canvas.drawLine(cx-rx*0.08f, cy+ry*0.22f, cx+rx*0.08f, cy+ry*0.22f, line)
        canvas.drawArc(android.graphics.RectF(cx-rx*0.32f, cy+ry*0.28f, cx+rx*0.32f, cy+ry*0.55f), 15f, 150f, false, line)
        glow.color = Color.parseColor("#6652DFFF")
        canvas.drawCircle(cx, cy+ry*0.82f, rx*0.82f, glow)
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

    fun testAiConnection(onResult: (Boolean, String) -> Unit) {
        Thread {
            val prefs = getSharedPreferences("jarvis_prefs", MODE_PRIVATE)
            val workerUrl = prefs.getString("worker_url", "")?.trim().orEmpty()
            val appToken = prefs.getString("app_token", "")?.trim().orEmpty()
            val result = if (workerUrl.isBlank() || appToken.isBlank()) {
                Pair(false, "URL OR APP TOKEN NOT SAVED")
            } else {
                val answer = callSecureWorker(workerUrl, appToken, "Reply with exactly: JARVIS connection OK")
                if (answer.isNullOrBlank()) Pair(false, lastApiError)
                else Pair(true, "AI ONLINE • AUTH OK • " + answer.trim().take(60))
            }
            mainHandler.post { onResult(result.first, result.second) }
        }.start()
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