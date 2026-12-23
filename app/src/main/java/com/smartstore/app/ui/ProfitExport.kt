package com.smartstore.app.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.smartstore.app.data.Sale
import java.io.File

/** Exporte le rapport de bénéfice par produit en CSV (séparateur ;, UTF-8 avec BOM pour Excel). */
object ProfitExport {
    private const val MAX_EXPORT_AGE_MS = 24L * 60L * 60L * 1000L

    fun share(context: Context, sales: List<Sale>) {
        val lines = mutableListOf("Produit;Quantité;Ventes HT;Coût;Bénéfice")
        sales.groupBy { it.productName }.forEach { (name, list) ->
            val qty = list.sumOf { it.qty }
            val ht = list.sumOf { InvoicePrinter.htOf(it.amount) }
            val cost = list.sumOf { it.unitCost * it.qty }
            lines.add("${csv(name)};$qty;${fmt(ht)};${fmt(cost)};${fmt(ht - cost)}")
        }
        val totalHt = sales.sumOf { InvoicePrinter.htOf(it.amount) }
        val totalCost = sales.sumOf { it.unitCost * it.qty }
        lines.add("TOTAL;;${fmt(totalHt)};${fmt(totalCost)};${fmt(totalHt - totalCost)}")

        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        pruneOldExports(dir)
        val file = File(dir, "rapport-benefice-${System.currentTimeMillis()}.csv")
        file.writeText("\uFEFF" + lines.joinToString("\n"), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Envoyer le rapport").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun pruneOldExports(dir: File) {
        val cutoff = System.currentTimeMillis() - MAX_EXPORT_AGE_MS
        dir.listFiles { f -> f.isFile && f.lastModified() < cutoff }?.forEach { it.delete() }
    }

    private fun sanitizeFormula(v: String): String =
        if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$v" else v

    private fun csv(v: String): String {
        val safe = sanitizeFormula(v)
        return if (safe.contains(';') || safe.contains('"') || safe.contains('\n') || safe.contains('\r')) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    private fun fmt(d: Double) = String.format(java.util.Locale.US, "%.2f", d)
}
