package com.jarvis.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Gemini-generated speech with cancellable requests; the activity supplies Android TTS fallback. */
object GeminiCloudVoice {
    const val DEFAULT_ENDPOINT = "https://jarvis-gemini-tts-oyza.onrender.com/api/tts"
    private val worker = Executors.newSingleThreadExecutor()
    // Keep health pings off the speech queue so a slow wake-up never delays audio generation.
    private val warmupWorker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val sequence = AtomicInteger(0)
    // Interrupting speech must also cancel the in-flight network request, not just playback.
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    private val lastWarmUpAt = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var audioFile: File? = null

    /** Warm a sleeping free-tier Render instance before the first spoken reply. */
    fun warmUp(context: Context) {
        val now = System.currentTimeMillis()
        val previous = lastWarmUpAt.get()
        if (now - previous < 8 * 60 * 1000L || !lastWarmUpAt.compareAndSet(previous, now)) return
        val prefs = context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
        val endpoint = prefs.getString("gemini_tts_url", DEFAULT_ENDPOINT).orEmpty().trim().ifBlank { DEFAULT_ENDPOINT }
        if (!endpoint.startsWith("https://")) return
        warmupWorker.execute {
            var connection: HttpURLConnection? = null
            try {
                val healthUrl = endpoint.substringBefore("/api/tts").trimEnd('/') + "/health"
                connection = (URL(healthUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4000
                    readTimeout = 6000
                }
                connection.responseCode
            } catch (_: Exception) {
                // Warm-up is best-effort; it must never block microphone or chat work.
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun speak(
        context: Context,
        text: String,
        language: String,
        onComplete: () -> Unit,
        onUnavailable: (String) -> Unit,
        onPlaybackStarted: () -> Unit = {},
        onSynthesisStarted: () -> Unit = {}
    ) {
        val prefs = context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("gemini_tts_enabled", true)
        val endpoint = prefs.getString("gemini_tts_url", DEFAULT_ENDPOINT).orEmpty().trim().ifBlank { DEFAULT_ENDPOINT }
        if (!enabled || !endpoint.startsWith("https://") || text.isBlank()) {
            main.post { onUnavailable("सेवा बंद किंवा endpoint चुकीचा आहे.") }
            return
        }
        val requestId = sequence.incrementAndGet()
        // Stop old playback immediately; do not keep speaking while the next
        // response is being synthesized by the server.
        main.post { if (requestId == sequence.get()) stopPlayerOnly() }
        // A newer utterance supersedes any older synthesis request immediately.
        activeConnection.getAndSet(null)?.let { previous ->
            try { previous.disconnect() } catch (_: Exception) {}
        }
        // Open the interruption-listening window before cloud synthesis begins.
        // This lets a follow-up cancel a slow TTS request instead of waiting for audio.
        main.post { if (requestId == sequence.get()) onSynthesisStarted() }
        worker.execute {
            var file: File? = null
            try {
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 6000
                    readTimeout = 9000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                if (requestId != sequence.get()) {
                    connection.disconnect()
                    return@execute
                }
                activeConnection.set(connection)
                if (requestId != sequence.get()) {
                    activeConnection.compareAndSet(connection, null)
                    connection.disconnect()
                    return@execute
                }
                val responseText: String
                try {
                    val body = JSONObject()
                        .put("text", text.take(600))
                        .put("lang", when (language) { "hi-IN" -> "hi-IN"; "en-IN" -> "en-IN"; else -> "mr-IN" })
                        .put("voice", "Leda")
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    if (connection.responseCode !in 200..299) {
                        val errorBody = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        val detail = try { JSONObject(errorBody).optString("error") } catch (_: Exception) { "" }
                        val reason = when {
                            connection.responseCode == 429 || detail.contains("quota", true) || detail.contains("RESOURCE_EXHAUSTED", true) ->
                                "Gemini च्या मोफत आवाजाची विनंती मर्यादा संपली आहे."
                            connection.responseCode >= 500 -> "Gemini आवाज सेवा सध्या उपलब्ध नाही."
                            else -> "आवाज सेवा HTTP ${connection.responseCode} त्रुटी देत आहे."
                        }
                        throw IllegalStateException(reason)
                    }
                    responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    activeConnection.compareAndSet(connection, null)
                    connection.disconnect()
                }
                if (requestId != sequence.get()) return@execute
                val json = JSONObject(responseText)
                val encoded = json.optString("audioBase64")
                if (encoded.isBlank()) throw IllegalStateException("Audio missing")
                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) throw IllegalStateException("Invalid audio size")
                val mime = json.optString("mimeType", "audio/wav").lowercase()
                val extension = if (mime.contains("mpeg") || mime.contains("mp3")) "mp3" else "wav"
                val ready = File(context.cacheDir, "jarvis_gemini_tts_$requestId.$extension").apply { writeBytes(bytes) }
                file = ready
                main.post {
                    if (requestId != sequence.get()) { ready.delete(); return@post }
                    stopPlayerOnly()
                    try {
                        val media = MediaPlayer()
                        player = media
                        audioFile = ready
                        media.setAudioAttributes(AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        media.setDataSource(ready.absolutePath)
                        media.setOnPreparedListener {
                            if (requestId == sequence.get()) {
                                try { it.start(); onPlaybackStarted() } catch (_: Exception) { stopPlayerOnly(); onUnavailable("ऑडिओ प्लेबॅक सुरू करता आला नाही.") }
                            } else stopPlayerOnly()
                        }
                        media.setOnCompletionListener {
                            stopPlayerOnly()
                            if (requestId == sequence.get()) onComplete()
                        }
                        media.setOnErrorListener { _, _, _ ->
                            stopPlayerOnly()
                            if (requestId == sequence.get()) onUnavailable("तयार झालेला ऑडिओ फोनवर वाजवता आला नाही.")
                            true
                        }
                        media.prepareAsync()
                    } catch (_: Exception) {
                        stopPlayerOnly()
                        ready.delete()
                        onUnavailable("ऑडिओ फोनवर सुरू करता आला नाही.")
                    }
                }
            } catch (e: Exception) {
                file?.delete()
                main.post { if (requestId == sequence.get()) onUnavailable(e.message ?: "Gemini आवाज तयार करता आला नाही.") }
            }
        }
    }

    fun stop() {
        sequence.incrementAndGet()
        // Abort Gemini generation immediately so a follow-up command is not queued
        // behind the response the user has already interrupted.
        activeConnection.getAndSet(null)?.let { connection ->
            try { connection.disconnect() } catch (_: Exception) {}
        }
        main.post { stopPlayerOnly() }
    }

    private fun stopPlayerOnly() {
        try { player?.setOnCompletionListener(null); player?.setOnErrorListener(null); player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        try { audioFile?.delete() } catch (_: Exception) {}
        audioFile = null
    }
}
