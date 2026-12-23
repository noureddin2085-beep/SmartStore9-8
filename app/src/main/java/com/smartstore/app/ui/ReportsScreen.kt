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


@Composable
fun ReportsScreen(
    products: List<Product>, sales: List<Sale>, purchases: List<Purchase>,
    expenses: List<Expense> = emptyList(),
    onAddExpense: (String, String, Double, String) -> Unit = { _, _, _, _ -> },
    historicalTotals: HistoricalTotals = HistoricalTotals(),
    supplierDebtTotal: Double = 0.0,
    customerDebtTotal: Double = 0.0,
    cashEntries: List<CashEntry> = emptyList(),
    onCloseDay: (Double, Double) -> Unit = { _, _ -> }
) {
    data class RowStat(val name: String, val qty: Int, val revenue: Double, val cost: Double) {
        val profit get() = revenue - cost
        val margin get() = if (revenue == 0.0) 0.0 else profit / revenue * 100
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var period by rememberSaveable { mutableStateOf("كل الفترة") }
    var rangeStart by rememberSaveable { mutableStateOf(0L) }
    var rangeEnd by rememberSaveable { mutableStateOf(Long.MAX_VALUE) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var expenseTitle by rememberSaveable { mutableStateOf("") }
    var expenseCategory by rememberSaveable { mutableStateOf("عام") }
    var expenseAmount by rememberSaveable { mutableStateOf("") }
    var expenseNote by rememberSaveable { mutableStateOf("") }
    var showCloseDayDialog by remember { mutableStateOf(false) }
    var countedCashText by rememberSaveable { mutableStateOf("") }

    fun setQuickPeriod(value: String) {
        val cal = Calendar.getInstance()
        when (value) {
            "يومي" -> { cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0) }
            "شهري" -> { cal.set(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0) }
            "سنوي" -> { cal.set(Calendar.MONTH, Calendar.JANUARY); cal.set(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0) }
        }
        period = value
        rangeStart = cal.timeInMillis
        rangeEnd = System.currentTimeMillis()
    }

    val filteredSales = sales.filter { it.date in rangeStart..rangeEnd }
    val filteredExpenses = expenses.filter { it.date in rangeStart..rangeEnd }
    val filteredPurchases = purchases.filter { it.date in rangeStart..rangeEnd }
    val totalPurchases = filteredPurchases.sumOf { it.amount }
    val inventoryValue = products.sumOf { it.qty * it.cost }
    val totalRev = filteredSales.sumOf { it.amount }
    val grossProfit = filteredSales.sumOf { it.amount - it.qty * it.unitCost }
    val totalExpenses = filteredExpenses.sumOf { it.amount }
    val totalProfit = grossProfit - totalExpenses
    val avgOrder = if (filteredSales.isEmpty()) 0.0 else totalRev / filteredSales.size

    val rows = filteredSales.groupBy { it.productName }.map { (name, list) ->
        RowStat(name, list.sumOf { it.qty }, list.sumOf { it.amount }, list.sumOf { it.qty * it.unitCost })
    }.sortedByDescending { it.profit }

    val maxProfit = rows.maxOfOrNull { it.profit.coerceAtLeast(1.0) } ?: 1.0

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rep_period_title), fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    listOf("كل الفترة", "يومي", "شهري", "سنوي").forEach { option ->
                        FilterChip(selected = period == option, onClick = {
                            if (option == "كل الفترة") { period = option; rangeStart = 0L; rangeEnd = Long.MAX_VALUE }
                            else setQuickPeriod(option)
                        }, label = { Text(when (option) { "كل الفترة" -> stringResource(R.string.rep_period_all); "يومي" -> stringResource(R.string.rep_period_day); "شهري" -> stringResource(R.string.rep_period_month); else -> stringResource(R.string.rep_period_year) }) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = if (rangeStart == 0L) System.currentTimeMillis() else rangeStart }
                        DatePickerDialog(context, { _, y, m, d ->
                            val picked = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                            rangeStart = picked.timeInMillis; period = "مخصص"
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.rep_from_fmt, if (rangeStart == 0L) stringResource(R.string.rep_beginning) else SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(rangeStart)))) }
                    OutlinedButton(onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = if (rangeEnd == Long.MAX_VALUE) System.currentTimeMillis() else rangeEnd }
                        DatePickerDialog(context, { _, y, m, d ->
                            val picked = Calendar.getInstance().apply { set(y, m, d, 23, 59, 59); set(Calendar.MILLISECOND, 999) }
                            rangeEnd = picked.timeInMillis; period = "مخصص"
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                    }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.rep_to_fmt, if (rangeEnd == Long.MAX_VALUE) stringResource(R.string.rep_today) else SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(rangeEnd)))) }
                }
                Button(onClick = { showExpenseDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.rep_new_expense))
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.rep_historical_title), fontWeight = FontWeight.ExtraBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(stringResource(R.string.dash_total_sales), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(historicalTotals.salesRevenue), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(stringResource(R.string.dash_total_purchases), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(historicalTotals.purchaseTotal), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(stringResource(R.string.rep_total_expenses), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(historicalTotals.expenseTotal), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(tr("إجمالي ديون الموردين"), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(supplierDebtTotal), fontWeight = FontWeight.Bold, color = if (supplierDebtTotal > 0) RoseAlert else EmeraldProfit)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(tr("إجمالي ديون الزبائن"), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(customerDebtTotal), fontWeight = FontWeight.Bold, color = if (customerDebtTotal > 0) EmeraldProfit else RoseAlert)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(stringResource(R.string.rep_historical_profit), modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(historicalTotals.netProfit), fontWeight = FontWeight.ExtraBold, color = if (historicalTotals.netProfit >= 0) EmeraldProfit else RoseAlert)
                    }
                }
            }
        }
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .background(Brush.linearGradient(listOf(NavyHeroStart, NavyHeroEnd)))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.rep_perf_summary), color = CyanAccent, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.dash_net_profit), color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                                FitValueText(money(totalProfit), color = if (totalProfit >= 0) Color(0xFF34D399) else RoseAlert, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.rep_expenses), color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                                FitValueText(money(totalExpenses), color = Color(0xFFFBBF24), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.rep_avg_invoice), color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall)
                                FitValueText(money(avgOrder), color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold))
                            }
                        }
                    }
                }
            }
        }

        item {
            val todayStart = remember {
                Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            val todaySales = sales.filter { it.date >= todayStart }
            val todayExpenses = expenses.filter { it.date >= todayStart }
            val expectedCash = cashEntries.filter { it.date >= todayStart }.sumOf { it.amount }
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.PointOfSale, null, tint = EmeraldProfit)
                        Text(tr("تقفيل اليوم"), fontWeight = FontWeight.ExtraBold)
                    }
                    SummaryLine(tr("مبيعات اليوم ({0} عملية)", todaySales.size), money(todaySales.sumOf { it.amount }), EmeraldProfit)
                    SummaryLine(tr("مصاريف اليوم"), money(todayExpenses.sumOf { it.amount }), RoseAlert)
                    SummaryLine(tr("النقد المتوقع في الصندوق"), money(expectedCash), BluePrimary)
                    OutlinedButton(
                        onClick = { countedCashText = ""; showCloseDayDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, null); Spacer(Modifier.width(8.dp)); Text(tr("إجراء تقفيل اليوم"))
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.rep_stock_purchases), fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.rep_purchases_period))
                        Text(money(totalPurchases), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.rep_stock_now))
                        Text(money(inventoryValue), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.rep_expenses_title, filteredExpenses.size)) }
        if (filteredExpenses.isEmpty()) item { EmptyCard(stringResource(R.string.rep_no_expenses)) }
        items(filteredExpenses, key = { "expense-${it.id}" }) { expense ->
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(expense.title, fontWeight = FontWeight.Bold)
                        Text("${expense.category} • ${dateText(expense.date)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(expense.amount), fontWeight = FontWeight.ExtraBold, color = RoseAlert)
                }
            }
        }

        item { SectionTitle(stringResource(R.string.rep_profit_by_product)) }
        if (rows.isEmpty()) item { EmptyCard(stringResource(R.string.rep_no_analytics)) }
        items(rows) { r ->
            val progress = (r.profit / maxProfit).toFloat().coerceIn(0.05f, 1f)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r.name, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${money(r.profit)} (${money(r.margin)}%)",
                            fontWeight = FontWeight.ExtraBold,
                            color = if (r.profit >= 0) EmeraldProfit else RoseAlert
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (r.profit >= 0) EmeraldProfit else RoseAlert,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = stringResource(R.string.rep_row_fmt, r.qty, money(r.revenue), money(r.cost)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showCloseDayDialog) {
        val todayStart = remember {
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
        val expected = cashEntries.filter { it.date >= todayStart }.sumOf { it.amount }
        val counted = countedCashText.toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { showCloseDayDialog = false },
            title = { Text(tr("تقفيل اليوم")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("النقد المتوقع: {0}", money(expected)), fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = countedCashText,
                        onValueChange = { countedCashText = it },
                        label = { Text(tr("النقد المعدود فعلياً")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (counted != null) {
                        val diff = counted - expected
                        Text(
                            tr("الفرق: {0}", money(diff)),
                            color = if (diff == 0.0) EmeraldProfit else if (diff > 0) EmeraldProfit else RoseAlert,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        tr("يُسجَّل الفرق في الصندوق فقط. لا يُغلق أي بيانات أخرى."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = counted != null,
                    onClick = {
                        onCloseDay(expected, counted ?: expected)
                        showCloseDayDialog = false
                    }
                ) { Text(tr("تأكيد التقفيل")) }
            },
            dismissButton = { TextButton(onClick = { showCloseDayDialog = false }) { Text(tr("إلغاء")) } }
        )
    }

    if (showExpenseDialog) {
        AlertDialog(
            onDismissRequest = { showExpenseDialog = false },
            title = { Text(stringResource(R.string.rep_expense_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = expenseTitle, onValueChange = { expenseTitle = it }, label = { Text(stringResource(R.string.rep_expense_desc)) }, singleLine = true)
                    OutlinedTextField(value = expenseCategory, onValueChange = { expenseCategory = it }, label = { Text(stringResource(R.string.common_category)) }, singleLine = true)
                    OutlinedTextField(value = expenseAmount, onValueChange = { expenseAmount = it }, label = { Text(stringResource(R.string.rep_amount)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = expenseNote, onValueChange = { expenseNote = it }, label = { Text(stringResource(R.string.rep_note)) }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = {
                val amount = expenseAmount.toDoubleOrNull()
                if (expenseTitle.isNotBlank() && amount != null && amount > 0) {
                    onAddExpense(expenseTitle, expenseCategory, amount, expenseNote)
                    expenseTitle = ""; expenseCategory = "عام"; expenseAmount = ""; expenseNote = ""; showExpenseDialog = false
                }
            }) { Text(stringResource(R.string.rep_save_expense)) } },
            dismissButton = { TextButton(onClick = { showExpenseDialog = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

/* ================= النسخ الاحتياطي ================= */
