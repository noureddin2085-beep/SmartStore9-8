package com.smartstore.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.CashEntry

/** بداية الدوام: يعدّ المستخدم النقد في الصندوق، فيُسجَّل الفرق بين المتوقع والمعدود. */
@Composable
fun ShiftStartDialog(
    cashEntries: List<CashEntry>,
    onConfirm: (expected: Double, counted: Double) -> Unit,
    onDismiss: () -> Unit
) {
    // Entries are stored already signed, so the balance is a plain sum (same as ShiftCloseDialog).
    val expected = remember(cashEntries) { cashEntries.sumOf { it.amount } }
    var countedText by remember { mutableStateOf("") }
    val counted = countedText.replace(",", ".").toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("بداية الدوام"), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("الرصيد المتوقع في الصندوق: {0}", money(expected)))
                OutlinedTextField(
                    value = countedText,
                    onValueChange = { countedText = it },
                    label = { Text(tr("النقد المعدود عند البداية")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                counted?.let {
                    Text(tr("الفرق: {0}", money(it - expected)), fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = counted != null, onClick = { onConfirm(expected, counted!!) }) {
                Text(tr("تسجيل البداية"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } }
    )
}
