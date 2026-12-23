package com.smartstore.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption for local and portable backup files.
 * - Legacy local format:    SSBK1 + IV(12) + ciphertext (GCM tag)
 * - Legacy portable format: SSBK2 + salt(16) + IV(12) + ciphertext (GCM tag)
 * - New local format:       SSBK3 + IV(12) + ciphertext (GCM tag, AAD=MAGIC_V2)
 * - New portable format:    SSBK4 + salt(16) + IV(12) + ciphertext (GCM tag, AAD=MAGIC_PWD_V2 + salt)
 */
object BackupCrypto {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "smartstore_backup_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val MAGIC_V1 = byteArrayOf(0x53, 0x53, 0x42, 0x4B, 0x31) // SSBK1 (legacy)
    private val MAGIC_PWD_V1 = byteArrayOf(0x53, 0x53, 0x42, 0x4B, 0x32) // SSBK2 (legacy)
    private val MAGIC_V2 = byteArrayOf(0x53, 0x53, 0x42, 0x4B, 0x33) // SSBK3 (AAD)
    private val MAGIC_PWD_V2 = byteArrayOf(0x53, 0x53, 0x42, 0x4B, 0x34) // SSBK4 (AAD)

    private const val SALT_BYTES = 16
    private const val PBKDF2_ITERATIONS = 120_000
    const val MIN_PASSPHRASE_LENGTH = 10

    private fun hasPrefix(data: ByteArray, prefix: ByteArray, minBody: Int): Boolean =
        data.size > prefix.size + minBody && prefix.indices.all { data[it] == prefix[it] }

    fun isEncrypted(data: ByteArray): Boolean =
        hasPrefix(data, MAGIC_V1, IV_BYTES + TAG_BITS / 8) ||
            hasPrefix(data, MAGIC_V2, IV_BYTES + TAG_BITS / 8)

    fun isPassphraseEncrypted(data: ByteArray): Boolean =
        hasPrefix(data, MAGIC_PWD_V1, SALT_BYTES + IV_BYTES + TAG_BITS / 8) ||
            hasPrefix(data, MAGIC_PWD_V2, SALT_BYTES + IV_BYTES + TAG_BITS / 8)

    /** AES-256-GCM بمفتاح مشتق من كلمة السر مع توثيق الترويسة (AAD). */
    fun encryptWithPassphrase(plain: ByteArray, passphrase: String): ByteArray {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "كلمة السر يجب أن تكون $MIN_PASSPHRASE_LENGTH أحرف على الأقل"
        }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, passphraseKey(passphrase, salt))
        cipher.updateAAD(MAGIC_PWD_V2 + salt)
        return MAGIC_PWD_V2 + salt + cipher.iv + cipher.doFinal(plain)
    }

    fun decryptWithPassphrase(data: ByteArray, passphrase: String): ByteArray {
        require(isPassphraseEncrypted(data)) { "Not a SmartStore passphrase backup" }
        val useAad = hasPrefix(data, MAGIC_PWD_V2, SALT_BYTES + IV_BYTES + TAG_BITS / 8)
        val header = if (useAad) MAGIC_PWD_V2 else MAGIC_PWD_V1
        val saltStart = header.size
        val ivStart = saltStart + SALT_BYTES
        val bodyStart = ivStart + IV_BYTES
        val salt = data.copyOfRange(saltStart, ivStart)
        val iv = data.copyOfRange(ivStart, bodyStart)
        val body = data.copyOfRange(bodyStart, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, passphraseKey(passphrase, salt), GCMParameterSpec(TAG_BITS, iv))
        if (useAad) cipher.updateAAD(header + salt)
        return cipher.doFinal(body)
    }

    private fun passphraseKey(passphrase: String, salt: ByteArray): SecretKey {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, 256)
        var bytes: ByteArray? = null
        return try {
            bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
            bytes?.fill(0)
        }
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(MAGIC_V2)
        val iv = cipher.iv
        return MAGIC_V2 + iv + cipher.doFinal(plain)
    }

    fun decrypt(data: ByteArray): ByteArray {
        require(isEncrypted(data)) { "Not a SmartStore encrypted backup" }
        require(!isPassphraseEncrypted(data)) { "Passphrase backup" }
        val useAad = hasPrefix(data, MAGIC_V2, IV_BYTES + TAG_BITS / 8)
        val header = if (useAad) MAGIC_V2 else MAGIC_V1
        val iv = data.copyOfRange(header.size, header.size + IV_BYTES)
        val body = data.copyOfRange(header.size + IV_BYTES, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        if (useAad) cipher.updateAAD(header)
        return cipher.doFinal(body)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
