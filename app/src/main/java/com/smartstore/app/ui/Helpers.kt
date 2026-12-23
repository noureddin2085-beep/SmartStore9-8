package com.smartstore.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** تحويل نص yyyy-MM-dd إلى تاريخ (0 إن كان فارغاً أو غير صالح) */
fun parseDue(text: String): Long =
    runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(text.trim())?.time ?: 0L
    }.getOrDefault(0L)

/** نص تاريخ الاستحقاق للحقل في النماذج */
fun dueText(ms: Long): String =
    if (ms <= 0L) "" else SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

/** ملاحظة تنبيه الاستحقاق: متأخر / يستحق قريباً / تاريخ الاستحقاق */
fun dueSuffix(due: Long): String {
    if (due <= 0L) return ""
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val date = dueText(due)
    return when {
        due < now -> tr(" — متأخر منذ {0} يوم (استحقاق {1})", maxOf((now - due) / day, 1L), date)
        (due - now) / day <= 7 -> tr(" — يستحق خلال {0} يوم ({1})", maxOf((due - now) / day, 1L), date)
        else -> tr(" — يستحق في {0}", date)
    }
}

/** فتح واتساب برسالة تذكير بالدين */
fun sendWhatsAppReminder(context: Context, phone: String, name: String, debt: Double) {
    val digits = phone.filter { it.isDigit() }
    val intl = if (digits.startsWith("0")) "213" + digits.drop(1) else digits
    val text = tr("مرحباً {1}، المبلغ المستحق عليكم هو {0} دج. شكراً لثقتكم.", money(debt), name)
    val uri = "https://wa.me/$intl?text=" + URLEncoder.encode(text, "UTF-8")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
}
