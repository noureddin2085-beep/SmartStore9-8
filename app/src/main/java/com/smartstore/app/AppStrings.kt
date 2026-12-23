package com.smartstore.app

import android.content.Context

/**
 * يحمل سياق اللغة المختارة ليستخدمه كل كود الخلفية (المستودع والترحيل والتصدير)
 * ويعيد نصوص الرسائل باللغة الصحيحة. يُضبط تلقائياً من AppLanguage.wrap.
 */
object AppStrings {
    @Volatile private var ctx: Context? = null
    fun init(c: Context) { ctx = c }
    fun s(id: Int, vararg args: Any): String = ctx?.getString(id, *args) ?: ""
}
