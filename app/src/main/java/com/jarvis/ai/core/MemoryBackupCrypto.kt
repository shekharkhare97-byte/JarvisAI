package com.jarvis.ai.core

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Portable, passphrase-protected AES-GCM backup for user-approved personal notes. */
object MemoryBackupCrypto {
    private const val ITERATIONS = 150_000
    private const val KEY_BITS = 256
    private const val MAX_BACKUP_CHARS = 2_000_000

    fun encrypt(plainText: String, passphrase: String): String {
        val plainBytes = plainText.toByteArray(Charsets.UTF_8)
        require(plainBytes.size <= 1_500_000) { "Memory backup is too large." }
        require(passphrase.length >= 8) { "Use a backup passphrase with at least 8 characters." }
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        return try {
            val key = deriveKey(passphrase, salt, ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plainBytes)
            JSONObject()
                .put("format", "JARVIS_ENCRYPTED_MEMORY_BACKUP")
                .put("version", 1)
                .put("kdf", "PBKDF2WithHmacSHA256")
                .put("iterations", ITERATIONS)
                .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("cipher", "AES-256-GCM")
                .put("payload", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .toString()
        } finally {
            plainBytes.fill(0)
            salt.fill(0)
            iv.fill(0)
        }
    }

    fun decrypt(backup: String, passphrase: String): String {
        require(backup.length <= MAX_BACKUP_CHARS) { "Backup file is too large." }
        require(passphrase.length >= 8) { "Enter the backup passphrase." }
        val root = JSONObject(backup)
        require(root.optString("format") == "JARVIS_ENCRYPTED_MEMORY_BACKUP" &&
            root.optInt("version", -1) == 1 &&
            root.optString("kdf") == "PBKDF2WithHmacSHA256" &&
            root.optString("cipher") == "AES-256-GCM") {
            "Unsupported or invalid JARVIS backup."
        }
        val iterations = root.optInt("iterations", -1)
        require(iterations in 100_000..300_000) { "Invalid backup security settings." }
        val salt = Base64.decode(root.getString("salt"), Base64.DEFAULT)
        val iv = Base64.decode(root.getString("iv"), Base64.DEFAULT)
        val payload = Base64.decode(root.getString("payload"), Base64.DEFAULT)
        require(salt.size == 16 && iv.size == 12 && payload.size in 16..1_000_000) {
            "Backup data is invalid."
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload).toString(Charsets.UTF_8)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val passwordChars = passphrase.toCharArray()
        val spec = PBEKeySpec(passwordChars, salt, iterations, KEY_BITS)
        passwordChars.fill('\u0000')
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }
}
