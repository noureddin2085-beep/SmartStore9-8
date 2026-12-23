package com.smartstore.app.ui
import com.smartstore.app.AppStrings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.Product
import com.smartstore.app.data.FinancialYear
import com.smartstore.app.data.AdminAuditLog
import com.smartstore.app.data.AutoBackup
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Customer
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.ProductCategory
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import com.smartstore.app.data.UserAccount
import com.smartstore.app.data.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import com.smartstore.app.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext


@Composable
fun StockScreen(
    products: List<Product>,
    currentUser: UserAccount,
    autoOpenAdd: Boolean = false,
    onConsumeAutoOpen: () -> Unit = {},
    onSave: (Product) -> Unit,
    onDelete: (Product) -> Unit,
    categoryNames: List<String> = emptyList(),
    onAddCategory: (String) -> Unit = {}
) {
    val appCtx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("الكل") }
    var editing by remember { mutableStateOf<Product?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Product?>(null) }
    var showSearchScanner by remember { mutableStateOf(false) }

    LaunchedEffect(autoOpenAdd) {
        if (autoOpenAdd && currentUser.canEditStock) {
            editing = null
            showDialog = true
            onConsumeAutoOpen()
        } else if (autoOpenAdd) {
            onConsumeAutoOpen()
        }
    }

    val categories = remember(products) {
        listOf("الكل", "منخفض", "نفد") + products.map { it.category }.distinct().filter { it.isNotBlank() }
    }

    val shown = products.filter { p ->
        val matchesQuery = query.isBlank() || p.name.contains(query, true) || p.category.contains(query, true) || p.sku.contains(query, true)
        val matchesFilter = when (filter) {
            "الكل" -> true
            "منخفض" -> p.qty in 1..p.minQty
            "نفد" -> p.qty <= 0
            else -> p.category == filter
        }
        matchesQuery && matchesFilter
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.stock_search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, stringResource(R.string.common_clear)) }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentUser.canUseBarcode) {
                        FilledTonalIconButton(
                            onClick = { showSearchScanner = true },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, stringResource(R.string.stock_scan_search_cd))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = filter == cat,
                            onClick = { filter = cat },
                            label = { Text(when (cat) { "الكل" -> stringResource(R.string.common_all); "منخفض" -> stringResource(R.string.common_low); "نفد" -> stringResource(R.string.common_out); else -> cat }) }
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.stock_showing_fmt, shown.size, products.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (shown.isEmpty()) {
                item {
                    EmptyCard(if (products.isEmpty()) stringResource(R.string.stock_empty_none) else stringResource(R.string.stock_empty_filtered))
                }
            }

            items(shown, key = { it.id }) { p ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = p.name.take(2),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = buildString {
                                        append(p.category)
                                        if (p.sku.isNotBlank()) append(" • ${appCtx.getString(R.string.stock_sku_fmt, p.sku)}")
                                        if (p.shopCode.isNotBlank()) append(" • ${tr("باركود المحل")}: ${p.shopCode}")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusChip(p)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.stock_prices_fmt, money(p.price), money(p.cost)),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (currentUser.canEditStock) {
                                Row {
                                    IconButton(onClick = { editing = p; showDialog = true }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Filled.Edit, stringResource(R.string.common_edit), modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { toDelete = p }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Filled.Delete, stringResource(R.string.common_delete), tint = RoseAlert, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (currentUser.canEditStock) {
            ExtendedFloatingActionButton(
                onClick = { editing = null; showDialog = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(stringResource(R.string.stock_new_product)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
            )
        }
    }

    if (showSearchScanner) {
        BarcodeScannerDialog(
            title = stringResource(R.string.stock_scan_title_search),
            onScanned = { code -> query = code },
            onDismiss = { showSearchScanner = false }
        )
    }

    if (showDialog && currentUser.canEditStock) {
        ProductDialog(
            initial = editing,
            existingProducts = products,
            canUseBarcode = currentUser.canUseBarcode,
            categoryNames = categoryNames,
            onAddCategory = onAddCategory,
            onDismiss = { showDialog = false },
            onSave = {
                onSave(it); showDialog = false
            }
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.stock_delete_title)) },
            text = { Text(stringResource(R.string.stock_delete_msg, p.name)) },
            confirmButton = { TextButton(onClick = { onDelete(p); toDelete = null }) { Text(stringResource(R.string.common_delete), color = RoseAlert) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

private fun fmtNum(v: Double): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
private fun marginText(cost: Double, price: Double): String = if (cost > 0) fmtNum((price - cost) / cost * 100) else ""
private fun priceFromMargin(cost: Double, pct: Double): String = fmtNum(cost * (1 + pct / 100))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDialog(
    initial: Product?,
    existingProducts: List<Product> = emptyList(),
    canUseBarcode: Boolean = true,
    categoryNames: List<String> = emptyList(),
    onAddCategory: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    val appCtx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var sku by remember { mutableStateOf(initial?.sku ?: "") }
    var shopCode by remember { mutableStateOf(initial?.shopCode ?: "") }
    var brand by remember { mutableStateOf(initial?.brand ?: "") }
    var location by remember { mutableStateOf(initial?.location ?: "") }
    var cost by remember { mutableStateOf(initial?.cost?.toString() ?: "") }
    var price by remember { mutableStateOf(initial?.price?.toString() ?: "") }
    var margin by remember { mutableStateOf(initial?.let { marginText(it.cost, it.price) } ?: "") }
    var showDiscount by remember { mutableStateOf(false) }
    var discountApplied by remember { mutableStateOf(false) }
    var discountPct by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf(initial?.qty?.toString() ?: "") }
    var minQty by remember { mutableStateOf(initial?.minQty?.toString() ?: "5") }
    var error by remember { mutableStateOf<String?>(null) }
    var showSkuScanner by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var showAddCategory by remember { mutableStateOf(false) }
    var newCategory by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) stringResource(R.string.stock_dialog_add) else stringResource(R.string.stock_dialog_edit), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.stock_name_required)) }, singleLine = true)
                ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(stringResource(R.string.common_category)) },
                        singleLine = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                        categoryNames.distinct().forEach { item ->
                            DropdownMenuItem(text = { Text(item) }, onClick = { category = item; categoryExpanded = false })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.stock_add_category)) }, onClick = { categoryExpanded = false; showAddCategory = true })
                    }
                }
                val printCtx = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = shopCode,
                        onValueChange = { shopCode = it },
                        label = { Text(tr("باركود المحل (اختياري)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = { shopCode = LabelPrinter.newShopCode() }) { Text(tr("توليد")) }
                }
                if (shopCode.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = {
                            LabelPrinter.printSheet(printCtx, shopCode.trim(), name.trim(), 24)
                        }) { Text(tr("طباعة A4")) }
                        OutlinedButton(onClick = {
                            LabelPrinter.printLabel(printCtx, shopCode.trim(), name.trim())
                        }) { Text(tr("طباعة ملصق")) }
                    }
                }
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text(tr("الماركة (اختياري)")) },
                    placeholder = { Text(tr("مثال: Bosch, Toyota, Peugeot")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text(tr("موقع المخزون (اختياري)")) },
                    placeholder = { Text(tr("مثال: المحل الرئيسي، المستودع")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text(stringResource(R.string.stock_barcode)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (canUseBarcode) {
                        FilledTonalIconButton(onClick = { showSkuScanner = true }) {
                            Icon(Icons.Filled.QrCodeScanner, stringResource(R.string.stock_scan_cd))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cost, onValueChange = { cost = it; val c = it.toDoubleOrNull(); val p = price.toDoubleOrNull(); if (c != null && p != null) margin = marginText(c, p) }, label = { Text(stringResource(R.string.stock_cost_required)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = price, onValueChange = { price = it; discountApplied = false; val c = cost.toDoubleOrNull(); val p = it.toDoubleOrNull(); margin = if (c != null && p != null) marginText(c, p) else "" }, label = { Text(stringResource(R.string.stock_price_required)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                    )
                }
                run {
                    val pv = price.toDoubleOrNull(); val cv = cost.toDoubleOrNull()
                    if (pv != null && cv != null && pv < cv) Text(tr("تنبيه: سعر البيع أقل من سعر الشراء"), color = RoseAlert, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = margin,
                        onValueChange = { margin = it; val c = cost.toDoubleOrNull(); val m = it.toDoubleOrNull(); if (c != null && m != null) price = priceFromMargin(c, m); discountApplied = false },
                        label = { Text(tr("نسبة الربح %")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f)
                    )
                    Row(
                        modifier = Modifier.weight(1f).clickable { showDiscount = true },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = discountApplied, onCheckedChange = { if (it) showDiscount = true else discountApplied = false })
                        Text(tr("تخفيض"))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it }, label = { Text(stringResource(R.string.stock_qty_required)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minQty, onValueChange = { minQty = it }, label = { Text(stringResource(R.string.stock_min_alert)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f)
                    )
                }
                error?.let { Text(it, color = RoseAlert, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val c = cost.toDoubleOrNull(); val p = price.toDoubleOrNull()
                val q = qty.toIntOrNull(); val m = minQty.toIntOrNull() ?: 0
                error = when {
                    name.isBlank() -> appCtx.getString(R.string.stock_err_name)
                    sku.isNotBlank() && existingProducts.any { it.sku.trim().equals(sku.trim(), true) && it.id != (initial?.id ?: 0L) } -> appCtx.getString(R.string.stock_err_barcode)
                    c == null || c < 0 -> appCtx.getString(R.string.stock_err_cost)
                    p == null || p < 0 -> appCtx.getString(R.string.stock_err_price)
                    q == null || q < 0 -> appCtx.getString(R.string.stock_err_qty)
                    else -> null
                }
                if (error == null) onSave(
                    Product(
                        id = initial?.id ?: 0,
                        name = name.trim(),
                        category = category.trim().ifEmpty { "عام" },
                        sku = sku.trim(),
                        brand = brand.trim(),
                        location = location.trim(),
                        shopCode = shopCode.trim(),
                        cost = c!!,
                        price = p!!,
                        qty = q!!,
                        minQty = m
                    )
                )
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )

    if (showDiscount) {
        val cur = price.toDoubleOrNull()
        val pct = discountPct.toDoubleOrNull()
        val newPrice = if (cur != null && pct != null && pct >= 0.0 && pct <= 100.0) cur * (1 - pct / 100) else null
        AlertDialog(
            onDismissRequest = { showDiscount = false },
            title = { Text(tr("تخفيض"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("السعر الحالي") + ": " + (cur?.let { money(it) } ?: "—"))
                    OutlinedTextField(
                        value = discountPct, onValueChange = { discountPct = it },
                        label = { Text(tr("نسبة التخفيض %")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    Text(tr("السعر الجديد") + ": " + (newPrice?.let { money(it) } ?: "—"), fontWeight = FontWeight.Bold, color = EmeraldProfit)
                }
            },
            confirmButton = {
                TextButton(enabled = newPrice != null, onClick = {
                    newPrice?.let { np ->
                        price = fmtNum(np)
                        val c = cost.toDoubleOrNull()
                        margin = if (c != null) marginText(c, np) else ""
                        discountApplied = true
                        showDiscount = false
                    }
                }) { Text(tr("تطبيق")) }
            },
            dismissButton = { TextButton(onClick = { showDiscount = false }) { Text(tr("إلغاء")) } }
        )
    }

    if (showAddCategory) {
        AlertDialog(
            onDismissRequest = { showAddCategory = false; newCategory = "" },
            title = { Text(stringResource(R.string.stock_add_category_title)) },
            text = { OutlinedTextField(value = newCategory, onValueChange = { newCategory = it }, label = { Text(stringResource(R.string.stock_category_name)) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (newCategory.isNotBlank()) { onAddCategory(newCategory.trim()); category = newCategory.trim(); newCategory = ""; showAddCategory = false } }) { Text(stringResource(R.string.common_add)) } },
            dismissButton = { TextButton(onClick = { showAddCategory = false; newCategory = "" }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    if (showSkuScanner) {
        BarcodeScannerDialog(
            title = stringResource(R.string.stock_scan_title_product),
            onScanned = { code -> sku = code },
            onDismiss = { showSkuScanner = false }
        )
    }
}
