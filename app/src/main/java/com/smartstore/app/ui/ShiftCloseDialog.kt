package com.smartstore.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.CashEntry
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ShiftCloseDialog(
    sales: List<Sale>,
    purchases: List<Purchase>,
    expenses: List<Expense>,
    cashEntries: List<CashEntry>,
    onCloseShift: (expected: Double, counted: Double) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val profile = remember { StoreProfilePrefs.load(context) }
    val sc = LocalSmartStoreColors.current

    val startOfDay = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val todaySales = remember(sales, startOfDay) { sales.filter { it.date >= startOfDay } }
    val todaySalesTotal = todaySales.sumOf { it.amount }
    val todayPurchTotal = remember(purchases, startOfDay) { purchases.filter { it.date >= startOfDay }.sumOf { it.amount } }
    val todayExpTotal = remember(expenses, startOfDay) { expenses.filter { it.date >= startOfDay }.sumOf { it.amount } }
    // Cash entries are stored already signed (sales +, purchases/expenses -, DAY_CLOSE = counted - expected),
    // so the balance is a plain sum. Re-applying a sign per type double-counted purchases and expenses.
    val todayCashNet = remember(cashEntries, startOfDay) {
        cashEntries.filter { it.date >= startOfDay }.sumOf { it.amount }
    }
    val expectedCash = remember(cashEntries) {
        cashEntries.sumOf { it.amount }
    }

    val startOpen = remember(cashEntries, startOfDay) {
        cashEntries.filter { it.type.equals("DAY_OPEN", ignoreCase = true) && it.date >= startOfDay }
            .maxByOrNull { it.date }
    }
    val startCounted = remember(cashEntries, startOpen) {
        startOpen?.let { open -> cashEntries.filter { it.date <= open.date }.sumOf { it.amount } }
    }
    val startDiff = startOpen?.amount

    // A DAY_CLOSE entry today means the shift was already closed; a second close is blocked.
    val alreadyClosed = remember(cashEntries, startOfDay) {
        cashEntries.any { it.type.equals("DAY_CLOSE", ignoreCase = true) && it.date >= startOfDay }
    }
    var actualText by remember { mutableStateOf("") }
    val actualCash = actualText.replace(",", ".").toDoubleOrNull()
    val diff = actualCash?.let { it - expectedCash }

    val dateLabel = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date()) }

    fun buildReportText(): String {
        val sb = StringBuilder()
        sb.appendLine(profile.storeName)
        sb.appendLine("${tr("إغلاق الدوام (Z-Report)")} - $dateLabel")
        sb.appendLine("------------------------------")
        if (startCounted != null && startDiff != null) {
            sb.appendLine("${tr("النقد المعدود عند بداية الدوام")}: ${formatMoneyWithProfile(startCounted, profile)}")
            sb.appendLine("${tr("فرق بداية الدوام")}: ${formatMoneyWithProfile(startDiff, profile)}")
        }
        sb.appendLine("${tr("مبيعات اليوم")} (${todaySales.size}): ${formatMoneyWithProfile(todaySalesTotal, profile)}")
        sb.appendLine("${tr("مشتريات اليوم")}: ${formatMoneyWithProfile(todayPurchTotal, profile)}")
        sb.appendLine("${tr("مصاريف اليوم")}: ${formatMoneyWithProfile(todayExpTotal, profile)}")
        sb.appendLine("${tr("صافي حركة الصندوق اليوم")}: ${formatMoneyWithProfile(todayCashNet, profile)}")
        sb.appendLine("${tr("الرصيد المتوقع في الصندوق")}: ${formatMoneyWithProfile(expectedCash, profile)}")
        if (actualCash != null && diff != null) {
            sb.appendLine("${tr("النقد الفعلي في الدرج")}: ${formatMoneyWithProfile(actualCash, profile)}")
            sb.appendLine("${tr("الفرق (فائض / عجز)")}: ${formatMoneyWithProfile(diff, profile)}")
        }
        return sb.toString()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Assessment, null, tint = BluePrimary) },
        title = { Text(tr("إغلاق الدوام (Z-Report)"), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (startCounted != null && startDiff != null) {
                    SummaryLine(tr("النقد المعدود عند بداية الدوام"), formatMoneyWithProfile(startCounted, profile), BluePrimary)
                    SummaryLine(tr("فرق بداية الدوام"), formatMoneyWithProfile(startDiff, profile), if (startDiff >= 0) sc.successFg else sc.dangerFg)
                }
                SummaryLine("${tr("مبيعات اليوم")} (${todaySales.size})", formatMoneyWithProfile(todaySalesTotal, profile), sc.successFg)
                SummaryLine(tr("مشتريات اليوم"), formatMoneyWithProfile(todayPurchTotal, profile), AmberWarn)
                SummaryLine(tr("مصاريف اليوم"), formatMoneyWithProfile(todayExpTotal, profile), sc.dangerFg)
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SummaryLine(tr("الرصيد المتوقع في الصندوق"), formatMoneyWithProfile(expectedCash, profile), BluePrimary)
                OutlinedTextField(
                    value = actualText,
                    onValueChange = { actualText = it },
                    label = { Text(tr("النقد الفعلي في الدرج")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (alreadyClosed) {
                    Text(tr("تم إغلاق الدوام اليوم"), color = sc.successFg, fontWeight = FontWeight.Bold)
                }
                if (diff != null) {
                    val diffColor = when {
                        diff > 0.005 -> sc.successFg
                        diff < -0.005 -> sc.dangerFg
                        else -> BluePrimary
                    }
                    SummaryLine(tr("الفرق (فائض / عجز)"), formatMoneyWithProfile(diff, profile), diffColor)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = actualCash != null && !alreadyClosed,
                onClick = { actualCash?.let { onCloseShift(expectedCash, it) } },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.Assessment, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("إغلاق الدوام"))
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, buildReportText())
                    }
                    runCatching { context.startActivity(Intent.createChooser(sendIntent, tr("مشاركة التقرير"))) }
                }) {
                    Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("مشاركة"))
                }
                TextButton(onClick = onDismiss) { Text(tr("رجوع")) }
            }
        }
    )
}
