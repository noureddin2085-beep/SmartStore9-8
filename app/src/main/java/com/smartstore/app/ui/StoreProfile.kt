package com.smartstore.app.ui

import android.content.Context

/** إعدادات المتجر والعملة محفوظة محلياً في SharedPreferences بدون تغيير مخطط Room. */
data class StoreProfile(
    val storeName: String = "SmartStore",
    val phone: String = "",
    val address: String = "",
    val currency: String = "د.ج",
    val showCurrency: Boolean = true,
    val tvaEnabled: Boolean = false,
    val tvaPercent: Double = 19.0
)

object StoreProfilePrefs {
    private const val PREF_NAME = "smartstore_store_profile"
    private const val KEY_NAME = "store_name"
    private const val KEY_PHONE = "store_phone"
    private const val KEY_ADDRESS = "store_address"
    private const val KEY_CURRENCY = "currency"
    private const val KEY_SHOW_CURRENCY = "show_currency"
    private const val KEY_TVA_ENABLED = "tva_enabled"
    private const val KEY_TVA_PERCENT = "tva_percent"

    fun load(context: Context): StoreProfile {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return StoreProfile(
            storeName = sp.getString(KEY_NAME, "SmartStore")?.ifBlank { "SmartStore" } ?: "SmartStore",
            phone = sp.getString(KEY_PHONE, "") ?: "",
            address = sp.getString(KEY_ADDRESS, "") ?: "",
            currency = sp.getString(KEY_CURRENCY, "د.ج")?.ifBlank { "د.ج" } ?: "د.ج",
            showCurrency = sp.getBoolean(KEY_SHOW_CURRENCY, true),
            tvaEnabled = sp.getBoolean(KEY_TVA_ENABLED, false),
            tvaPercent = sp.getFloat(KEY_TVA_PERCENT, 19f).toDouble().coerceIn(0.0, 100.0)
        )
    }

    fun save(context: Context, profile: StoreProfile) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putString(KEY_NAME, profile.storeName.trim().ifBlank { "SmartStore" })
            .putString(KEY_PHONE, profile.phone.trim())
            .putString(KEY_ADDRESS, profile.address.trim())
            .putString(KEY_CURRENCY, profile.currency.trim().ifBlank { "د.ج" })
            .putBoolean(KEY_SHOW_CURRENCY, profile.showCurrency)
            .putBoolean(KEY_TVA_ENABLED, profile.tvaEnabled)
            .putFloat(KEY_TVA_PERCENT, profile.tvaPercent.coerceIn(0.0, 100.0).toFloat())
            .apply()
    }
}

fun formatMoneyWithProfile(value: Double, profile: StoreProfile): String =
    if (profile.showCurrency && profile.currency.isNotBlank()) "${money(value)} ${profile.currency}"
    else money(value)
