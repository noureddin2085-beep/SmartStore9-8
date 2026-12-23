package com.smartstore.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.Product
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun inventoryModes(): List<String> = listOf(tr("البطاقات"), tr("الحركات"), tr("يومية الشراء"), tr("يومية البيع"), tr("الفواتير"), tr("المخزون المنخفض"), tr("الأرباح"))

private fun fmtDate(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))
private fun dayOf(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

private class Agg {
    var inQty = 0
    var outQty = 0
    var buy = 0.0
    var sell = 0.0
}

@Composable
fun InventoryScreen(products: List<Product>, sales: List<Sale>, purchases: List<Purchase>) {
    val context = LocalContext.current
    Tr.sync(context)
    var mode by rememberSaveable { mutableStateOf(0) }
    var period by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var previewNo by remember { mutableStateOf<Long?>(null) }
    val p = period.trim()
    val q = query.trim()
    fun inPeriod(ms: Long) = p.isEmpty() || dayOf(ms).startsWith(p)

    val cards: List<Pair<String, List<String>>> = when (mode) {
        0 -> products.filter { q.isEmpty() || it.name.contains(q, true) }.map { prod ->
            val moves = (purchases.filter { it.productId == prod.id }.map { Triple(it.date, tr("شراء من ") + it.supplier.ifBlank { "-" }, it.qty) } +
                sales.filter { it.productId == prod.id }.map { Triple(it.date, tr("بيع ") + it.customerName.ifBlank { tr("نقدي") }, -it.qty) })
                .sortedBy { it.first }
            val opening = prod.qty - moves.sumOf { it.third }
            var bal = opening
            val lines = mutableListOf(tr("الرصيد الافتتاحي: {0}", opening))
            moves.forEach { (ms, label, delta) ->
                bal += delta
                if (inPeriod(ms)) lines.add(dayOf(ms) + " | " + label + " | " + (if (delta >= 0) "+" else "") + delta + tr(" | الرصيد ") + bal)
            }
            lines.add(tr("الرصيد الحالي: {0}", prod.qty))
            prod.name to lines
        }
        1 -> {
            val keyLen = if (p.isEmpty()) 4 else if (p.length == 4) 7 else 10
            val map = java.util.TreeMap<String, Agg>()
            purchases.filter { inPeriod(it.date) && (q.isEmpty() || it.productName.contains(q, true)) }.forEach {
                val a = map.getOrPut(dayOf(it.date).take(keyLen)) { Agg() }
                a.inQty += it.qty; a.buy += it.amount
            }
            sales.filter { inPeriod(it.date) && (q.isEmpty() || it.productName.contains(q, true)) }.forEach {
                val a = map.getOrPut(dayOf(it.date).take(keyLen)) { Agg() }
                a.outQty += it.qty; a.sell += it.amount
            }
            map.descendingMap().map { (k, a) ->
                k to listOf(
                    tr("الداخل: {0}", a.inQty),
                    tr("الخارج: {0}", a.outQty),
                    tr("قيمة المشتريات: {0}", money(a.buy)),
                    tr("قيمة المبيعات TTC: {0}", money(a.sell))
                )
            }
        }
        2 -> purchases.filter { inPeriod(it.date) && (q.isEmpty() || it.supplier.contains(q, true) || it.productName.contains(q, true)) }
            .sortedByDescending { it.date }
            .map { pu ->
                (fmtDate(pu.date) + " - " + pu.productName) to listOf(
                    tr("المورد: ") + pu.supplier.ifBlank { "-" },
                    tr("الكمية: {0}", pu.qty),
                    tr("المبلغ: {0}", money(pu.amount))
                )
            }
        3 -> sales.filter { inPeriod(it.date) && (q.isEmpty() || it.customerName.contains(q, true) || it.productName.contains(q, true)) }
            .sortedByDescending { it.date }
            .map { s ->
                val ht = InvoicePrinter.htOf(s.amount)
                (fmtDate(s.date) + " - " + s.productName) to listOf(
                    tr("الزبون: ") + s.customerName.ifBlank { tr("نقدي") },
                    tr("الكمية: {0}", s.qty),
                    tr("المبلغ TTC: {0} | بدون ضريبة: {1} | الضريبة 19%: {2}", money(s.amount), money(ht), money(s.amount - ht)),
                    tr("الفاتورة: ") + (s.invoiceNo?.let { InvoicePrinter.invoiceLabel(it, s.date) } ?: tr("بدون فاتورة"))
                )
            }
        5 -> products.filter { it.qty <= it.minQty && (q.isEmpty() || it.name.contains(q, true)) }
            .sortedBy { it.qty }
            .map { prod ->
                val lastSup = purchases.filter { it.productId == prod.id }.maxByOrNull { it.date }?.supplier?.ifBlank { "-" } ?: "-"
                ("⚠ " + prod.name) to listOf(
                    tr("الكمية الحالية: {0} | حد التنبيه: {1}", prod.qty, prod.minQty),
                    tr("كمية الشراء المقترحة: {0}", maxOf(prod.minQty * 2 - prod.qty, 1)),
                    tr("المورد الأخير: {0}", lastSup)
                )
            }
        6 -> {
            val rows = sales.filter { inPeriod(it.date) && (q.isEmpty() || it.productName.contains(q, true) || it.customerName.contains(q, true)) }
            val byProduct = rows.groupBy { it.productName }.map { (name, list) ->
                val ht = list.sumOf { InvoicePrinter.htOf(it.amount) }
                val cost = list.sumOf { it.unitCost * it.qty }
                (tr("منتج: {0}", name)) to listOf(tr("المبيعات بدون ضريبة: {0}", money(ht)), tr("التكلفة: {0}", money(cost)), tr("الربح: {0}", money(ht - cost)))
            }
            val byCustomer = rows.groupBy { it.customerName.ifBlank { tr("نقدي") } }.map { (name, list) ->
                val ht = list.sumOf { InvoicePrinter.htOf(it.amount) }
                val cost = list.sumOf { it.unitCost * it.qty }
                (tr("زبون: {0}", name)) to listOf(tr("المبيعات بدون ضريبة: {0}", money(ht)), tr("التكلفة: {0}", money(cost)), tr("الربح: {0}", money(ht - cost)))
            }
            byProduct + byCustomer
        }
        else -> emptyList()
    }

    val invoiceGroups: List<Pair<Long, List<Sale>>> = if (mode == 4) {
        sales.filter { it.invoiceNo != null && inPeriod(it.date) && (q.isEmpty() || it.customerName.contains(q, true)) }
            .groupBy { it.invoiceNo!! }
            .toList()
            .sortedByDescending { it.first }
    } else emptyList()

    previewNo?.let { pn ->
        val grp = sales.filter { it.invoiceNo == pn }
        if (grp.isNotEmpty()) {
            InvoicePreviewDialog(
                lines = grp.map { InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice) },
                customerName = grp.first().customerName,
                invoice = pn to grp.minOf { it.date },
                onPrintA4 = { printInvoice(context, grp.map { InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice) }, grp.first().customerName, pn to grp.minOf { it.date }, false); previewNo = null },
                onPrintThermal = { printInvoice(context, grp.map { InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice) }, grp.first().customerName, pn to grp.minOf { it.date }, true); previewNo = null },
                onDismiss = { previewNo = null }
            )
        } else {
            previewNo = null
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            inventoryModes().forEachIndexed { i, label ->
                TextButton(onClick = { mode = i }) {
                    Text(label, fontWeight = if (i == mode) FontWeight.ExtraBold else FontWeight.Normal)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = period, onValueChange = { period = it }, singleLine = true,
                label = { Text(tr("الفترة: 2026 أو 2026-12 أو 2026-12-11")) }, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text(tr("بحث")) }, modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))

        if (mode == 6) {
            androidx.compose.material3.OutlinedButton(
                onClick = { ProfitExport.share(context, sales.filter { inPeriod(it.date) }) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(tr("تصدير التقرير (CSV)")) }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mode == 4) {
                items(invoiceGroups, key = { it.first }) { (no, group) ->
                    val date = group.minOf { it.date }
                    val total = group.sumOf { it.amount }
                    val ht = InvoicePrinter.htOf(total)
                    val lines = listOf(fmtDate(date), tr("الزبون: ") + group.first().customerName.ifBlank { tr("نقدي") }) +
                        group.map { "${it.productName} × ${it.qty} = ${money(it.amount)}" } +
                        listOf(tr("المجموع بدون ضريبة: {0}", money(ht)), "TVA 19%: ${money(total - ht)}", tr("المجموع الكلي TTC: {0}", money(total)))
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("فاتورة ") + InvoicePrinter.invoiceLabel(no, date), fontWeight = FontWeight.Bold)
                            lines.forEach { Text(it) }
                            Button(
                                onClick = {
                                    val invLines = group.map { InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice) }
                                    previewNo = no
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(tr("طباعة أو حفظ PDF")) }
                            Button(
                                onClick = {
                                    val invLines = group.map { InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice) }
                                    val path = savePdfToDownloads(context, invLines, group.first().customerName, no to date, false)?.toString()
                                    android.widget.Toast.makeText(
                                        context,
                                        if (path != null) tr("تم حفظ الملف في مجلد التنزيلات (Download)") else tr("تعذر حفظ الملف"),
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(tr("حفظ PDF")) }
                        }
                    }
                }
            } else {
                items(cards) { (title, lines) ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(title, fontWeight = FontWeight.Bold)
                            lines.forEach { Text(it) }
                        }
                    }
                }
            }
        }
    }
}
