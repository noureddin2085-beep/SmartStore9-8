package com.smartstore.app.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.smartstore.app.data.Customer

@Composable
fun CustomersScreen(
    customers: List<Customer>,
    onAdd: (String, String, String, String, String) -> Unit,
    onUpdate: (Long, String, String, String, String, String, String) -> Unit,
    onDebt: (Long, Double, Boolean) -> Unit
) {
    Tr.sync(LocalContext.current)
    var showNew by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Customer?>(null) }
    var debtTarget by remember { mutableStateOf<Customer?>(null) }
    var debtIsPayment by remember { mutableStateOf(true) }
    var search by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val shown = customers.filter { it.name.contains(search.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                label = { Text(tr("بحث")) }, singleLine = true, modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { showNew = true }, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(4.dp))
                Text(tr("زبون"))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) Text(tr("لا يوجد زبائن بعد"))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.id }) { s ->
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(s.name, fontWeight = FontWeight.ExtraBold)
                        if (s.phone.isNotBlank()) Text(tr("الهاتف: {0}", s.phone))
                        if (s.address.isNotBlank()) Text(tr("العنوان: {0}", s.address))
                        if (s.taxId.isNotBlank()) Text(tr("السجل التجاري / NIF: {0}", s.taxId))
                        if (s.notes.isNotBlank()) Text(tr("ملاحظات: {0}", s.notes))
                        Text(
                            tr("الدين المستحق: {0}", money(s.debt)),
                            fontWeight = FontWeight.Bold,
                            color = if (s.debt > 0) RoseAlert else EmeraldProfit
                        )
                        if (s.debt > 0 && s.dueDate > 0) {
                            val overdue = s.dueDate < System.currentTimeMillis()
                            Text(
                                (if (overdue) tr("متأخر: ") else "") + dueSuffix(s.dueDate).removePrefix(" — "),
                                color = if (overdue) RoseAlert else androidx.compose.ui.graphics.Color.Unspecified,
                                fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                        Row {
                            TextButton(onClick = { editing = s }) { Text(tr("تعديل")) }
                            TextButton(onClick = { debtTarget = s; debtIsPayment = false }) { Text(tr("إضافة دين")) }
                            TextButton(onClick = { debtTarget = s; debtIsPayment = true }) { Text(tr("تسديد")) }
                            if (s.phone.isNotBlank() && s.debt > 0) TextButton(onClick = { sendWhatsAppReminder(context, s.phone, s.name, s.debt) }) { Text(tr("واتساب")) }
                        }
                    }
                }
            }
        }
    }

    if (showNew) {
        CustomerFormDialog(initial = null, onDismiss = { showNew = false }) { n, p, a, t, no, _ ->
            onAdd(n, p, a, t, no); showNew = false
        }
    }
    editing?.let { s ->
        CustomerFormDialog(initial = s, onDismiss = { editing = null }) { n, p, a, t, no, due ->
            onUpdate(s.id, n, p, a, t, no, due); editing = null
        }
    }
    debtTarget?.let { s ->
        CustomerDebtDialog(
            supplierName = s.name,
            isPayment = debtIsPayment,
            onDismiss = { debtTarget = null },
            onConfirm = { amt -> onDebt(s.id, amt, debtIsPayment); debtTarget = null }
        )
    }
}

@Composable
fun CustomerFormDialog(
    initial: Customer?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(initial?.phone ?: "") }
    var address by rememberSaveable { mutableStateOf(initial?.address ?: "") }
    var taxId by rememberSaveable { mutableStateOf(initial?.taxId ?: "") }
    var notes by rememberSaveable { mutableStateOf(initial?.notes ?: "") }
    var due by rememberSaveable { mutableStateOf(dueText(initial?.dueDate ?: 0L)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("زبون جديد") else tr("تعديل الزبون")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("الاسم *")) }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(tr("الهاتف")) }, singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(tr("العنوان")) }, singleLine = true)
                OutlinedTextField(value = taxId, onValueChange = { taxId = it }, label = { Text(tr("رقم السجل التجاري / NIF")) }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(tr("ملاحظات")) })
                OutlinedTextField(value = due, onValueChange = { due = it }, label = { Text(tr("تاريخ الاستحقاق (2026-12-31) اختياري")) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, phone, address, taxId, notes, due) }) { Text(tr("حفظ")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } }
    )
}

@Composable
private fun CustomerDebtDialog(
    supplierName: String,
    isPayment: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amountText by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPayment) tr("تسديد دفعة لـ {0}", supplierName) else tr("إضافة دين لـ {0}", supplierName)) },
        text = {
            OutlinedTextField(
                value = amountText, onValueChange = { amountText = it },
                label = { Text(tr("المبلغ")) }, singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = {
                amountText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }?.let(onConfirm)
            }) { Text(tr("تأكيد")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } }
    )
}
