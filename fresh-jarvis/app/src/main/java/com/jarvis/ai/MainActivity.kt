package com.jarvis.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.content.Context
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private var speechResult by mutableStateOf("")
    private var speechError by mutableStateOf("")
    private val prefs by lazy { getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale("mr", "IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale("hi", "IN")
                }
            }
        }
        setContent {
            JarvisHome(
                onSpeak = { speak(it) },
                savedEndpoint = prefs.getString("backend_url", "").orEmpty(),
                onEndpointChange = { prefs.edit().putString("backend_url", it).apply() },
                onListen = { startVoiceInput() },
                onAsk = { endpoint, message, callback -> askBackend(endpoint, message, callback) },
                voiceText = speechResult,
                voiceError = speechError
            )
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun startVoiceInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "mr-IN")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS ला सांगा")
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, 4102)
            speechError = ""
        } catch (_: Exception) {
            speechError = "या फोनमध्ये Speech Recognition सेवा उपलब्ध नाही."
        }
    }

    @Deprecated("Uses activity result for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 4102) {
            if (resultCode == Activity.RESULT_OK) {
                speechResult = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            } else {
                speechError = "आवाज ओळखता आला नाही. पुन्हा प्रयत्न करा."
            }
        }
    }

    private fun askBackend(endpoint: String, message: String, callback: (String) -> Unit) {
        thread {
            val result = try {
                val connection = (URL(endpoint.trim()).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 12000
                    readTimeout = 25000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                connection.outputStream.use { it.write(JSONObject().put("message", message).toString().toByteArray(Charsets.UTF_8)) }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val body = stream.bufferedReader().use { it.readText() }
                connection.disconnect()
                val json = JSONObject(body)
                if (json.has("reply")) json.getString("reply") else "AI सेवा: " + json.optString("error", "उत्तर मिळाले नाही.")
            } catch (_: Exception) {
                "AI सर्व्हरशी संपर्क झाला नाही. इंटरनेट आणि Backend URL तपासा."
            }
            runOnUiThread { callback(result) }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun JarvisHome(
    onSpeak: (String) -> Unit,
    savedEndpoint: String,
    onEndpointChange: (String) -> Unit,
    onListen: () -> Unit,
    onAsk: (String, String, (String) -> Unit) -> Unit,
    voiceText: String,
    voiceError: String
) {
    var prompt by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf(savedEndpoint) }
    var reply by remember { mutableStateOf("नमस्कार! मी JARVIS आहे. काय मदत करू?") }
    var busy by remember { mutableStateOf(false) }
    val bg = Color(0xFF07111D)
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF55CFFF), background = bg, surface = Color(0xFF102235))) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF10283B), bg))).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("JARVIS", color = Color(0xFFEAF8FF), fontSize = 28.sp)
                Text(if (endpoint.isBlank()) "AI BACKEND NOT CONFIGURED" else "AI BACKEND URL SET", color = Color(0xFF8BB6CC), fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(184.dp).background(Color(0xFF55CFFF).copy(alpha = .13f), CircleShape).padding(10.dp).background(Color(0xFF55CFFF).copy(alpha = .22f), CircleShape), contentAlignment = Alignment.Center) {
                    Text("J", color = Color(0xFFB9F0FF), fontSize = 76.sp)
                }
                Spacer(Modifier.height(24.dp))
                Text(reply, color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(12.dp))
                Text("मराठी • हिंदी • English", color = Color(0xFF8BB6CC), fontSize = 13.sp)
                if (voiceError.isNotBlank()) Text(voiceError, color = Color(0xFFFFB4AB), fontSize = 12.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = endpoint, onValueChange = { endpoint = it; onEndpointChange(it) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Secure AI Backend URL") },
                    placeholder = { Text("https://your-worker.example") }
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().background(Color(0xFF132A3C), RoundedCornerShape(18.dp)).padding(10.dp)) {
                    BasicTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.weight(1f).padding(6.dp), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp), decorationBox = { inner -> if (prompt.isEmpty()) Text("JARVIS ला विचारा...", color = Color.Gray); inner() })
                    TextButton(onClick = onListen) { Text("बोला") }
                    TextButton(enabled = !busy && prompt.isNotBlank() && endpoint.startsWith("https://"), onClick = {
                        busy = true
                        val question = prompt
                        prompt = ""
                        reply = "उत्तर शोधत आहे..."
                        onAsk(endpoint, question) { answer -> reply = answer; busy = false; onSpeak(answer) }
                    }) { Text(if (busy) "..." else "पाठवा") }
                }
                if (voiceText.isNotBlank()) {
                    Text("ओळखलेला आवाज: $voiceText", color = Color(0xFFB9F0FF), fontSize = 12.sp)
                    TextButton(onClick = { prompt = voiceText }) { Text("हा प्रश्न पाठवण्यासाठी निवडा") }
                }
                Text("फोन नियंत्रणासाठी Android Settings मध्ये JARVIS Accessibility सुरू करा.", color = Color(0xFF8BB6CC), fontSize = 11.sp)
            }
        }
    }
}

