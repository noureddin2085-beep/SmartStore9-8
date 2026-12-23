package com.smartstore.app.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN storage using PBKDF2-HMAC-SHA256 with a per-user random salt. */
object PinSecurity {
    private const val PREFIX = "pbkdf2"
    private const val ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256
    private val random = SecureRandom()

    fun isHashed(value: String): Boolean = value.startsWith("$PREFIX$")

    fun hashIfNeeded(value: String): String = if (isHashed(value)) value else hash(value)

    fun hash(pin: String): String {
        require(pin.length >= 6) { "PIN must contain at least 6 characters" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val derived = derive(pin, salt, ITERATIONS)
        return "$PREFIX\$$ITERATIONS\$${Base64.encodeToString(salt, Base64.NO_WRAP)}\$${Base64.encodeToString(derived, Base64.NO_WRAP)}"
    }

    /** Legacy plaintext values are accepted once for automatic upgrade by the caller. */
    fun verify(pin: String, stored: String): Boolean {
        if (!isHashed(stored)) {
            return MessageDigest.isEqual(pin.toByteArray(Charsets.UTF_8), stored.toByteArray(Charsets.UTF_8))
        }
        return verifyHashedOnly(pin, stored)
    }

    /** Strict verification that rejects plaintext values. */
    fun verifyHashedOnly(pin: String, stored: String): Boolean {
        if (!isHashed(stored)) return false
        return try {
            val parts = stored.split('$')
            if (parts.size != 4 || parts[0] != PREFIX) return false
            val rounds = parts[1].toInt()
            if (rounds !in 10_000..1_000_000) return false
            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val expected = Base64.decode(parts[3], Base64.NO_WRAP)
            if (salt.size != SALT_BYTES || expected.size != KEY_BITS / 8) return false
            val actual = derive(pin, salt, rounds)
            MessageDigest.isEqual(actual, expected)
        } catch (_: Exception) {
            false
        }
    }

    private fun derive(pin: String, salt: ByteArray, rounds: Int): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, rounds, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
