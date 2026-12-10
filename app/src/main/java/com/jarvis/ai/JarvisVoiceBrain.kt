package com.jarvis.ai

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Chat-only hands-free route. Phone actions remain behind Accessibility permission. */
object JarvisVoiceBrain {
    private const val ENDPOINT = "https://jarvis-ai.shekharkhare97.workers.dev/api/chat"
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun answer(context: Context, question: String, onFinished: () -> Unit) {
        val app = context.applicationContext
        executor.execute {
            val language = app.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
                .getString("voice_language", "mr-IN") ?: "mr-IN"
            val prompt = """
                You are J.A.R.V.I.S, a dependable personal voice assistant.
                Answer the actual question accurately and directly.
                Reply in the same language and script: Marathi in Devanagari, Hindi in Devanagari, English in English.
                Understand mixed Marathi-Hindi-English and romanized Marathi.
                Keep spoken answers warm, natural, concise, and useful. Address the user as Sir.
                Do not claim live searches, file/image inspection, or actions that were not performed.
                Never perform phone automation, payments, banking, UPI, OTP, PIN, or password actions.
                If phone control is requested, explain that Accessibility permission is needed.
                User says: ${question.take(1800)}
            """.trimIndent()
            val answer = request(prompt)
            main.post {
                val reply = answer ?: when (language) {
                    "hi-IN" -> "माफ़ कीजिए Sir, अभी Gemini से उत्तर नहीं मिला। कृपया फिर से पूछिए।"
                    "en-IN" -> "Sorry Sir, I could not get an answer from Gemini just now. Please try again."
                    else -> "माफ करा Sir, आत्ता Gemini कडून उत्तर मिळाले नाही. कृपया पुन्हा विचारा."
                }
                speak(app, reply, language, onFinished)
            }
        }
    }

    private fun request(prompt: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$ENDPOINT?model=gemini-3.8-flash").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6500
                readTimeout = 14000
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("temperature", 0.25).put("maxOutputTokens", 512))
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            if (connection.responseCode !in 200..299) return null
            val json = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")?.takeIf { it.isNotBlank() }
        } catch (_: Exception) { null } finally { connection?.disconnect() }
    }

    private fun speak(context: Context, text: String, language: String, onFinished: () -> Unit) {
        val done = AtomicBoolean(false)
        fun finish() { if (done.compareAndSet(false, true)) main.post { onFinished() } }
        GeminiCloudVoice.speak(context, text, language,
            onComplete = { finish() },
            onUnavailable = {
                try {
                    lateinit var engine: TextToSpeech
                    engine = TextToSpeech(context) { status ->
                        if (status != TextToSpeech.SUCCESS) { finish(); return@TextToSpeech }
                        try {
                            val requested = when (language) {
                                "hi-IN" -> Locale("hi", "IN")
                                "en-IN" -> Locale("en", "IN")
                                else -> Locale("mr", "IN")
                            }
                            val locale = if (engine.isLanguageAvailable(requested) >= TextToSpeech.LANG_AVAILABLE) requested else Locale("en", "IN")
                            engine.language = locale
                            engine.setSpeechRate(0.96f)
                            engine.setPitch(1.0f)
                            engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            val id = "jarvis-chat-${System.nanoTime()}"
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {}
                                override fun onDone(utteranceId: String?) { if (utteranceId == id) finish() }
                                override fun onError(utteranceId: String?) { if (utteranceId == id) finish() }
                            })
                            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) finish()
                        } catch (_: Exception) { finish() }
                    }
                } catch (_: Exception) { finish() }
            })
    }
}