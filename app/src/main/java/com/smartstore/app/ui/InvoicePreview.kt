package com.smartstore.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.InvoiceLine

/** معاينة الفاتورة قبل الطباعة */
@Composable
fun InvoicePreviewDialog(
    lines: List<InvoiceLine>,
    customerName: String,
    invoice: Pair<Long, Long>?,
    onPrintA4: () -> Unit,
    onPrintThermal: () -> Unit,
    onDismiss: () -> Unit
) {
    val L = invLabels(LocalContext.current)
    val total = lines.sumOf { it.qty * it.unitPrice }
    val ht = InvoicePrinter.htOf(total)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (invoice != null) L.invoice + " " + InvoicePrinter.invoiceLabel(invoice.first, invoice.second) else "SmartStore")
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(L.customer + ": " + customerName.ifBlank { L.cash }, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                lines.forEach { l ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${l.productName} × ${l.qty}")
                        Text(money(l.qty * l.unitPrice))
                    }
                }
                HorizontalDivider()
                if (invoice != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(L.ht, modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(ht))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FitText(L.tva, modifier = Modifier.weight(1f)); Text(softWrap = false, maxLines = 1, text = money(total - ht))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (invoice != null) L.ttc else L.plainTotal, fontWeight = FontWeight.Bold)
                    Text(money(total), fontWeight = FontWeight.ExtraBold)
                }
            }
        },
        confirmButton = { TextButton(onClick = onPrintA4) { Text("طباعة A4") } },
        dismissButton = {
            Row {
                TextButton(onClick = onPrintThermal) { Text("إيصال 80mm") }
                TextButton(onClick = onDismiss) { Text("إغلاق") }
            }
        }
    )
}
