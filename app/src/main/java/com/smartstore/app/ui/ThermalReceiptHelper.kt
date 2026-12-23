package com.smartstore.app.ui

import android.content.Context
import android.content.Intent
import com.smartstore.app.data.Sale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** تنسيق إيصال حراري نصي (58mm/80mm) ومشاركته عبر تطبيقات الطباعة أو واتساب. */
object ThermalReceiptHelper {

    fun buildInvoiceText(
        context: Context,
        sales: List<Sale>,
        widthChars: Int = 32
    ): String {
        val profile = StoreProfilePrefs.load(context)
        val sep = "-".repeat(widthChars.coerceIn(24, 48))
        val first = sales.firstOrNull()
        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(first?.date ?: System.currentTimeMillis()))
        val subtotal = sales.sumOf { it.amount }
        val debt = sales.sumOf { it.debtPart }
        val paid = (subtotal - debt).coerceAtLeast(0.0)
        val tva = if (profile.tvaEnabled) subtotal * (profile.tvaPercent / 100.0) else 0.0
        val grandTotal = subtotal + tva

        return buildString {
            appendLine(profile.storeName)
            if (profile.address.isNotBlank()) appendLine(profile.address)
            if (profile.phone.isNotBlank()) appendLine("${tr("الهاتف")}: ${profile.phone}")
            appendLine(sep)
            if (first?.invoiceNo != null) appendLine("${tr("فاتورة رقم")}: #${first.invoiceNo}")
            appendLine("${tr("التاريخ")}: $dateStr")
            if (!first?.customerName.isNullOrBlank()) appendLine("${tr("الزبون")}: ${first?.customerName}")
            appendLine(sep)
            sales.forEach { s ->
                appendLine(s.productName)
                appendLine("  ${s.qty} x ${money(s.unitPrice)} = ${formatMoneyWithProfile(s.amount, profile)}")
            }
            appendLine(sep)
            if (profile.tvaEnabled) {
                appendLine("${tr("المجموع قبل الضريبة")}: ${formatMoneyWithProfile(subtotal, profile)}")
                appendLine("TVA (${profile.tvaPercent}%): ${formatMoneyWithProfile(tva, profile)}")
            }
            appendLine("${tr("الإجمالي")}: ${formatMoneyWithProfile(grandTotal, profile)}")
            if (debt > 0.0) {
                appendLine("${tr("المدفوع")}: ${formatMoneyWithProfile(paid, profile)}")
                appendLine("${tr("المتبقي (دين)")}: ${formatMoneyWithProfile(debt, profile)}")
            }
            appendLine(sep)
            appendLine(tr("شكراً لتعاملكم معنا"))
        }
    }

    fun shareReceiptText(context: Context, sales: List<Sale>, widthChars: Int = 32) {
        if (sales.isEmpty()) return
        val text = buildInvoiceText(context, sales, widthChars)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, tr("مشاركة الإيصال"))) }
    }
}
