package com.smartstore.app.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object FinancialYearSecurity {
    private const val ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256

    private fun supportedAlgorithm(): String = try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        "PBKDF2WithHmacSHA256"
    } catch (_: Exception) {
        "PBKDF2WithHmacSHA1"
    }

    fun needsRehash(encoded: String): Boolean =
        encoded.startsWith("pbkdf2-sha1$") && supportedAlgorithm() == "PBKDF2WithHmacSHA256"

    fun hash(password: String): String {
        require(password.length >= 8) { "كلمة المرور يجب أن تتكون من 8 أحرف على الأقل" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val algorithm = supportedAlgorithm()
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_BITS)
        val derived = try {
            SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
        val label = if (algorithm.endsWith("SHA256")) "pbkdf2-sha256" else "pbkdf2-sha1"
        return "$label\$$ITERATIONS\$${Base64.encodeToString(salt, Base64.NO_WRAP)}\$${Base64.encodeToString(derived, Base64.NO_WRAP)}"
    }

    fun verify(password: String, encoded: String): Boolean {
        return try {
            val parts = encoded.split('$')
            if (parts.size != 4 || parts[0] !in setOf("pbkdf2-sha256", "pbkdf2-sha1")) return false
            val algorithm = if (parts[0] == "pbkdf2-sha256") "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"
            val iterations = parts[1].toInt()
            if (iterations !in 10_000..1_000_000) return false
            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val expected = Base64.decode(parts[3], Base64.NO_WRAP)
            if (salt.size != SALT_BYTES || expected.size != KEY_BITS / 8) return false
            val chars = password.toCharArray()
            val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
            val actual = try {
                SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
                chars.fill('\u0000')
            }
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }
}
