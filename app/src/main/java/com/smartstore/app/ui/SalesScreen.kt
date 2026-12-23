package com.smartstore.app.ui
import com.smartstore.app.AppStrings

import android.net.Uri
import android.app.Activity
import com.smartstore.app.AppLanguage
import com.smartstore.app.R
import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.Customer
import com.smartstore.app.data.PurchaseLine
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.CompositionLocalProvider
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartstore.app.data.Product
import com.smartstore.app.data.FinancialYear
import com.smartstore.app.data.AdminAuditLog
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.CashEntry
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import com.smartstore.app.data.UserAccount
import com.smartstore.app.data.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesScreen(
    products: List<Product>,
    sales: List<Sale>,
    currentUser: UserAccount,
    onRecordBatch: (List<InvoiceLine>, String, Long?, Double?, Boolean, (Boolean) -> Unit) -> Unit,
    onCancel: (Sale) -> Unit,
    customers: List<Customer> = emptyList(),
    onAddCustomer: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onReturn: (Sale, Int, (Boolean) -> Unit) -> Unit = { _, _, _ -> }
) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Product?>(null) }
    var qty by rememberSaveable { mutableStateOf("1") }
    var price by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var toCancel by remember { mutableStateOf<Sale?>(null) }
    var toReturn by remember { mutableStateOf<Sale?>(null) }
    var returnQtyText by remember { mutableStateOf("") }
    var returning by remember { mutableStateOf(false) }
    var showSaleScanner by remember { mutableStateOf(false) }
    val cart = remember { mutableStateListOf<InvoiceLine>() }
    var printLines by remember { mutableStateOf<List<InvoiceLine>?>(null) }
    var printCustomer by remember { mutableStateOf("") }
    var customerId by remember { mutableStateOf<Long?>(null) }
    var customerExpanded by remember { mutableStateOf(false) }
    var showNewCustomer by remember { mutableStateOf(false) }
    var paidText by rememberSaveable { mutableStateOf("") }
    var wantInvoice by remember { mutableStateOf(false) }
    var printWithInvoice by remember { mutableStateOf(false) }
    var btPrintLines by remember { mutableStateOf<List<Sale>?>(null) }
    if (showNewCustomer) {
        CustomerFormDialog(initial = null, onDismiss = { showNewCustomer = false }) { n, ph, a, t, no, _ ->
            onAddCustomer(n, ph, a, t, no); showNewCustomer = false
        }
    }
    val printContext = LocalContext.current
    printLines?.let { lines ->
        val inv = if (printWithInvoice) InvoicePrinter.latestInvoice(sales) else null
        InvoicePreviewDialog(
            lines = lines,
            customerName = printCustomer,
            invoice = inv,
            onPrintA4 = { printInvoice(printContext, lines, printCustomer, inv, false); printLines = null },
            onPrintThermal = { printInvoice(printContext, lines, printCustomer, inv, true); printLines = null },
            onDismiss = { printLines = null }
        )
    }
    var saving by remember { mutableStateOf(false) }
    var scanNotice by remember { mutableStateOf<String?>(null) }

    val qNum = qty.toIntOrNull() ?: 0
    val pNum = price.toDoubleOrNull() ?: 0.0
    val lineTotal = (qNum * pNum).coerceAtLeast(0.0)

    val appCtx = LocalContext.current
    fun applyScannedBarcode(code: String) {
        val clean = code.trim()
        val match = products.firstOrNull { it.sku.equals(clean, ignoreCase = true) || (it.shopCode.isNotBlank() && it.shopCode.equals(clean, ignoreCase = true)) }
        if (match != null) {
            selected = match
            price = match.price.toString()
            scanNotice = appCtx.getString(R.string.sales_scan_ok, match.name)
        } else {
            scanNotice = appCtx.getString(R.string.sales_scan_not_found, clean)
        }
    }

    val posItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        if (products.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.sales_quick_pick), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    if (currentUser.canUseBarcode) {
                        FilledTonalButton(
                            onClick = { showSaleScanner = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.sales_scan_btn), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                scanNotice?.let { info ->
                    Text(
                        text = info,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected != null) EmeraldProfit else AmberWarn,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    products.filter { it.qty > 0 }.take(10).forEach { p ->
                        val isSel = selected?.id == p.id
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.width(132.dp).clickable {
                                selected = p
                                price = p.price.toString()
                                scanNotice = null
                            }
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(p.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(money(p.price), fontWeight = FontWeight.ExtraBold, color = BluePrimary, style = MaterialTheme.typography.labelMedium)
                                Text(stringResource(R.string.common_available, p.qty), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.PointOfSale, null, tint = BluePrimary)
                            Text(stringResource(R.string.sales_quick_invoice), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        }
                        if (currentUser.canUseBarcode) {
                            IconButton(onClick = { showSaleScanner = true }) {
                                Icon(Icons.Filled.QrCodeScanner, stringResource(R.string.sales_scan_cd), tint = BluePrimary)
                            }
                        }
                    }

                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(
                            value = selected?.let { stringResource(R.string.sales_selected_fmt, it.name, it.qty) } ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.common_product_required)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            products.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sales_item_fmt, p.name, p.qty)) },
                                    onClick = {
                                        selected = p
                                        price = p.price.toString()
                                        scanNotice = null
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qty,
                            onValueChange = { qty = it },
                            label = { Text(stringResource(R.string.common_qty)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = price,
                            onValueChange = { price = it },
                            label = { Text(stringResource(R.string.sales_unit_price)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.sales_note)) },
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.sales_total_due), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(money(lineTotal), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = EmeraldProfit)
                    }

                    Button(
                        onClick = {
                            val p = selected
                            val q = qty.toIntOrNull(); val pr = price.toDoubleOrNull()
                            if (p != null && q != null && pr != null) {
                                val inCart = cart.filter { it.productId == p.id }.sumOf { it.qty }
                                if (q + inCart <= p.qty) {
                                    if (pr < p.cost) android.widget.Toast.makeText(appCtx, tr("تنبيه: سعر البيع ({0}) أقل من سعر الشراء ({1}) للمنتج {2}", money(pr), money(p.cost), p.name), android.widget.Toast.LENGTH_LONG).show()
                                    cart.add(InvoiceLine(p.id, p.name, q, pr))
                                    selected = null; qty = "1"; price = ""; scanNotice = null
                                } else {
                                    scanNotice = appCtx.getString(R.string.sales_err_stock, (p.qty - inCart).coerceAtLeast(0))
                                }
                            }
                        },
                        enabled = selected != null && qNum > 0,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sales_add_to_invoice), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (cart.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.sales_cart_title, cart.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        cart.forEachIndexed { index, line ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f)) {
                                    Text(line.productName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(R.string.common_line_fmt, line.qty, money(line.unitPrice), money(line.qty * line.unitPrice)),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { cart.removeAt(index) }) {
                                    Icon(Icons.Filled.Delete, stringResource(R.string.common_delete), tint = RoseAlert)
                                }
                            }
                        }
                        val selectedCustomer = customers.find { it.id == customerId }
                        ExposedDropdownMenuBox(expanded = customerExpanded, onExpandedChange = { customerExpanded = it }) {
                            OutlinedTextField(
                                value = selectedCustomer?.name ?: tr("بدون زبون (بيع نقدي)"),
                                onValueChange = {}, readOnly = true, label = { Text(tr("الزبون")) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(customerExpanded) },
                                shape = RoundedCornerShape(14.dp), singleLine = true,
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = customerExpanded, onDismissRequest = { customerExpanded = false }) {
                                DropdownMenuItem(text = { Text(tr("بدون زبون (بيع نقدي)")) }, onClick = { customerId = null; customerExpanded = false })
                                customers.forEach { c ->
                                    DropdownMenuItem(text = { Text(c.name) }, onClick = { customerId = c.id; customerExpanded = false })
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { showNewCustomer = true }) { Text(tr("+ زبون جديد")) }
                            if (selectedCustomer != null) {
                                Text(tr("الدين الحالي: {0}", money(selectedCustomer.debt)), color = if (selectedCustomer.debt > 0) RoseAlert else EmeraldProfit)
                            }
                        }
                        if (selectedCustomer != null) {
                            OutlinedTextField(
                                value = paidText, onValueChange = { paidText = it },
                                label = { Text(tr("المبلغ المدفوع (فارغ = المبلغ كاملاً)")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = RoundedCornerShape(14.dp), singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = wantInvoice, onCheckedChange = { wantInvoice = it })
                            Text(tr("إصدار فاتورة رسمية للزبون"))
                        }
                        HorizontalDivider()
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.sales_total_due), fontWeight = FontWeight.Bold)
                            Text(money(cart.sumOf { it.qty * it.unitPrice }), fontWeight = FontWeight.ExtraBold, color = EmeraldProfit)
                        }
                        Button(
                            onClick = {
                                if (!saving) {
                                    saving = true
                                    val snapshot = cart.toList()
                                    val paidValue = if (customerId == null) null else paidText.replace(',', '.').toDoubleOrNull()
                                    val chosenName = customers.find { it.id == customerId }?.name ?: ""
                                    onRecordBatch(snapshot, note.trim(), customerId, paidValue, wantInvoice) { ok ->
                                        saving = false
                                        if (ok) {
                                            cart.clear(); note = ""; printLines = snapshot; printCustomer = chosenName
                                            customerId = null; paidText = ""
                                            printWithInvoice = wantInvoice; wantInvoice = false
                                        }
                                    }
                                }
                            },
                            enabled = cart.isNotEmpty() && !saving,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldProfit),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.sales_confirm), fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { cart.clear() }, modifier = Modifier.align(Alignment.End)) {
                            Text(stringResource(R.string.common_clear_cart), color = RoseAlert)
                        }
                    }
                }
            }
        }

    }

    val historyItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        item { SectionTitle(stringResource(R.string.sales_history, sales.size)) }
        if (sales.isEmpty()) item { EmptyCard(stringResource(R.string.sales_none)) }
        items(sales, key = { it.id }) { s ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.productName, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.common_line_fmt, s.qty, money(s.unitPrice), money(s.amount)), style = MaterialTheme.typography.bodySmall, color = EmeraldProfit, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = buildString {
                                append(dateText(s.date))
                                if (s.note.isNotBlank()) append(" • ${s.note}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        val invoiceLines = if (s.invoiceNo != null) {
                            sales.filter { it.invoiceNo == s.invoiceNo }.ifEmpty { listOf(s) }
                        } else {
                            listOf(s)
                        }
                        btPrintLines = invoiceLines
                    }) {
                        Icon(Icons.Filled.Receipt, tr("طباعة إيصال حراري"), tint = EmeraldProfit)
                    }
                    if (currentUser.canCancelSale && s.qty > 0) {
                        IconButton(onClick = { toReturn = s; returnQtyText = "1" }) {
                            Icon(Icons.Filled.Replay, tr("مرتجع جزئي"), tint = BluePrimary)
                        }
                        IconButton(onClick = { toCancel = s }) {
                            Icon(Icons.Filled.Undo, stringResource(R.string.sales_cancel_cd), tint = RoseAlert)
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        if (maxWidth >= 720.dp) {
            // Tablet / wide-screen split-pane POS layout
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1.05f).fillMaxHeight(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 8.dp, 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = posItems
                )
                LazyColumn(
                    modifier = Modifier.weight(0.95f).fillMaxHeight(),
                    contentPadding = PaddingValues(8.dp, 8.dp, 16.dp, 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = historyItems
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                posItems()
                historyItems()
            }
        }
    }

    if (showSaleScanner) {
        BarcodeScannerDialog(
            title = stringResource(R.string.sales_scan_title),
            onScanned = { code -> applyScannedBarcode(code) },
            onDismiss = { showSaleScanner = false }
        )
    }

    toReturn?.let { s ->
        AlertDialog(
            onDismissRequest = { if (!returning) toReturn = null },
            title = { Text(tr("مرتجع جزئي")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("منتج: {0} — الكمية المباعة: {1}", s.productName, s.qty))
                    Text(tr("سعر الوحدة: {0}", money(s.unitPrice)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = returnQtyText,
                        onValueChange = { returnQtyText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(tr("الكمية المرتجعة")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        tr("المبلغ المسترد: {0}", money((returnQtyText.toIntOrNull() ?: 0) * s.unitPrice)),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !returning && (returnQtyText.toIntOrNull() ?: 0) in 1..s.qty,
                    onClick = {
                        val q = returnQtyText.toIntOrNull() ?: return@TextButton
                        returning = true
                        onReturn(s, q) { ok ->
                            returning = false
                            if (ok) { toReturn = null; returnQtyText = "" }
                        }
                    }
                ) { Text(tr("تأكيد المرتجع"), color = EmeraldProfit) }
            },
            dismissButton = { TextButton(onClick = { toReturn = null }) { Text(tr("إلغاء")) } }
        )
    }

    btPrintLines?.let { lines ->
        BluetoothPrintDialog(sales = lines, onDismiss = { btPrintLines = null })
    }

    toCancel?.let { s ->
        AlertDialog(
            onDismissRequest = { toCancel = null },
            title = { Text(stringResource(R.string.sales_cancel_title)) },
            text = { Text(stringResource(R.string.sales_cancel_msg, s.qty)) },
            confirmButton = { TextButton(onClick = { onCancel(s); toCancel = null }) { Text(stringResource(R.string.common_confirm), color = RoseAlert) } },
            dismissButton = { TextButton(onClick = { toCancel = null }) { Text(stringResource(R.string.common_back)) } }
        )
    }
}

/* ================= الشراء (+ Camera Barcode) ================= */
