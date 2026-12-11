package com.jarvis.ai

import android.content.Context
import android.app.backup.BackupManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * On-device owner voice enrollment and verification.
 * Raw recordings are used in memory only; only encrypted speaker embeddings are persisted.
 */
object JarvisSpeakerIdentity {
    private const val SAMPLE_RATE = 16000
    private const val RECORD_MILLIS = 4200L
    // Verification uses a shorter sample than enrollment to reduce per-turn latency.
    // This is a speed/accuracy trade-off and must be validated on real devices.
    private const val VERIFY_RECORD_MILLIS = 3000L
    private const val MODEL_FILE = "jarvis-speaker-eres2net.onnx"
    private const val MODEL_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
    private const val MODEL_SHA256 = "c59158379255ad66e161679cca6af8d52d51e389e3224ab7d7a7baae295c2db5"
    private const val MODEL_SIZE_BYTES = 26_485_263L
    private const val KEY_ALIAS = "jarvis_owner_voice_embedding_v1"
    private const val PREFS = "jarvis_voice_identity"
    // Only this portable encrypted profile and the enrollment PIN verifier are included in Android Auto Backup.
    private const val BACKUP_PREFS = "jarvis_voice_backup"
    private const val OWNER = "jarvis-owner"
    // Initial conservative threshold; real-world false-accept/reject testing is still required.
    private const val VERIFY_THRESHOLD = 0.55f

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var extractor: SpeakerEmbeddingExtractor? = null
    @Volatile private var manager: SpeakerEmbeddingManager? = null
    @Volatile private var initializedModelPath: String? = null

    fun hasProfile(context: Context): Boolean = hasLocalProfile(context) || hasPortableBackup(context)

    private fun hasLocalProfile(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return !prefs.getString("iv", null).isNullOrBlank() &&
            !prefs.getString("ciphertext", null).isNullOrBlank()
    }

    private fun hasPortableBackup(context: Context): Boolean {
        val prefs = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        return prefs.getInt("version", 0) == 1 &&
            !prefs.getString("key", null).isNullOrBlank() &&
            !prefs.getString("iv", null).isNullOrBlank() &&
            !prefs.getString("ciphertext", null).isNullOrBlank()
    }

    fun enroll(
        context: Context,
        progress: (String) -> Unit,
        completion: (Boolean, String) -> Unit
    ) {
        val app = context.applicationContext
        worker.execute {
            val samples = ArrayList<FloatArray>(3)
            try {
                val model = ensureModel(app, progress)
                val engine = ensureEngine(model)
                for (index in 1..3) {
                    progress("आवाज नोंद $index/3 • पुढील ४ सेकंद स्पष्ट बोला")
                    samples += recordEmbedding(engine)
                    if (index < 3) Thread.sleep(900L)
                }
                require(samples.size == 3) { "तीनही आवाज नोंदी पूर्ण झाल्या नाहीत." }
                savePortableBackup(app, samples)
                saveEncrypted(app, samples)
                // Do not retain plaintext embeddings in the in-memory verifier.
                // Verification reloads them from the authenticated encrypted store.
                synchronized(this) { manager?.remove(OWNER) }
                completion(true, "तुमचा आवाज या फोनमध्ये encrypted स्वरूपात नोंदवला आहे. Android चा Backup चालू असेल तर profile ची encrypted copy cloud backup मध्ये जाईल आणि reinstall नंतर restore होऊ शकते.")
            } catch (e: Exception) {
                completion(false, "आवाज नोंदवता आला नाही: ${e.message ?: "अज्ञात त्रुटी"}")
            } finally {
                samples.forEach { it.fill(0f) }
                samples.clear()
            }
        }
    }

    fun verify(
        context: Context,
        completion: (Boolean, String) -> Unit
    ) {
        val app = context.applicationContext
        worker.execute {
            var embedding: FloatArray? = null
            try {
                val model = ensureModel(app) { }
                val engine = ensureEngine(model)
                val speakerManager = ensureManagerLoaded(app, engine)
                if (!hasProfile(app)) throw IllegalStateException("मालकाचा आवाज नोंदवलेला नाही.")
                embedding = recordEmbedding(engine, VERIFY_RECORD_MILLIS)
                val accepted = speakerManager.verify(OWNER, embedding, VERIFY_THRESHOLD)
                completion(
                    accepted,
                    if (accepted) "आवाज जुळला." else "आवाज नोंदवलेल्या मालकाशी जुळला नाही."
                )
            } catch (e: Exception) {
                completion(false, "आवाज पडताळता आला नाही: ${e.message ?: "अज्ञात त्रुटी"}")
            } finally {
                embedding?.fill(0f)
            }
        }
    }

    fun deleteProfile(context: Context) {
        // Clear encrypted data before deleting its wrapping key.
        check(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
            "Encrypted voice profile हटवता आला नाही."
        }
        check(context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).edit().clear().commit()) {
            "Cloud backup voice profile हटवता आला नाही."
        }
        synchronized(this) { manager?.remove(OWNER) }
        try {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                if (containsAlias(KEY_ALIAS)) deleteEntry(KEY_ALIAS)
            }
        } catch (e: Exception) {
            throw IllegalStateException("Voice profile key हटवता आला नाही: ${e.message ?: "अज्ञात त्रुटी"}", e)
        }
    }

    private fun ensureModel(context: Context, progress: (String) -> Unit): File {
        val directory = File(context.filesDir, "speaker-models")
        check((directory.isDirectory || directory.mkdirs()) && directory.isDirectory) {
            "Speaker model साठी storage folder तयार करता आला नाही."
        }
        val model = File(directory, MODEL_FILE)
        if (model.isFile && model.length() == MODEL_SIZE_BYTES && sha256(model) == MODEL_SHA256) return model
        if (model.exists()) check(model.delete()) { "जुना खराब speaker model हटवता आला नाही." }

        val partial = File(directory, "$MODEL_FILE.part")
        if (partial.exists()) check(partial.delete()) { "अपूर्ण speaker model हटवता आला नाही." }
        progress("पहिल्यांदा speaker model डाउनलोड होत आहे (सुमारे २७ MB)...")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Model download HTTP ${connection.responseCode}" }
            // GitHub/CDN may return a compressed or chunked response whose
            // Content-Length is not the final ONNX byte count. Validate the
            // bytes actually written and their SHA-256 below instead.
            var downloaded = 0L
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        check(downloaded <= MODEL_SIZE_BYTES) { "Speaker model download अपेक्षेपेक्षा मोठा आहे." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(downloaded == MODEL_SIZE_BYTES && partial.length() == MODEL_SIZE_BYTES) {
                "Speaker model download अपूर्ण आहे. पुन्हा प्रयत्न करा."
            }
            check(sha256(partial) == MODEL_SHA256) { "Speaker model ची SHA-256 पडताळणी अयशस्वी." }
            check(partial.renameTo(model)) { "Speaker model सेव्ह करता आला नाही." }
            return model
        } catch (e: Exception) {
            partial.delete()
            throw e
        } finally {
            connection.disconnect()
        }
    }
    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    private fun ensureEngine(model: File): SpeakerEmbeddingExtractor {
        val path = model.absolutePath
        if (extractor != null && initializedModelPath == path) return extractor!!
        manager?.release()
        extractor?.release()
        val created = SpeakerEmbeddingExtractor(
            config = SpeakerEmbeddingExtractorConfig(
                model = path,
                numThreads = 2,
                debug = false,
                provider = "cpu"
            )
        )
        extractor = created
        manager = SpeakerEmbeddingManager(created.dim())
        initializedModelPath = path
        return created
    }

    @Synchronized
    private fun ensureManagerLoaded(context: Context, engine: SpeakerEmbeddingExtractor): SpeakerEmbeddingManager {
        val current = manager ?: SpeakerEmbeddingManager(engine.dim()).also { manager = it }
        if (current.contains(OWNER)) return current
        val saved = if (hasLocalProfile(context)) {
            readEncrypted(context, engine.dim())
        } else {
            // Android Auto Backup restored the portable encrypted copy after reinstall.
            // Re-wrap it immediately with this installation's Android Keystore key.
            restorePortableBackup(context, engine.dim())
        }
        check(saved.isNotEmpty()) { "मालकाचा आवाज नोंदवलेला नाही." }
        check(current.add(OWNER, saved.toTypedArray())) { "Voice profile लोड करता आला नाही." }
        return current
    }

    private fun recordEmbedding(engine: SpeakerEmbeddingExtractor, durationMillis: Long = RECORD_MILLIS): FloatArray {
        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        check(minBytes > 0) { "या फोनवर 16 kHz microphone recording उपलब्ध नाही." }
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBytes * 2, 6400)
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            throw IllegalStateException("Microphone सुरू करता आला नाही.")
        }
        val stream = try {
            engine.createStream()
        } catch (error: Exception) {
            recorder.release()
            throw error
        }
        try {
            recorder.startRecording()
            check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone recording सुरू झाली नाही." }
            val buffer = ShortArray(1600)
            val chunks = ArrayList<FloatArray>()
            var captured = 0L
            var energy = 0.0
            var peak = 0.0f
            var activeFrames = 0
            var clippedSamples = 0L
            var totalFrames = 0
            val started = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - started < durationMillis) {
                val count = recorder.read(buffer, 0, buffer.size)
                check(count > 0) { "Microphone audio वाचता आले नाही (code $count)." }
                var frameEnergy = 0.0
                val chunk = FloatArray(count) { i ->
                    val value = buffer[i] / 32768.0f
                    val magnitude = kotlin.math.abs(value)
                    if (magnitude > peak) peak = magnitude
                    if (magnitude >= 0.999f) clippedSamples++
                    energy += value * value
                    frameEnergy += value * value
                    value
                }
                val frameRms = kotlin.math.sqrt(frameEnergy / count.coerceAtLeast(1))
                if (frameRms >= 0.0025) activeFrames++
                totalFrames++
                captured += count
                chunks += chunk
            }
            check(captured >= SAMPLE_RATE * (durationMillis * 8L / 10_000L)) { "आवाज खूप कमी वेळ रेकॉर्ड झाला." }
            val rms = kotlin.math.sqrt(energy / captured.coerceAtLeast(1L))
            check(rms >= 0.003 && peak >= 0.012f) {
                "आवाज खूप हळू किंवा ऐकू येत नाही. फोनजवळ स्पष्ट बोला."
            }
            check(totalFrames > 0 && activeFrames.toFloat() / totalFrames >= 0.15f) {
                "रेकॉर्डिंगमध्ये पुरेसा बोलण्याचा आवाज नाही. पुन्हा स्पष्ट बोला."
            }
            check(clippedSamples.toFloat() / captured < 0.05f) {
                "मायक्रोफोनचा आवाज तुटत आहे. फोन थोडा दूर ठेऊन पुन्हा बोला."
            }
            chunks.forEach { stream.acceptWaveform(it, SAMPLE_RATE) }
            stream.inputFinished()
            check(engine.isReady(stream)) { "आवाजाचा नमुना पुरेसा स्पष्ट नाही. पुन्हा प्रयत्न करा." }
            val embedding = engine.compute(stream)
            check(embedding.size == engine.dim()) {
                "Voice model कडून embedding ची लांबी चुकीची मिळाली."
            }
            check(embedding.isNotEmpty() && embedding.all { it.isFinite() }) {
                "Voice model ने invalid आवाज डेटा दिला. पुन्हा प्रयत्न करा."
            }
            val magnitude = kotlin.math.sqrt(embedding.sumOf { it.toDouble() * it.toDouble() })
            check(magnitude.isFinite() && magnitude > 1.0e-8) {
                "आवाजाचा नमुना ओळखण्यासाठी पुरेसा स्पष्ट नाही."
            }
            return embedding
        } finally {
            try { if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop() } catch (_: Exception) {}
            recorder.release()
            stream.release()
        }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun saveEncrypted(context: Context, embeddings: List<FloatArray>) {
        require(embeddings.isNotEmpty() && embeddings.all { it.isNotEmpty() && it.size == embeddings.first().size })
        val bytes = ByteBuffer.allocate(4 + embeddings.sumOf { 4 + it.size * 4 })
            .putInt(embeddings.size)
        embeddings.forEach { vector ->
            bytes.putInt(vector.size)
            vector.forEach(bytes::putFloat)
        }
        val rawProfile = bytes.array()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(rawProfile)
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
            check(saved) { "Encrypted voice profile फोनमध्ये सेव्ह करता आला नाही." }
            encrypted.fill(0)
        } finally {
            rawProfile.fill(0)
        }
    }

    /**
     * Creates an authenticated portable copy for Android Auto Backup.
     * The backup transport encrypts the selected app data; this AES-GCM layer
     * detects corruption/tampering and is restored only by Android's backup flow.
     * The raw microphone audio is never included.
     */
    private fun savePortableBackup(context: Context, embeddings: List<FloatArray>) {
        require(embeddings.size == 3 && embeddings.all { it.isNotEmpty() && it.size == embeddings.first().size })
        val raw = ByteBuffer.allocate(4 + embeddings.sumOf { 4 + it.size * 4 })
            .putInt(embeddings.size)
        embeddings.forEach { vector ->
            raw.putInt(vector.size)
            vector.forEach(raw::putFloat)
        }
        val plain = raw.array()
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"))
            iv = cipher.iv
            encrypted = cipher.doFinal(plain)
            val saved = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).edit()
                .putInt("version", 1)
                .putString("key", Base64.encodeToString(key, Base64.NO_WRAP))
                .putString("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
            check(saved) { "Encrypted voice backup फोनमध्ये तयार करता आला नाही." }
            try { BackupManager(context).dataChanged() } catch (_: Exception) { }
        } finally {
            plain.fill(0)
            key.fill(0)
            iv?.fill(0)
            encrypted?.fill(0)
        }
    }

    private fun restorePortableBackup(context: Context, expectedDimension: Int): List<FloatArray> {
        val prefs = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        require(prefs.getInt("version", 0) == 1) { "Android backup मध्ये voice profile उपलब्ध नाही." }
        var key: ByteArray? = null
        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        var plain: ByteArray? = null
        val result = ArrayList<FloatArray>(3)
        try {
            key = Base64.decode(prefs.getString("key", null) ?: error("Backup key उपलब्ध नाही."), Base64.NO_WRAP)
            iv = Base64.decode(prefs.getString("iv", null) ?: error("Backup IV उपलब्ध नाही."), Base64.NO_WRAP)
            encrypted = Base64.decode(prefs.getString("ciphertext", null) ?: error("Backup data उपलब्ध नाही."), Base64.NO_WRAP)
            require(key.size == 32 && iv.size == 12 && encrypted.size in 16..12_288) {
                "Encrypted voice backup चा आकार चुकीचा आहे."
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            plain = cipher.doFinal(encrypted)
            val bytes = ByteBuffer.wrap(plain)
            require(bytes.remaining() >= 4 && bytes.int == 3) { "Backup मध्ये तीन voice samples अपेक्षित आहेत." }
            require(expectedDimension in 1..4096) { "Voice model dimension चुकीचा आहे." }
            repeat(3) {
                require(bytes.remaining() >= 4) { "Backup vector header अपूर्ण आहे." }
                val size = bytes.int
                require(size == expectedDimension && bytes.remaining() >= size * 4) {
                    "Backup voice model शी जुळत नाही. सुरक्षिततेसाठी पुन्हा voice enrollment करा."
                }
                val vector = FloatArray(size) { bytes.float }
                require(vector.all { it.isFinite() }) { "Backup मध्ये invalid voice data आहे." }
                val magnitude = kotlin.math.sqrt(vector.sumOf { it.toDouble() * it.toDouble() })
                require(magnitude.isFinite() && magnitude > 1.0e-8) { "Backup voice sample रिकामा आहे." }
                result += vector
            }
            require(!bytes.hasRemaining()) { "Backup मध्ये अतिरिक्त किंवा खराब data आहे." }
            saveEncrypted(context, result)
            return result
        } catch (error: Exception) {
            result.forEach { it.fill(0f) }
            throw IllegalStateException("जुना encrypted voice backup restore करता आला नाही: ${error.message ?: "अज्ञात त्रुटी"}", error)
        } finally {
            key?.fill(0)
            iv?.fill(0)
            encrypted?.fill(0)
            plain?.fill(0)
        }
    }

    private fun readEncrypted(context: Context, expectedDimension: Int): List<FloatArray> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ivText = prefs.getString("iv", null) ?: return emptyList()
        val encoded = prefs.getString("ciphertext", null) ?: return emptyList()
        require(ivText.length <= 64 && encoded.length in 24..16_384) {
            "Voice profile चा encrypted data आकार चुकीचा आहे."
        }

        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        var rawProfile: ByteArray? = null
        try {
            iv = Base64.decode(ivText, Base64.NO_WRAP)
            require(iv.size == 12) { "Voice profile चा IV आकार चुकीचा आहे." }
            encrypted = Base64.decode(encoded, Base64.NO_WRAP)
            require(encrypted.size in 16..12_288) {
                "Voice profile चा encrypted data अपूर्ण आहे."
            }

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(128, iv)
            )
            rawProfile = cipher.doFinal(encrypted)

            val bytes = ByteBuffer.wrap(rawProfile)
            require(bytes.remaining() >= 4) { "Voice profile header अपूर्ण आहे." }
            val count = bytes.int
            require(count == 3) { "Voice profile मध्ये तीन नोंदी अपेक्षित आहेत." }
            require(expectedDimension in 1..4096) { "Voice model dimension चुकीचा आहे." }
            val result = ArrayList<FloatArray>(count)
            repeat(count) {
                require(bytes.remaining() >= 4) { "Voice profile vector header अपूर्ण आहे." }
                val size = bytes.int
                if (size != expectedDimension) {
                    check(prefs.edit().clear().commit()) {
                        "जुना voice profile model mismatch मुळे हटवता आला नाही."
                    }
                    throw IllegalStateException(
                        "जुना voice profile सध्याच्या speaker model शी जुळत नाही. सुरक्षिततेसाठी जुना profile हटवला आहे. कृपया 'माझा आवाज नोंदवा' निवडून तीन नवीन आवाज नोंदी करा."
                    )
                }
                require(bytes.remaining() >= size * 4) {
                    "Voice profile vector अपूर्ण आहे."
                }
                val vector = FloatArray(size) { bytes.float }
                require(vector.all { it.isFinite() }) { "Voice profile मध्ये invalid values आहेत." }
                val magnitude = kotlin.math.sqrt(vector.sumOf { it.toDouble() * it.toDouble() })
                require(magnitude.isFinite() && magnitude > 1.0e-8) {
                    "Voice profile embedding रिकामे किंवा खराब आहे."
                }
                result += vector
            }
            require(!bytes.hasRemaining()) { "Voice profile मध्ये अतिरिक्त किंवा खराब data आहे." }
            return result
        } finally {
            rawProfile?.fill(0)
            encrypted?.fill(0)
            iv?.fill(0)
        }
    }
}
