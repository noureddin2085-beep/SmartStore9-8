package com.smartstore.app.ui

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.Sale
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** طباعة الفواتير وحساب الضريبة (الأسعار شاملة 19%) */
object InvoicePrinter {
    private var webRef: WeakReference<WebView>? = null

    private fun esc(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    /** المبلغ بدون ضريبة من مبلغ شامل الضريبة */
    fun htOf(ttc: Double): Double = Math.round(ttc / 1.19 * 100) / 100.0

    /** رقم الفاتورة بصيغة سنة/رقم، مثل 2026/0001 */
    fun invoiceLabel(no: Long, date: Long): String =
        SimpleDateFormat("yyyy", Locale.US).format(Date(date)) + "/" + String.format(Locale.US, "%04d", no)

    /** آخر فاتورة صادرة: (الرقم، التاريخ) */
    fun latestInvoice(sales: List<Sale>): Pair<Long, Long>? {
        val no = sales.mapNotNull { it.invoiceNo }.maxOrNull() ?: return null
        val date = sales.filter { it.invoiceNo == no }.minOf { it.date }
        return no to date
    }

    fun buildHtml(lines: List<InvoiceLine>, thermal: Boolean, customerName: String = "", invoice: Pair<Long, Long>? = null): String {
        val total = lines.sumOf { it.qty * it.unitPrice }
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(invoice?.second ?: System.currentTimeMillis()))
        val rows = lines.joinToString("") { l ->
            "<tr><td>${esc(l.productName)}</td><td>${l.qty}</td><td>${money(l.unitPrice)}</td><td>${money(l.qty * l.unitPrice)}</td></tr>"
        }
        val title = if (invoice != null) "فاتورة رقم " + invoiceLabel(invoice.first, invoice.second) else "SmartStore"
        val taxBlock = if (invoice != null) {
            val ht = htOf(total)
            "<p>المجموع بدون ضريبة: ${money(ht)}</p><p>TVA 19%: ${money(total - ht)}</p><p class=\"total\">المجموع الكلي TTC: ${money(total)}</p>"
        } else {
            "<p class=\"total\">الإجمالي: ${money(total)}</p>"
        }
        val fontSize = if (thermal) "12px" else "14px"
        val width = if (thermal) "72mm" else "190mm"
        return """<!DOCTYPE html><html dir="rtl"><head><meta charset="utf-8">
<style>
body{font-family:sans-serif;font-size:$fontSize;width:$width;margin:0 auto;direction:rtl}
h2{text-align:center;margin:4px 0}
table{width:100%;border-collapse:collapse}
th,td{padding:4px;border-bottom:1px solid #ccc;text-align:right}
.total{font-weight:bold;font-size:1.2em;margin-top:8px;text-align:left}
</style></head><body>
<h2>${esc(title)}</h2><p style="text-align:center">$date</p>
${if (customerName.isNotBlank()) "<p>الزبون: ${esc(customerName)}</p>" else ""}
<table><tr><th>المنتج</th><th>الكمية</th><th>السعر</th><th>المجموع</th></tr>$rows</table>
$taxBlock
</body></html>""".trimIndent()
    }

    fun print(context: Context, html: String, thermal: Boolean) {
        try {
            startPrint(context, html, thermal)
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "تعذرت الطباعة على هذا الجهاز: ${e.message ?: ""}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun startPrint(context: Context, html: String, thermal: Boolean) {
        val web = WebView(context)
        web.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
        }
        webRef = WeakReference(web)
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                if (pm != null && view != null) {
                    val media = if (thermal) PrintAttributes.MediaSize("thermal80", "80mm", 3150, 11000)
                    else PrintAttributes.MediaSize.ISO_A4
                    val attrs = PrintAttributes.Builder()
                        .setMediaSize(media)
                        .setMinMargins(if (thermal) PrintAttributes.Margins(100, 100, 100, 100) else PrintAttributes.Margins.NO_MARGINS)
                        .build()
                    pm.print("SmartStore-Invoice", view.createPrintDocumentAdapter("SmartStore-Invoice"), attrs)
                }
                webRef = null
            }
        }
        web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }
}
