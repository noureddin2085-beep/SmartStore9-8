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
fun PurchasesScreen(
    products: List<Product>,
    purchases: List<Purchase>,
    currentUser: UserAccount,
    onRecordBatch: (List<PurchaseLine>, String, Double?, (Boolean) -> Unit) -> Unit,
    onCancel: (Purchase) -> Unit,
    suppliers: List<Supplier> = emptyList(),
    onAddSupplier: (String, String, String) -> Unit = { _, _, _ -> },
    onAddProduct: (Product) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    var showAddProduct by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Product?>(null) }
    var qty by rememberSaveable { mutableStateOf("1") }
    var cost by rememberSaveable { mutableStateOf("") }
    val cart = remember { mutableStateListOf<PurchaseLine>() }
    var saving by remember { mutableStateOf(false) }
    var supplier by rememberSaveable { mutableStateOf("") }
    var site by rememberSaveable { mutableStateOf("") }
    var toCancel by remember { mutableStateOf<Purchase?>(null) }
    var showPurchScanner by remember { mutableStateOf(false) }
    var supplierExpanded by remember { mutableStateOf(false) }
    var showAddSupplier by remember { mutableStateOf(false) }
    var purchPaidText by rememberSaveable { mutableStateOf("") }
    var newSupplierName by rememberSaveable { mutableStateOf("") }
    var newSupplierPhone by rememberSaveable { mutableStateOf("") }
    var newSupplierAddress by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                            Icon(Icons.Filled.LocalShipping, null, tint = AmberWarn)
                            Text(stringResource(R.string.purch_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        }
                        if (currentUser.canUseBarcode) {
                            IconButton(onClick = { showPurchScanner = true }) {
                                Icon(Icons.Filled.QrCodeScanner, stringResource(R.string.purch_scan_cd), tint = AmberWarn)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showAddProduct = true }) { Text(tr("+ أضف منتوج")) }
                    }
                    if (showAddProduct) {
                        ProductDialog(
                            initial = null,
                            existingProducts = products,
                            categoryNames = products.map { it.category }.distinct(),
                            onDismiss = { showAddProduct = false },
                            onSave = { onAddProduct(it); showAddProduct = false }
                        )
                    }

                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(
                            value = selected?.name ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.common_product_required)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            products.forEach { p ->
                                DropdownMenuItem(text = { Text(stringResource(R.string.purch_item_fmt, p.name, p.qty)) }, onClick = {
                                    selected = p; cost = p.cost.toString(); expanded = false
                                })
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qty, onValueChange = { qty = it }, label = { Text(stringResource(R.string.common_qty)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp), singleLine = true, modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cost, onValueChange = { cost = it }, label = { Text(stringResource(R.string.purch_cost)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp), singleLine = true, modifier = Modifier.weight(1f)
                        )
                    }

                    ExposedDropdownMenuBox(expanded = supplierExpanded, onExpandedChange = { supplierExpanded = it }) {
                        OutlinedTextField(
                            value = supplier, onValueChange = { supplier = it }, readOnly = true, label = { Text(stringResource(R.string.purch_supplier)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supplierExpanded) },
                            shape = RoundedCornerShape(14.dp), singleLine = true,
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = supplierExpanded, onDismissRequest = { supplierExpanded = false }) {
                            suppliers.forEach { item -> DropdownMenuItem(text = { Text(item.name) }, onClick = { supplier = item.name; supplierExpanded = false }) }
                            DropdownMenuItem(text = { Text(stringResource(R.string.purch_add_supplier)) }, onClick = { supplierExpanded = false; showAddSupplier = true })
                        }
                    }

                    OutlinedTextField(
                        value = site, onValueChange = { site = it },
                        label = { Text(tr("موقع التخزين (اختياري)")) },
                        placeholder = { Text(tr("مثال: المحل الرئيسي، المستودع")) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val p = selected
                            val q = qty.toIntOrNull(); val c = cost.toDoubleOrNull()
                            if (p != null && q != null && c != null) {
                                cart.add(PurchaseLine(p.id, p.name, q, c, site.trim().ifBlank { p.location }))
                                selected = null; qty = "1"; cost = ""
                            }
                        },
                        enabled = selected != null && (qty.toIntOrNull() ?: 0) > 0,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.purch_add_to_invoice), fontWeight = FontWeight.Bold)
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
                        Text(stringResource(R.string.purch_cart_title, cart.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        cart.forEachIndexed { index, line ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.weight(1f)) {
                                    Text(line.productName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(R.string.common_line_fmt, line.qty, money(line.unitCost), money(line.qty * line.unitCost)),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { cart.removeAt(index) }) {
                                    Icon(Icons.Filled.Delete, stringResource(R.string.common_delete), tint = RoseAlert)
                                }
                            }
                        }
                        HorizontalDivider()
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.purch_total), fontWeight = FontWeight.Bold)
                            Text(money(cart.sumOf { it.qty * it.unitCost }), fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedTextField(
                            value = purchPaidText, onValueChange = { purchPaidText = it },
                            label = { Text(tr("المدفوع للمورد (فارغ = المبلغ كاملاً)")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp), singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (!saving) {
                                    saving = true
                                    val paidValue = purchPaidText.replace(',', '.').toDoubleOrNull()
                                    onRecordBatch(cart.toList(), supplier.trim(), paidValue) { ok ->
                                        saving = false
                                        if (ok) { cart.clear(); supplier = ""; purchPaidText = "" }
                                    }
                                }
                            },
                            enabled = cart.isNotEmpty() && !saving,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Filled.AddShoppingCart, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.purch_submit), fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = { cart.clear() }, modifier = Modifier.align(Alignment.End)) {
                            Text(stringResource(R.string.common_clear_cart), color = RoseAlert)
                        }
                    }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.purch_history, purchases.size)) }
        if (purchases.isEmpty()) item { EmptyCard(stringResource(R.string.purch_none)) }
        items(purchases, key = { it.id }) { p ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.productName, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.common_line_fmt, p.qty, money(p.unitCost), money(p.amount)), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.purch_supplier_date, p.supplier.ifBlank { stringResource(R.string.purch_general_supplier) }, dateText(p.date)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (currentUser.canCancelPurchase) {
                        IconButton(onClick = { toCancel = p }) {
                            Icon(Icons.Filled.Undo, stringResource(R.string.common_cancel), tint = RoseAlert)
                        }
                    }
                }
            }
        }
    }

    if (showAddSupplier) {
        AlertDialog(
            onDismissRequest = { showAddSupplier = false; newSupplierName = ""; newSupplierPhone = ""; newSupplierAddress = "" },
            title = { Text(stringResource(R.string.purch_new_supplier_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newSupplierName, onValueChange = { newSupplierName = it }, label = { Text(stringResource(R.string.supplier_name)) }, singleLine = true)
                    OutlinedTextField(value = newSupplierPhone, onValueChange = { newSupplierPhone = it }, label = { Text(stringResource(R.string.supplier_phone)) }, singleLine = true)
                    OutlinedTextField(value = newSupplierAddress, onValueChange = { newSupplierAddress = it }, label = { Text(stringResource(R.string.supplier_address)) }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { if (newSupplierName.isNotBlank()) { onAddSupplier(newSupplierName.trim(), newSupplierPhone, newSupplierAddress); supplier = newSupplierName.trim(); newSupplierName = ""; newSupplierPhone = ""; newSupplierAddress = ""; showAddSupplier = false } }) { Text(stringResource(R.string.purch_save_supplier)) } },
            dismissButton = { TextButton(onClick = { showAddSupplier = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    if (showPurchScanner) {
        BarcodeScannerDialog(
            title = stringResource(R.string.purch_scan_title),
            onScanned = { code ->
                val match = products.firstOrNull { it.sku.equals(code.trim(), ignoreCase = true) || (it.shopCode.isNotBlank() && it.shopCode.equals(code.trim(), ignoreCase = true)) }
                if (match != null) {
                    selected = match
                    cost = match.cost.toString()
                }
            },
            onDismiss = { showPurchScanner = false }
        )
    }

    toCancel?.let { p ->
        AlertDialog(
            onDismissRequest = { toCancel = null },
            title = { Text(stringResource(R.string.purch_cancel_title)) },
            text = { Text(stringResource(R.string.purch_cancel_msg, p.qty)) },
            confirmButton = { TextButton(onClick = { onCancel(p); toCancel = null }) { Text(stringResource(R.string.common_confirm), color = RoseAlert) } },
            dismissButton = { TextButton(onClick = { toCancel = null }) { Text(stringResource(R.string.common_back)) } }
        )
    }
}

/* ================= إدارة الحسابات والصلاحيات (Admin Permissions) ================= */
