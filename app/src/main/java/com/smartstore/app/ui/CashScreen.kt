package com.smartstore.app.ui

import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.CashEntry
import com.smartstore.app.data.Customer
import com.smartstore.app.data.Supplier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CashScreen(
    entries: List<CashEntry>,
    suppliers: List<Supplier>,
    customers: List<Customer>,
    onSetOpening: (Double) -> Unit
) {
    Tr.sync(LocalContext.current)
    var showOpening by remember { mutableStateOf(false) }
    val balance = entries.sumOf { it.amount }
    val owedToSuppliers = suppliers.filter { it.debt > 0 }
    val owedByCustomers = customers.filter { it.debt > 0 }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("رصيد الصندوق"), fontWeight = FontWeight.Bold)
                    Text(money(balance), fontWeight = FontWeight.ExtraBold, color = if (balance >= 0) EmeraldProfit else RoseAlert)
                    Button(onClick = { showOpening = true }, shape = RoundedCornerShape(14.dp)) { Text(tr("تعيين الرصيد الافتتاحي")) }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("تنبيهات الديون"), fontWeight = FontWeight.Bold)
                    if (owedToSuppliers.isEmpty() && owedByCustomers.isEmpty()) Text(tr("لا توجد ديون مستحقة"))
                    owedToSuppliers.forEach { Text(tr("دين للمورد {0}: {1}", it.name, money(it.debt)) + dueSuffix(it.dueDate), color = RoseAlert) }
                    owedByCustomers.forEach { Text(tr("دين على الزبون {0}: {1}", it.name, money(it.debt)) + dueSuffix(it.dueDate), color = EmeraldProfit) }
                }
            }
        }
        item { Text(tr("حركات الصندوق"), fontWeight = FontWeight.Bold) }
        items(entries, key = { it.id }) { e ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(e.label, fontWeight = FontWeight.Bold)
                        Text(fmt.format(Date(e.date)))
                    }
                    Text(
                        (if (e.amount >= 0) "+" else "") + money(e.amount),
                        fontWeight = FontWeight.Bold,
                        color = if (e.amount >= 0) EmeraldProfit else RoseAlert
                    )
                }
            }
        }
    }

    if (showOpening) {
        OpeningBalanceDialog(onDismiss = { showOpening = false }) { amt ->
            onSetOpening(amt); showOpening = false
        }
    }
}

@Composable
private fun OpeningBalanceDialog(onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("الرصيد الافتتاحي")) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text(tr("المبلغ")) }, singleLine = true)
        },
        confirmButton = {
            TextButton(onClick = { text.replace(',', '.').toDoubleOrNull()?.let(onConfirm) }) { Text(tr("حفظ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } }
    )
}
