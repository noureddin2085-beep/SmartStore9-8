package com.smartstore.app.ui

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.smartstore.app.AppLanguage
import com.smartstore.app.data.InvoiceLine
import java.io.File
import java.io.FileOutputStream

/** نصوص الفاتورة حسب لغة التطبيق التي يختارها المدير */
data class InvLabels(
    val rtl: Boolean, val invoice: String, val customer: String, val product: String, val qty: String,
    val price: String, val total: String, val ht: String, val tva: String, val ttc: String,
    val plainTotal: String, val cash: String
)

fun invLabels(context: Context): InvLabels = when (AppLanguage.get(context)) {
    "fr" -> InvLabels(false, "Facture n°", "Client", "Produit", "Qté", "Prix", "Total", "Total HT", "TVA 19%", "Total TTC", "Total", "Comptant")
    "en" -> InvLabels(false, "Invoice No.", "Customer", "Product", "Qty", "Price", "Total", "Subtotal excl. tax", "VAT 19%", "Grand total incl. VAT", "Total", "Cash")
    else -> InvLabels(true, "فاتورة رقم", "الزبون", "المنتج", "الكمية", "السعر", "المجموع", "المجموع بدون ضريبة", "TVA 19%", "المجموع الكلي TTC", "الإجمالي", "نقدي")
}

/** يرسم الفاتورة على صفحة PDF. A4 عند العرض الكبير، وإيصال ضيق (80mm) عند العرض الصغير */
private fun drawInvoice(lines: List<InvoiceLine>, customerName: String, invoice: Pair<Long, Long>?, pageW: Int, pageH: Int, L: InvLabels): PdfDocument {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
    val c = page.canvas
    val w = pageW.toFloat()
    val k = if (pageW < 300) 0.7f else 1f
    val pad = 20f * k
    val title = Paint().apply { textSize = 20f * k; isAntiAlias = true; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    val align = if (L.rtl) Paint.Align.RIGHT else Paint.Align.LEFT
    val text = Paint().apply { textSize = 12f * k; isAntiAlias = true; textAlign = align }
    val bold = Paint().apply { textSize = 12f * k; isAntiAlias = true; isFakeBoldText = true; textAlign = align }
    val total = lines.sumOf { it.qty * it.unitPrice }
    val xName = if (L.rtl) w - pad else pad
    val xQty = w * 0.60f
    val xPrice = w * 0.42f
    val xTotal = w * 0.20f
    var y = 50f * k
    c.drawText(if (invoice != null) L.invoice + " " + InvoicePrinter.invoiceLabel(invoice.first, invoice.second) else "SmartStore", w / 2, y, title)
    y += 30f * k
    c.drawText(L.customer + ": " + customerName.ifBlank { L.cash }, xName, y, text); y += 20f * k
    c.drawText(L.product, xName, y, bold)
    c.drawText(L.qty, xQty, y, bold)
    c.drawText(L.price, xPrice, y, bold)
    c.drawText(L.total, xTotal, y, bold)
    y += 8f * k
    c.drawLine(pad, y, w - pad, y, text)
    y += 18f * k
    lines.forEach { l ->
        c.drawText(l.productName, xName, y, text)
        c.drawText(l.qty.toString(), xQty, y, text)
        c.drawText(money(l.unitPrice), xPrice, y, text)
        c.drawText(money(l.qty * l.unitPrice), xTotal, y, text)
        y += 18f * k
    }
    y += 10f * k
    c.drawLine(pad, y, w - pad, y, text)
    y += 20f * k
    if (invoice != null) {
        val ht = InvoicePrinter.htOf(total)
        c.drawText(L.ht + ": ${money(ht)}", xName, y, text); y += 18f * k
        c.drawText(L.tva + ": ${money(total - ht)}", xName, y, text); y += 18f * k
        c.drawText(L.ttc + ": ${money(total)}", xName, y, bold)
    } else {
        c.drawText(L.plainTotal + ": ${money(total)}", xName, y, bold)
    }
    doc.finishPage(page)
    return doc
}

/** حفظ الفاتورة كملف PDF في مجلد التنزيلات (Download). يرجع رابط الملف أو null عند الفشل */
fun savePdfToDownloads(context: Context, lines: List<InvoiceLine>, customerName: String, invoice: Pair<Long, Long>?, thermal: Boolean): Uri? {
    val base = if (invoice != null) "facture-" + InvoicePrinter.invoiceLabel(invoice.first, invoice.second).replace('/', '-') else "facture-" + System.currentTimeMillis()
    val name = base + (if (thermal) "-80mm" else "") + ".pdf"
    val doc = if (thermal) drawInvoice(lines, customerName, invoice, 227, 260 + lines.size * 20, invLabels(context))
    else drawInvoice(lines, customerName, invoice, 595, 842, invLabels(context))
    return try {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                null
            } else {
                val out = resolver.openOutputStream(uri)
                if (out == null) {
                    null
                } else {
                    out.use { doc.writeTo(it) }
                    val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    uri
                }
            }
        } else {
            // أندرويد 7 إلى 9: نحفظ في مجلد التطبيق الذي لا يحتاج إذناً، ونعرضه عبر FileProvider
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            val file = File(dir, name)
            FileOutputStream(file).use { doc.writeTo(it) }
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        }
    } catch (e: Exception) {
        null
    } finally {
        doc.close()
    }
}

/** طباعة الفاتورة: تُحفظ كملف PDF في التنزيلات ثم تُفتح في تطبيق عرض PDF حيث يمكن طباعتها */
fun printInvoice(context: Context, lines: List<InvoiceLine>, customerName: String, invoice: Pair<Long, Long>?, thermal: Boolean) {
    try {
        val uri = savePdfToDownloads(context, lines, customerName, invoice, thermal)
        if (uri == null) {
            Toast.makeText(context, "تعذر إنشاء ملف الفاتورة", Toast.LENGTH_LONG).show()
            return
        }
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(view)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "لا يوجد تطبيق لعرض PDF على هذا الهاتف. الملف محفوظ في التنزيلات", Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(context, "تعذرت الطباعة: ${e.message ?: ""}", Toast.LENGTH_LONG).show()
    }
}
