package com.jarvis.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.*
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var status: TextView
    private lateinit var command: EditText
    private lateinit var battery: TextView
    private lateinit var network: TextView
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var voiceLanguage = "mr-IN"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(5, 12, 28)
        window.navigationBarColor = Color.rgb(5, 12, 28)
        tts = TextToSpeech(this, this)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(5, 12, 28)) }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(28))
        }
        scroll.addView(page)
        page.addView(text("J.A.R.V.I.S", 30, Color.WHITE, true, Gravity.CENTER))
        page.addView(text("PERSONAL AI COMMAND CENTER", 10, Color.rgb(79, 214, 255), true, Gravity.CENTER))
        val orb = TextView(this).apply {
            text = "J"; textSize = 52f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(20, 190, 230), Color.rgb(20, 70, 150), Color.rgb(12, 24, 58))).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.rgb(91, 226, 255))
            }
            elevation = dp(16).toFloat()
        }
        page.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(22), 0, dp(18)); addView(orb, LinearLayout.LayoutParams(dp(142), dp(142))) })
        status = text("SYSTEM ONLINE  •  READY", 12, Color.rgb(93, 235, 190), true, Gravity.CENTER)
        page.addView(status)
        page.addView(text("काय करूया आज?", 24, Color.WHITE, true, Gravity.CENTER).apply { setPadding(0, dp(18), 0, dp(4)) })
        page.addView(text("बोला... मी ऐकतोय !", 15, Color.rgb(177, 199, 222), false, Gravity.CENTER))
        page.addView(text("Hey Owner!  मी तुमच्यासाठी तयार आहे.", 13, Color.rgb(79, 214, 255), false, Gravity.CENTER).apply { setPadding(0, dp(8), 0, dp(22)) })
        val device = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(13, 27, 48), 18, Color.rgb(35, 68, 100))
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        battery = text("BATTERY --", 12, Color.WHITE, true, Gravity.CENTER)
        network = text("NETWORK --", 12, Color.WHITE, true, Gravity.CENTER)
        device.addView(battery, LinearLayout.LayoutParams(0, dp(36), 1f))
        device.addView(network, LinearLayout.LayoutParams(0, dp(36), 1f))
        page.addView(device)
        page.addView(text("COMMAND INPUT", 11, Color.rgb(79, 214, 255), true, Gravity.START).apply { setPadding(dp(4), dp(24), 0, dp(8)) })
        command = EditText(this).apply {
            hint = "इथे कमांड टाइप करा..."
            setHintTextColor(Color.rgb(116, 139, 166)); setTextColor(Color.WHITE); textSize = 16f
            setPadding(dp(16), dp(14), dp(16), dp(14)); minLines = 2; gravity = Gravity.TOP
            background = rounded(Color.rgb(16, 29, 51), 16, Color.rgb(43, 75, 107))
        }
        page.addView(command, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        page.addView(button("RUN COMMAND", true) { runCommand(command.text.toString()) })
        page.addView(button("🎙  बोलून सांगा  /  VOICE INPUT", false) { listen() })
        page.addView(button("भाषा बदला  •  मराठी / हिंदी / English", false) {
            voiceLanguage = when (voiceLanguage) { "mr-IN" -> "hi-IN"; "hi-IN" -> "en-IN"; else -> "mr-IN" }
            Toast.makeText(this, "Voice: " + voiceLanguage, Toast.LENGTH_SHORT).show()
        })
        page.addView(text("QUICK ACTIONS", 11, Color.rgb(79, 214, 255), true, Gravity.START).apply { setPadding(dp(4), dp(22), 0, dp(8)) })
        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(Color.rgb(13, 27, 48), 16, Color.rgb(35, 68, 100)); setPadding(dp(6), dp(8), dp(6), dp(8)) }
        quick.addView(small("WhatsApp") { openPackage("com.whatsapp") }, LinearLayout.LayoutParams(0, dp(52), 1f))
        quick.addView(small("YouTube") { openPackage("com.google.android.youtube") }, LinearLayout.LayoutParams(0, dp(52), 1f))
        quick.addView(small("Phone") { startActivity(Intent(Intent.ACTION_DIAL)) }, LinearLayout.LayoutParams(0, dp(52), 1f))
        page.addView(quick)
        page.addView(text("JARVIS CORE  •  YOUR PERSONAL ASSISTANT", 9, Color.rgb(93, 119, 151), false, Gravity.CENTER).apply { setPadding(0, dp(24), 0, 0) })
        setContentView(scroll)
        updateDeviceStatus()
    }

    private fun updateDeviceStatus() {
        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        battery.text = "BATTERY  " + bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%"
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        network.text = "NETWORK  " + when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile"
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true -> "Online"
            else -> "Offline"
        }
    }

    private fun runCommand(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) { Toast.makeText(this, "कमांड टाइप करा.", Toast.LENGTH_SHORT).show(); return }
        val s = q.lowercase(Locale.ROOT)
        status.text = "COMMAND RECEIVED  •  WORKING"
        when {
            s.contains("whatsapp") || s.contains("व्हॉट्सअॅप") -> openPackage("com.whatsapp")
            s.contains("youtube") || s.contains("यूट्यूब") -> openPackage("com.google.android.youtube")
            s == "home" || s.contains("go home") -> startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            s.contains("call") || s.contains("कॉल") || s.contains("फोन लाव") -> {
                val number = q.filter { it.isDigit() || it == '+' }
                startActivity(if (number.length >= 7) Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + number)) else Intent(Intent.ACTION_DIAL))
            }
            else -> {
                status.text = "COMMAND RECEIVED  •  AI ENGINE NEXT STAGE"
                speak("तुमची कमांड मिळाली. पूर्ण AI इंजिन पुढील टप्प्यात जोडत आहे.")
            }
        }
    }

    private fun listen() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 44); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { speak("Voice recognition उपलब्ध नाही."); return }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguage)
        }
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "LISTENING  •  बोलत रहा..." }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "PROCESSING VOICE..." }
            override fun onError(error: Int) { status.text = "SYSTEM ONLINE  •  READY" }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                command.setText(spoken); runCommand(spoken)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer?.startListening(intent)
    }

    private fun openPackage(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) startActivity(launch) else speak("हे अॅप फोनमध्ये सापडले नाही.")
    }

    private fun speak(value: String) {
        val locale = when (voiceLanguage) { "hi-IN" -> Locale("hi", "IN"); "en-IN" -> Locale("en", "IN"); else -> Locale("mr", "IN") }
        tts?.language = locale
        tts?.speak(value, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    override fun onInit(result: Int) { if (result == TextToSpeech.SUCCESS) tts?.language = Locale("mr", "IN") }
    private fun text(value: String, size: Int, color: Int, bold: Boolean, gravityValue: Int) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color); gravity = gravityValue
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun button(value: String, primary: Boolean, click: () -> Unit) = Button(this).apply {
        text = value; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        background = rounded(if (primary) Color.rgb(0, 133, 184) else Color.rgb(20, 42, 68), 15,
            if (primary) Color.rgb(68, 214, 255) else Color.rgb(43, 81, 115))
        setOnClickListener { click() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }
    private fun small(value: String, click: () -> Unit) = Button(this).apply {
        text = value; textSize = 11f; setTextColor(Color.WHITE)
        background = rounded(Color.rgb(19, 48, 75), 12, Color.rgb(43, 91, 126))
        setOnClickListener { click() }
    }
    private fun rounded(color: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    override fun onDestroy() { recognizer?.destroy(); tts?.shutdown(); super.onDestroy() }
}