package com.smartstore.app.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.Product
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Track which invoices were printed (local device preference). */
object PrintedInvoiceStore {
    private const val PREFS = "smartstore_print"
    private const val KEY = "printed_invoice_keys"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun key(invoiceNo: Long, date: Long): String {
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(date))
        return "${invoiceNo}_$day"
    }

    fun isPrinted(ctx: Context, invoiceNo: Long, date: Long): Boolean =
        prefs(ctx).getStringSet(KEY, emptySet())?.contains(key(invoiceNo, date)) == true

    fun markPrinted(ctx: Context, invoiceNo: Long, date: Long) {
        val p = prefs(ctx)
        val cur = p.getStringSet(KEY, emptySet())?.toMutableSet() ?: mutableSetOf()
        cur.add(key(invoiceNo, date))
        p.edit().putStringSet(KEY, cur).apply()
    }
}

private data class InvoiceGroup(
    val no: Long,
    val date: Long,
    val customer: String,
    val lines: List<Sale>,
    val total: Double
)

private enum class PrintHubTab { STOCK, INVOICES }
private enum class StockFilter { ALL, DATE, PRODUCT, CATEGORY, SUPPLIER }

@Composable
fun PrintCenterScreen(
    products: List<Product>,
    sales: List<Sale>,
    purchases: List<Purchase>,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    var tab by rememberSaveable { mutableStateOf(PrintHubTab.INVOICES.name) }
    val currentTab = runCatching { PrintHubTab.valueOf(tab) }.getOrDefault(PrintHubTab.INVOICES)

    var preview by remember { mutableStateOf<InvoiceGroup?>(null) }
    var printedTick by remember { mutableStateOf(0) } // force refresh after mark

    val invoiceGroups = remember(sales) {
        sales.filter { it.invoiceNo != null && it.invoiceNo!! > 0L }
            .groupBy { it.invoiceNo!! }
            .map { (no, group) ->
                InvoiceGroup(
                    no = no,
                    date = group.minOf { it.date },
                    customer = group.first().customerName,
                    lines = group.sortedBy { it.id },
                    total = group.sumOf { it.amount }
                )
            }
            .sortedByDescending { it.date }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(cs.background)
            .navigationBarsPadding()
    ) {
        // Header
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(cs.primaryContainer.copy(alpha = 0.5f), cs.background)
                    )
                )
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("إغلاق"))
                }
                Icon(Icons.Filled.Print, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("مركز الطباعة"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = currentTab == PrintHubTab.INVOICES,
                    onClick = { tab = PrintHubTab.INVOICES.name },
                    label = { Text(tr("الفواتير")) },
                    leadingIcon = { Icon(Icons.Filled.ReceiptLong, null, Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = currentTab == PrintHubTab.STOCK,
                    onClick = { tab = PrintHubTab.STOCK.name },
                    label = { Text(tr("المخزون")) },
                    leadingIcon = { Icon(Icons.Filled.Inventory2, null, Modifier.size(16.dp)) }
                )
            }
        }

        HorizontalDivider(color = sc.cardBorder)

        when (currentTab) {
            PrintHubTab.INVOICES -> InvoicesPrintPane(
                groups = invoiceGroups,
                printedTick = printedTick,
                onOpen = { preview = it }
            )
            PrintHubTab.STOCK -> StockPrintPane(
                products = products,
                purchases = purchases
            )
        }
    }

    preview?.let { inv ->
        val invLines = inv.lines.map {
            InvoiceLine(it.productId ?: 0L, it.productName, it.qty, it.unitPrice)
        }
        InvoicePreviewDialog(
            lines = invLines,
            customerName = inv.customer,
            invoice = inv.no to inv.date,
            onPrintA4 = {
                printInvoice(context, invLines, inv.customer, inv.no to inv.date, false)
                PrintedInvoiceStore.markPrinted(context, inv.no, inv.date)
                printedTick++
                preview = null
            },
            onPrintThermal = {
                printInvoice(context, invLines, inv.customer, inv.no to inv.date, true)
                PrintedInvoiceStore.markPrinted(context, inv.no, inv.date)
                printedTick++
                preview = null
            },
            onDismiss = { preview = null }
        )
    }
}

@Composable
private fun InvoicesPrintPane(
    groups: List<InvoiceGroup>,
    printedTick: Int,
    onOpen: (InvoiceGroup) -> Unit
) {
    val context = LocalContext.current
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf("all") } // all | printed | unprinted
    var query by rememberSaveable { mutableStateOf("") }

    // read printedTick so recomposition sees markPrinted
    @Suppress("UNUSED_VARIABLE")
    val tick = printedTick

    val filtered = groups.filter { g ->
        val printed = PrintedInvoiceStore.isPrinted(context, g.no, g.date)
        val statusOk = when (filter) {
            "printed" -> printed
            "unprinted" -> !printed
            else -> true
        }
        val q = query.trim()
        val textOk = q.isEmpty() ||
            g.no.toString().contains(q) ||
            g.customer.contains(q, true) ||
            InvoicePrinter.invoiceLabel(g.no, g.date).contains(q, true)
        statusOk && textOk
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(tr("بحث برقم الفاتورة أو الزبون")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            shape = RoundedCornerShape(14.dp)
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text(tr("الكل ({0})", groups.size)) })
            FilterChip(selected = filter == "unprinted", onClick = { filter = "unprinted" }, label = { Text(tr("غير مطبوعة")) })
            FilterChip(selected = filter == "printed", onClick = { filter = "printed" }, label = { Text(tr("مطبوعة")) })
        }

        if (filtered.isEmpty()) {
            Text(tr("لا توجد فواتير مطابقة"), color = cs.onSurfaceVariant)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { "${it.no}_${it.date}" }) { g ->
                val printed = PrintedInvoiceStore.isPrinted(context, g.no, g.date)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
                    border = BorderStroke(1.dp, sc.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(g) }
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tr("فاتورة ") + InvoicePrinter.invoiceLabel(g.no, g.date),
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                            Text(
                                listOf(
                                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(g.date)),
                                    g.customer.ifBlank { tr("نقدي") },
                                    money(g.total)
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                tr("{0} بند", g.lines.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (printed) Color(0xFF059669).copy(alpha = 0.12f)
                            else Color(0xFFD97706).copy(alpha = 0.14f)
                        ) {
                            Text(
                                if (printed) tr("مطبوعة") else tr("غير مطبوعة"),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                color = if (printed) Color(0xFF059669) else Color(0xFFB45309),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Icon(Icons.Filled.Print, null, tint = cs.primary, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StockPrintPane(products: List<Product>, purchases: List<Purchase>) {
    val context = LocalContext.current
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf(StockFilter.ALL.name) }
    val stockFilter = runCatching { StockFilter.valueOf(filter) }.getOrDefault(StockFilter.ALL)
    var query by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }

    val categories = remember(products) { products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted() }
    val suppliers = remember(purchases) { purchases.map { it.supplier }.filter { it.isNotBlank() }.distinct().sorted() }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var selectedSupplier by rememberSaveable { mutableStateOf("") }

    val filtered = remember(products, purchases, stockFilter, query, day, selectedCategory, selectedSupplier) {
        var list = products
        when (stockFilter) {
            StockFilter.PRODUCT -> {
                val q = query.trim()
                if (q.isNotEmpty()) {
                    list = list.filter {
                        it.name.contains(q, true) || it.sku.contains(q, true) || it.category.contains(q, true)
                    }
                }
            }
            StockFilter.CATEGORY -> {
                if (selectedCategory.isNotBlank()) list = list.filter { it.category.equals(selectedCategory, true) }
            }
            StockFilter.SUPPLIER -> {
                if (selectedSupplier.isNotBlank()) {
                    val names = purchases.filter { it.supplier.equals(selectedSupplier, true) }
                        .map { it.productName.trim().lowercase() }
                        .toSet()
                    list = list.filter { it.name.trim().lowercase() in names }
                }
            }
            StockFilter.DATE -> {
                // products that had purchase or sale movement on that calendar day — approximate via purchases
                val dayProducts = purchases.filter {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it.date)) == day
                }.map { it.productName.trim().lowercase() }.toSet()
                list = list.filter { it.name.trim().lowercase() in dayProducts }
            }
            StockFilter.ALL -> Unit
        }
        list.sortedBy { it.name }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("طباعة تقرير المخزون حسب:"), fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                StockFilter.ALL to tr("الكل"),
                StockFilter.DATE to tr("التاريخ"),
                StockFilter.PRODUCT to tr("المنتج"),
                StockFilter.CATEGORY to tr("الفئة"),
                StockFilter.SUPPLIER to tr("المورد")
            ).forEach { (f, label) ->
                FilterChip(
                    selected = stockFilter == f,
                    onClick = { filter = f.name },
                    label = { Text(label) },
                    leadingIcon = {
                        Icon(
                            when (f) {
                                StockFilter.DATE -> Icons.Filled.CalendarMonth
                                StockFilter.PRODUCT -> Icons.Filled.Search
                                StockFilter.CATEGORY -> Icons.Filled.Category
                                StockFilter.SUPPLIER -> Icons.Filled.LocalShipping
                                else -> Icons.Filled.FilterList
                            },
                            null,
                            Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        when (stockFilter) {
            StockFilter.PRODUCT -> OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("اسم المنتج أو الباركود")) },
                shape = RoundedCornerShape(14.dp)
            )
            StockFilter.DATE -> OutlinedTextField(
                value = day,
                onValueChange = { day = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("التاريخ (yyyy-MM-dd)")) },
                shape = RoundedCornerShape(14.dp)
            )
            StockFilter.CATEGORY -> Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory.equals(cat, true),
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }
            StockFilter.SUPPLIER -> Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suppliers.forEach { s ->
                    FilterChip(
                        selected = selectedSupplier.equals(s, true),
                        onClick = { selectedSupplier = s },
                        label = { Text(s) }
                    )
                }
            }
            StockFilter.ALL -> Unit
        }

        Text(tr("{0} منتج في التقرير", filtered.size), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)

        OutlinedButton(
            onClick = {
                val html = buildStockHtml(filtered, stockFilter, day, selectedCategory, selectedSupplier, query)
                InvoicePrinter.print(context, html, thermal = false)
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            enabled = filtered.isNotEmpty()
        ) {
            Icon(Icons.Filled.Print, null)
            Spacer(Modifier.width(8.dp))
            Text(tr("طباعة تقرير المخزون (A4)"))
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { p ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = cs.surface),
                    border = BorderStroke(1.dp, sc.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(p.category, p.sku).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Text(
                            "${p.qty}",
                            fontWeight = FontWeight.Bold,
                            color = if (p.qty <= p.minQty) Color(0xFFDC2626) else cs.primary
                        )
                    }
                }
            }
        }
    }
}

private fun buildStockHtml(
    products: List<Product>,
    filter: StockFilter,
    day: String,
    category: String,
    supplier: String,
    query: String
): String {
    val title = when (filter) {
        StockFilter.ALL -> "تقرير المخزون — الكل"
        StockFilter.DATE -> "تقرير المخزون — تاريخ $day"
        StockFilter.PRODUCT -> "تقرير المخزون — بحث: $query"
        StockFilter.CATEGORY -> "تقرير المخزون — فئة: $category"
        StockFilter.SUPPLIER -> "تقرير المخزون — مورد: $supplier"
    }
    val rows = products.joinToString("") { p ->
        """
        <tr>
          <td>${escHtml(p.name)}</td>
          <td>${escHtml(p.category)}</td>
          <td>${escHtml(p.sku)}</td>
          <td style="text-align:center">${p.qty}</td>
          <td style="text-align:left">${"%,.2f".format(Locale.US, p.cost)}</td>
          <td style="text-align:left">${"%,.2f".format(Locale.US, p.price)}</td>
        </tr>
        """.trimIndent()
    }
    return """
    <html dir="rtl"><head><meta charset="utf-8"/>
    <style>
      body{font-family:sans-serif;padding:16px;color:#0f172a}
      h1{font-size:18px;margin:0 0 8px}
      .meta{color:#64748b;font-size:12px;margin-bottom:12px}
      table{width:100%;border-collapse:collapse;font-size:12px}
      th,td{border:1px solid #e2e8f0;padding:6px 8px}
      th{background:#f1f5f9;text-align:right}
    </style></head><body>
    <h1>$title</h1>
    <div class="meta">SmartStore · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())} · ${products.size} منتج</div>
    <table>
      <tr><th>المنتج</th><th>الفئة</th><th>باركود</th><th>الكمية</th><th>التكلفة</th><th>البيع</th></tr>
      $rows
    </table>
    </body></html>
    """.trimIndent()
}

private fun escHtml(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
