package com.jarvis.ai

import android.os.Bundle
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
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this) { status -> if (status == TextToSpeech.SUCCESS) tts?.language = Locale("mr", "IN") }
        setContent { JarvisHome(onSpeak = { speak(it) }) }
    }
    private fun speak(text: String) { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply") }
    override fun onDestroy() { tts?.stop(); tts?.shutdown(); super.onDestroy() }
}

@Composable
private fun JarvisHome(onSpeak: (String) -> Unit) {
    var prompt by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("नमस्कार! मी JARVIS आहे. काय मदत करू?") }
    val bg = Color(0xFF07111D)
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF55CFFF), background = bg, surface = Color(0xFF102235))) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF10283B), bg))).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("JARVIS", color = Color(0xFFEAF8FF), fontSize = 28.sp)
                Text("SYSTEM READY • AI CONNECTION NOT CONFIGURED", color = Color(0xFF8BB6CC), fontSize = 10.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(184.dp).background(Color(0xFF55CFFF).copy(alpha = .13f), CircleShape).padding(10.dp).background(Color(0xFF55CFFF).copy(alpha = .22f), CircleShape), contentAlignment = Alignment.Center) {
                    Text("J", color = Color(0xFFB9F0FF), fontSize = 76.sp)
                }
                Spacer(Modifier.height(24.dp))
                Text(reply, color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(12.dp))
                Text("मराठी • हिंदी • English", color = Color(0xFF8BB6CC), fontSize = 13.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().background(Color(0xFF132A3C), RoundedCornerShape(18.dp)).padding(14.dp)) {
                    BasicTextField(value = prompt, onValueChange = { prompt = it }, modifier = Modifier.weight(1f), singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 16.sp), decorationBox = { inner -> if (prompt.isEmpty()) Text("JARVIS ला विचारा...", color = Color.Gray); inner() })
                    TextButton(onClick = { if (prompt.isNotBlank()) { reply = "AI सेवा जोडलेली नाही. कृपया Backend API configure करा."; onSpeak(reply); prompt = "" } }) { Text("पाठवा") }
                }
                Text("Phone Control वापरण्यासाठी Android Settings मध्ये JARVIS Accessibility सुरू करा.", color = Color(0xFF8BB6CC), fontSize = 11.sp)
            }
        }
    }
}
