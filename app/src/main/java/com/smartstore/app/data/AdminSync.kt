package com.smartstore.app.data

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * إرسال المبيعات إلى لوحة الإدارة عبر HTTPS فقط.
 * يرسل رمز الوصول في ترويسة Authorization: Bearer مع منع إعادة التوجيه التلقائية.
 */
object AdminSync {
    private const val PREFS = "smartstore_sync"
    private const val KEY_URL = "url"
    private const val KEY_TOKEN = "token"
    private const val KEY_LAST_ID = "last_sale_id"
    private const val KEY_LAST_AT = "last_sync_at"
    private const val MAX_PER_RUN = 200

    fun url(context: Context): String = prefs(context).getString(KEY_URL, "") ?: ""

    fun token(context: Context): String {
        val raw = prefs(context).getString(KEY_TOKEN, "") ?: ""
        if (raw.isEmpty()) return ""
        if (!raw.startsWith("enc:")) {
            // Migrate legacy plaintext token into Keystore-encrypted storage if possible.
            runCatching {
                val enc = "enc:" + Base64.encodeToString(
                    BackupCrypto.encrypt(raw.toByteArray(Charsets.UTF_8)),
                    Base64.NO_WRAP
                )
                prefs(context).edit().putString(KEY_TOKEN, enc).apply()
            }
            return raw
        }
        return runCatching {
            val cipher = Base64.decode(raw.removePrefix("enc:"), Base64.NO_WRAP)
            String(BackupCrypto.decrypt(cipher), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun lastSyncAt(context: Context): Long = prefs(context).getLong(KEY_LAST_AT, 0L)

    fun lastSyncText(context: Context): String {
        val at = lastSyncAt(context)
        if (at == 0L) return ""
        return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(at))
    }

    fun save(context: Context, url: String, token: String) {
        val cleanUrl = url.trim()
        require(cleanUrl.isEmpty() || cleanUrl.startsWith("https://")) {
            "رابط المزامنة يجب أن يبدأ بـ https://"
        }
        val trimmed = token.trim()
        // Fail closed: never store the sync token in plaintext if Keystore encryption fails.
        val storedToken = if (trimmed.isEmpty()) {
            ""
        } else {
            "enc:" + Base64.encodeToString(
                BackupCrypto.encrypt(trimmed.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP
            )
        }
        prefs(context).edit()
            .putString(KEY_URL, cleanUrl)
            .putString(KEY_TOKEN, storedToken)
            .apply()
    }

    suspend fun push(context: Context, sales: List<Sale>): String {
        val endpoint = url(context)
        require(endpoint.startsWith("https://")) { "رابط المزامنة يجب أن يبدأ بـ https://" }
        val bearer = token(context)
        require(bearer.isNotBlank()) { "رمز المزامنة غير مضبوط" }
        val lastId = prefs(context).getLong(KEY_LAST_ID, 0L)
        val pending = sales.filter { it.id > lastId }.sortedBy { it.id }.take(MAX_PER_RUN)
        if (pending.isEmpty()) return "لا توجد مبيعات جديدة للمزامنة"

        val payload = JSONObject().apply {
            put("sales", JSONArray().apply {
                pending.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("productName", s.productName)
                        put("qty", s.qty)
                        put("unitPrice", s.unitPrice)
                        put("amount", s.amount)
                        put("debtPart", s.debtPart)
                        put("customerName", s.customerName)
                        put("date", s.date)
                        put("invoiceNo", s.invoiceNo ?: 0L)
                    })
                }
            })
        }

        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $bearer")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                error("فشلت المزامنة (HTTP $code) ${body.take(120)}".trim())
            }
            prefs(context).edit()
                .putLong(KEY_LAST_ID, pending.last().id)
                .putLong(KEY_LAST_AT, System.currentTimeMillis())
                .apply()
            return "تمت مزامنة ${pending.size} عملية بيع"
        } finally {
            connection.disconnect()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
