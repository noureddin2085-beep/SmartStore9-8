package com.smartstore.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.print.PrintHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

/** Génération et impression des codes-barres internes (Code 128). */
object LabelPrinter {

    /** Crée un code interne unique, ex. SM1234567. */
    fun newShopCode(): String =
        "SM" + (System.currentTimeMillis() % 10_000_000L).toString().padStart(7, '0')

    private fun barcodeBitmap(content: String, width: Int, height: Int): Bitmap {
        val matrix = MultiFormatWriter().encode(content, BarcodeFormat.CODE_128, width, height)
        val pixels = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            pixels[y * width + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun textPaint(size: Float, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = size
        isFakeBoldText = bold
        textAlign = Paint.Align.CENTER
    }

    /** Feuille A4 (3 colonnes × 8 lignes) avec [copies] étiquettes identiques, 300 dpi. */
    fun printSheet(context: Context, code: String, name: String, copies: Int) = guarded(context) {
        val pageW = 1240
        val pageH = 1754
        val cols = 3
        val rows = 8
        val cellW = pageW / cols
        val cellH = pageH / rows
        val bmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val nameP = textPaint(21f, true)
        val codeP = textPaint(18f)
        val barImg = barcodeBitmap(code, cellW - 120, 110)
        for (i in 0 until minOf(copies, cols * rows)) {
            val cx = (i % cols) * cellW
            val cy = (i / cols) * cellH
            canvas.drawText(name.take(28), cx + cellW / 2f, cy + 35f, nameP)
            canvas.drawBitmap(barImg, cx + 60f, cy + 55f, null)
            canvas.drawText(code, cx + cellW / 2f, cy + 55f + 110f + 25f, codeP)
        }
        print(context, bmp, "SmartStore-A4", 595, 842)
    }

    /** Un seul ملصق (60 × 30 mm environ, 300 dpi). */
    fun printLabel(context: Context, code: String, name: String) = guarded(context) {
        val w = 354
        val h = 177
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.drawText(name.take(24), w / 2f, 30f, textPaint(20f, true))
        canvas.drawBitmap(barcodeBitmap(code, w - 40, 85), 20f, 45f, null)
        canvas.drawText(code, w / 2f, h - 12f, textPaint(17f))
        print(context, bmp, "SmartStore-etiquette", 170, 85)
    }

    /** Empêche la fermeture de l'application en cas d'erreur d'impression. */
    private fun guarded(context: Context, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            android.widget.Toast.makeText(
                context,
                "Erreur d'impression : " + (e.message ?: e.javaClass.simpleName),
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    /**
     * Crée un PDF (A4 ou ملصق) puis l'ouvre avec une application PDF,
     * où l'utilisateur lance l'impression. Ne dépend pas de PrintHelper.
     */
    private fun print(context: Context, bmp: Bitmap, jobName: String, pageW: Int, pageH: Int) {
        val doc = android.graphics.pdf.PdfDocument()
        val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
        page.canvas.drawColor(Color.WHITE)
        page.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, pageW, pageH), null)
        doc.finishPage(page)

        val dir = java.io.File(context.getExternalFilesDir(null), "prints").apply { mkdirs() }
        val file = java.io.File(dir, "$jobName-${System.currentTimeMillis()}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()

        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val view = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(android.content.Intent.createChooser(view, "Imprimer / ouvrir le PDF").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: android.content.ActivityNotFoundException) {
            throw IllegalStateException("Aucune application PDF installée. Installez un lecteur PDF pour imprimer.")
        }
    }
}
