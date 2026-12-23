package com.smartstore.app.license

import android.content.Context
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.util.Base64
import com.smartstore.app.AppStrings
import com.smartstore.app.R
import com.smartstore.app.data.BackupCrypto
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit

/**
 * Licence (v9.6.0):
 * - Aucun secret dans l'application. Le serveur attribue une clé à un appareil
 *   et renvoie un jeton signé (RSA-SHA256) : payload JSON + signature.
 * - Vérifie la signature, la correspondance `deviceId`, et l'expiration `exp` si présente.
 * - Stockage du jeton chiffré via Android Keystore (`BackupCrypto`) avec migration transparente.
 * - Détection anti-recul d'horloge pour la période d'essai (monotonic high-water mark).
 */
object LicenseManager {

    /** URL HTTPS du serveur d'activation. Vide = activation impossible (échec fermé). */
    const val ONLINE_ACTIVATE_URL = "https://smartstore.infinityfree.io/api/activate.php"

    /** Clé publique RSA (X.509 DER, Base64) générée sur le serveur. Vide = activation refusée. */
    const val LICENSE_PUBLIC_KEY_B64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAw9VYPul6ruH0Be4Bcitl2wszxwmLVDU2OlgHToErlIumvDL/zPyNxZxqLaOhrOJwkQObjf2/6c0H3pmcQkKzj6IsRMhCIE2Q8Vm0rOPjLrVEUPEZDDcTXeELgfJ2c0Ab3OAhMBSXvAJYXXx/JkiaU8eR39+XvbYHJ+wJ5Ycw36u69OTyWEF5iJ6LEGBaFK/2Ey81EMV2TE3F4p5Bxk3L3OWfSskGqawmjCyCtvgAAUkFF8OI+Uol8hielZZlRcIzQ2e8dNPa/dJiiMQ4gpiAa2sT1HWHzYEMgdpzmR5gthdCGKfr3E14V2U8kS9GKo2eAZXHcdAiqWlhpGb93oNFswIDAQAB"

    private const val PREFS = "smartstore_license"
    private const val KEY_FIRST_RUN = "first_run_ms"
    private const val KEY_LAST_SEEN = "last_seen_ms"
    private const val KEY_TOKEN = "license_token"
    private const val KEY_LICENSE = "license_key"
    private const val KEY_EMAIL = "owner_email"
    private const val KEY_DEVICE = "device_id_cached"
    private const val TRIAL_DAYS = 30L
    private const val CLOCK_TOLERANCE_MS = 3_600_000L // 1 hour

    data class Status(
        val deviceId: String,
        val activated: Boolean,
        val trialActive: Boolean,
        val trialDaysLeft: Int,
        val email: String,
        val licenseKey: String,
        val blocked: Boolean
    )

    fun status(context: Context): Status {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        ensureFirstRun(prefs, now)
        val deviceId = deviceId(context, prefs)
        val token = readProtectedToken(prefs)
        val activated = verifyStoredToken(token, deviceId, now)
        val email = prefs.getString(KEY_EMAIL, "") ?: ""
        val license = prefs.getString(KEY_LICENSE, "") ?: ""
        val first = prefs.getLong(KEY_FIRST_RUN, now)
        val lastSeen = prefs.getLong(KEY_LAST_SEEN, now)
        val effectiveNow = if (now + CLOCK_TOLERANCE_MS < lastSeen) lastSeen else {
            if (now > lastSeen) prefs.edit().putLong(KEY_LAST_SEEN, now).apply()
            now
        }
        val leftMs = TimeUnit.DAYS.toMillis(TRIAL_DAYS) - (effectiveNow - first).coerceAtLeast(0L)
        val daysLeft = TimeUnit.MILLISECONDS.toDays(leftMs.coerceAtLeast(0L)).toInt()
            .coerceAtLeast(if (leftMs > 0 && leftMs < TimeUnit.DAYS.toMillis(1)) 1 else 0)
        val trialActive = !activated && leftMs > 0
        return Status(
            deviceId = deviceId,
            activated = activated,
            trialActive = trialActive,
            trialDaysLeft = if (activated) -1 else daysLeft,
            email = email,
            licenseKey = license,
            blocked = !activated && leftMs <= 0
        )
    }

    /** Activation auprès du serveur. Le jeton n'est accepté que si sa signature est valide. */
    fun activateOnline(context: Context, keyInput: String, email: String): Result<Unit> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val deviceId = deviceId(context, prefs)
        val key = keyInput.trim().uppercase()
        if (key.isEmpty()) return Result.failure(IllegalArgumentException(AppStrings.s(R.string.lic_key_empty)))
        if (LICENSE_PUBLIC_KEY_B64.isBlank()) return Result.failure(IllegalStateException("Activation non configurée"))
        if (!ONLINE_ACTIVATE_URL.startsWith("https://")) return Result.failure(IllegalStateException("Le serveur d'activation doit utiliser HTTPS"))
        return try {
            val body = JSONObject().put("deviceId", deviceId).put("key", key).put("email", email.trim()).toString()
            val conn = (URL(ONLINE_ACTIVATE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "SmartStore/9.8.0 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull()
                if (code !in 200..299 || json == null || !json.optBoolean("ok", false)) {
                    val err = json?.optString("error").orEmpty().ifBlank {
                        AppStrings.s(R.string.lic_server_rejected, code) + if (text.isNotBlank()) " — " + text.take(120).replace("\n", " ") else ""
                    }
                    return Result.failure(IllegalArgumentException(err))
                }
                val token = json.optString("token")
                if (!verifyToken(token, deviceId, System.currentTimeMillis())) {
                    return Result.failure(IllegalArgumentException(AppStrings.s(R.string.lic_key_invalid)))
                }
                writeProtectedToken(prefs, token)
                prefs.edit()
                    .putString(KEY_LICENSE, key)
                    .putString(KEY_EMAIL, email.trim())
                    .apply()
                Result.success(Unit)
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(AppStrings.s(R.string.lic_network, e.message ?: AppStrings.s(R.string.lic_network_error))))
        }
    }

    /** Activation hors ligne : le jeton est fourni par l'administrateur pour cet appareil. */
    fun activateOffline(context: Context, token: String): Result<Unit> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val deviceId = deviceId(context, prefs)
        val clean = token.split(Regex("\\s+"))
            .filter { it.contains('.') }
            .maxByOrNull { it.length }
            .orEmpty()
        if (!verifyToken(clean, deviceId, System.currentTimeMillis())) {
            return Result.failure(IllegalArgumentException("الرمز غير صالح لهذا الجهاز"))
        }
        writeProtectedToken(prefs, clean)
        prefs.edit()
            .putString(KEY_LICENSE, "OFFLINE")
            .apply()
        return Result.success(Unit)
    }

    private fun readProtectedToken(prefs: android.content.SharedPreferences): String {
        val raw = prefs.getString(KEY_TOKEN, "") ?: ""
        if (raw.isEmpty()) return ""
        if (!raw.startsWith("enc:")) {
            // Migrate legacy plaintext token into Keystore encryption.
            runCatching { writeProtectedToken(prefs, raw) }
            return raw
        }
        return runCatching {
            val cipher = Base64.decode(raw.removePrefix("enc:"), Base64.NO_WRAP)
            String(BackupCrypto.decrypt(cipher), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun writeProtectedToken(prefs: android.content.SharedPreferences, token: String) {
        val encoded = "enc:" + Base64.encodeToString(
            BackupCrypto.encrypt(token.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        prefs.edit().putString(KEY_TOKEN, encoded).apply()
    }

    private fun verifyStoredToken(token: String, deviceId: String, nowMs: Long): Boolean =
        token.isNotBlank() && verifyToken(token, deviceId, nowMs)

    /** Format du jeton : base64(payloadJson).base64(signature) */
    private fun verifyToken(token: String, deviceId: String, nowMs: Long): Boolean {
        if (LICENSE_PUBLIC_KEY_B64.isBlank()) return false
        return try {
            val parts = token.split('.')
            if (parts.size != 2) return false
            val payload = Base64.decode(parts[0], Base64.NO_WRAP)
            val sig = Base64.decode(parts[1], Base64.NO_WRAP)
            val pub = KeyFactory.getInstance("RSA").generatePublic(
                X509EncodedKeySpec(Base64.decode(LICENSE_PUBLIC_KEY_B64, Base64.NO_WRAP))
            )
            val verifier = Signature.getInstance("SHA256withRSA")
            verifier.initVerify(pub)
            verifier.update(payload)
            if (!verifier.verify(sig)) return false
            val obj = JSONObject(String(payload, Charsets.UTF_8))
            if (obj.optString("deviceId") != deviceId) return false
            if (obj.has("exp")) {
                val expSec = obj.optLong("exp", 0L)
                if (expSec <= 0L || (nowMs / 1000L) > expSec) return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearActivationForTest(context: Context) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        check(isDebuggable) { "clearActivationForTest is disabled in release builds" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_TOKEN).remove(KEY_LICENSE).apply()
    }

    private fun deviceId(context: Context, prefs: android.content.SharedPreferences): String {
        val cached = prefs.getString(KEY_DEVICE, null)
        if (!cached.isNullOrBlank()) return cached
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (_: Exception) { null }.orEmpty()
        val id = androidId.ifBlank { java.util.UUID.randomUUID().toString().replace("-", "") }.uppercase()
        prefs.edit().putString(KEY_DEVICE, id).apply()
        return id
    }

    private fun ensureFirstRun(prefs: android.content.SharedPreferences, now: Long) {
        if (!prefs.contains(KEY_FIRST_RUN)) {
            prefs.edit().putLong(KEY_FIRST_RUN, now).putLong(KEY_LAST_SEEN, now).apply()
        } else if (!prefs.contains(KEY_LAST_SEEN)) {
            prefs.edit().putLong(KEY_LAST_SEEN, now).apply()
        }
    }
}
