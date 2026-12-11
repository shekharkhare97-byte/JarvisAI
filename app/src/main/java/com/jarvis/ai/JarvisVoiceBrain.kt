package com.jarvis.ai

import android.content.Context
import android.content.Intent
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
    // Reuse one local TTS engine instead of creating an engine for every fallback reply.
    @Volatile private var fallbackEngine: TextToSpeech? = null
    @Volatile private var fallbackReady = false
    @Volatile private var pendingFallback: Pair<String, () -> Unit>? = null
    @Volatile private var activeSpeechStop: (() -> Unit)? = null

    /** Stop both cloud playback and the local fallback voice immediately. */
    fun stopSpeaking() {
        GeminiCloudVoice.stop()
        main.post {
            try { fallbackEngine?.stop() } catch (_: Exception) {}
            pendingFallback = null
            val finish = activeSpeechStop
            activeSpeechStop = null
            finish?.invoke()
        }
    }

    fun answer(context: Context, question: String, onFinished: () -> Unit) {
        val app = context.applicationContext
        executor.execute {
            val language = app.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
                .getString("voice_language", "mr-IN") ?: "mr-IN"
            val prompt = """
                You are J.A.R.V.I.S, a dependable personal voice assistant.
                Answer the actual question accurately, directly, and briefly; use only the detail needed.
                Reply in the user's language and script: Marathi in Devanagari, Hindi in Devanagari, English in English. Understand mixed and romanized Marathi.
                Use a warm, natural, respectful tone. Address the user as Sir; never call him Saheb.
                Never invent facts, names, numbers, live search results, file/image inspection, or completed actions. State uncertainty plainly.
                If an answer is taking time or an error occurs, explain the issue and next step in simple Marathi/Hindi/English; never stay silent or pretend success.
                For phone actions, payments, banking, UPI, OTP, PIN, or passwords: do not execute them through chat. Sensitive actions require the app's explicit confirmation/security gate; phone automation may require Accessibility permission.
                If asked about JARVIS features or progress, distinguish source-code presence from verified operation on the user's phone. Do not invent progress percentages, task counts, or live build status.
                User says: ${question.take(1800)}
            """.trimIndent()
            val apiKey = runCatching { GeminiApiKeyVault.get(app) }.getOrNull()
            val result = request(prompt, apiKey)
            main.post {
                val reply = result ?: when (language) {
                    "hi-IN" -> "माफ़ कीजिए Sir, Gemini से अभी उत्तर नहीं मिला। इंटरनेट, API key या Gemini quota में समस्या हो सकती है।"
                    "en-IN" -> "Sorry Sir, Gemini did not return an answer. The internet, API key, or Gemini quota may be unavailable."
                    else -> "माफ करा Sir, Gemini कडून उत्तर मिळाले नाही. इंटरनेट, API key किंवा Gemini quota मध्ये अडचण असू शकते."
                }
                // Keep the dashboard transcript in sync with the spoken answer.
                app.sendBroadcast(Intent(JarvisWakeWordService.ACTION_VOICE_STATE).setPackage(app.packageName)
                    .putExtra(JarvisWakeWordService.EXTRA_VOICE_STATE, JarvisWakeWordService.STATE_ANSWERED)
                    .putExtra(JarvisWakeWordService.EXTRA_PARTIAL_TEXT, reply))
                speak(app, reply, language, onFinished)
            }
        }
    }

    /**
     * Prefer Flash for answer quality, then try Flash-Lite for transient model
     * availability/rate-limit errors. Read every text part: Gemini may split a
     * response into multiple parts, so reading only part zero can truncate it.
     */
    private fun request(prompt: String, apiKey: String?): String? {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("temperature", 0.25).put("topP", 0.85).put("maxOutputTokens", 256))
            .toString()
            .toByteArray(Charsets.UTF_8)

        val models = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash")
        for ((index, model) in models.withIndex()) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$ENDPOINT?model=$model").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 3500
                    readTimeout = 8000
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    if (!apiKey.isNullOrBlank()) setRequestProperty("x-jarvis-api-key", apiKey)
                }
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { it.write(String(body, Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code in 200..299) {
                    val root = JSONObject(response)
                    val parts = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                    val answer = buildString {
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                val piece = parts.optJSONObject(i)?.optString("text").orEmpty().trim()
                                if (piece.isNotBlank()) {
                                    if (isNotEmpty()) append("\n")
                                    append(piece)
                                }
                            }
                        }
                    }.trim()
                    if (answer.isNotBlank()) return answer
                    // Empty/blocked response: do not repeat the same prompt on another model.
                    return null
                }
                // Retry only for model availability, throttling, or temporary server errors.
                if (index == models.lastIndex || !(code == 404 || code == 429 || code >= 500)) return null
            } catch (_: java.net.SocketTimeoutException) {
                // A timeout is not helped by immediately issuing a second slow request.
                return null
            } catch (_: Exception) {
                if (index == models.lastIndex) return null
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }

    private fun speak(context: Context, text: String, language: String, onFinished: () -> Unit) {
        val done = AtomicBoolean(false)
        fun finish() {
            JarvisWakeWordService.notifySpeechPlaybackStopped()
            if (done.compareAndSet(false, true)) main.post {
                activeSpeechStop = null
                onFinished()
            }
        }
        activeSpeechStop = { finish() }
        GeminiCloudVoice.speak(context, text, language,
            onComplete = { finish() },
            onSynthesisStarted = { JarvisWakeWordService.notifySpeechPlaybackStarted() },
            onPlaybackStarted = { JarvisWakeWordService.notifySpeechPlaybackStarted() },
            onUnavailable = {
                JarvisWakeWordService.notifySpeechPlaybackStopped()
                try {
                    val requested = when (language) {
                        "hi-IN" -> Locale("hi", "IN")
                        "en-IN" -> Locale("en", "IN")
                        else -> Locale("mr", "IN")
                    }
                    fun speakFallback(engine: TextToSpeech) {
                        try {
                            val locale = if (engine.isLanguageAvailable(requested) >= TextToSpeech.LANG_AVAILABLE) requested else Locale("en", "IN")
                            engine.language = locale
                            engine.setSpeechRate(0.96f)
                            engine.setPitch(1.0f)
                            engine.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            val id = "jarvis-chat-${System.nanoTime()}"
                            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) { JarvisWakeWordService.notifySpeechPlaybackStarted() }
                                override fun onDone(utteranceId: String?) { if (utteranceId == id) finish() }
                                override fun onError(utteranceId: String?) { if (utteranceId == id) finish() }
                            })
                            if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) finish()
                        } catch (_: Exception) { finish() }
                    }
                    val readyEngine = fallbackEngine
                    if (readyEngine != null && fallbackReady) {
                        speakFallback(readyEngine)
                    } else {
                        pendingFallback = text to { finish() }
                        if (fallbackEngine == null) {
                            fallbackEngine = TextToSpeech(context.applicationContext) { status ->
                                main.post {
                                    fallbackReady = status == TextToSpeech.SUCCESS
                                    val pending = pendingFallback
                                    pendingFallback = null
                                    val engine = fallbackEngine
                                    if (fallbackReady && pending != null && engine != null && !done.get()) {
                                        speakFallback(engine)
                                    } else if (!fallbackReady) finish()
                                }
                            }
                        }
                    }
                } catch (_: Exception) { finish() }
            })
    }
}
