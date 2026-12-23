package com.smartstore.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun StoreSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val initial = remember { StoreProfilePrefs.load(context) }
    var storeName by remember { mutableStateOf(initial.storeName) }
    var phone by remember { mutableStateOf(initial.phone) }
    var address by remember { mutableStateOf(initial.address) }
    var currency by remember { mutableStateOf(initial.currency) }
    var showCurrency by remember { mutableStateOf(initial.showCurrency) }
    var tvaEnabled by remember { mutableStateOf(initial.tvaEnabled) }
    var tvaText by remember { mutableStateOf(if (initial.tvaPercent % 1.0 == 0.0) initial.tvaPercent.toInt().toString() else initial.tvaPercent.toString()) }

    val quickCurrencies = listOf("د.ج", "DZD", "€", "$", "MAD", "TND", "SAR")

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Storefront, null, tint = BluePrimary) },
        title = { Text(tr("إعدادات المتجر والعملة"), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text(tr("اسم المتجر")) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(tr("هاتف المتجر")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(tr("عنوان المتجر")) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it },
                    label = { Text(tr("رمز العملة")) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickCurrencies.forEach { c ->
                        FilterChip(
                            selected = currency == c,
                            onClick = { currency = c },
                            label = { Text(c) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("إظهار رمز العملة في الإيصالات"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = showCurrency, onCheckedChange = { showCurrency = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr("تفعيل الضريبة (TVA)"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = tvaEnabled, onCheckedChange = { tvaEnabled = it })
                }
                if (tvaEnabled) {
                    OutlinedTextField(
                        value = tvaText,
                        onValueChange = { tvaText = it.replace(",", ".") },
                        label = { Text(tr("نسبة الضريبة %")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tva = tvaText.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 19.0
                    StoreProfilePrefs.save(
                        context,
                        StoreProfile(
                            storeName = storeName,
                            phone = phone,
                            address = address,
                            currency = currency,
                            showCurrency = showCurrency,
                            tvaEnabled = tvaEnabled,
                            tvaPercent = tva
                        )
                    )
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(tr("حفظ"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء")) }
        }
    )
}
