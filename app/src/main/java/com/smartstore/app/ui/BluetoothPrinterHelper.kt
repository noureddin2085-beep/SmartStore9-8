package com.smartstore.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.smartstore.app.data.Sale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * مساعد الطباعة الحرارية المباشرة عبر Bluetooth (ESC/POS 58mm/80mm).
 * يستخدم واجهات Android القياسية دون أي مكتبات خارجية إضافية.
 */
object BluetoothPrinterHelper {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasConnectPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else true

    @SuppressLint("MissingPermission")
    fun getAdapter(context: Context): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
    }

    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<BluetoothDevice> {
        if (!hasConnectPermission(context)) return emptyList()
        val adapter = getAdapter(context) ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return runCatching { adapter.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())
    }

    private fun buildEscPosBytes(receiptText: String): ByteArray {
        val out = ByteArrayOutputStream()
        // Initialize printer: ESC @
        out.write(byteArrayOf(0x1B, 0x40))
        // Default left align: ESC a 0
        out.write(byteArrayOf(0x1B, 0x61, 0x00))
        // Receipt content (UTF-8)
        out.write(receiptText.toByteArray(Charsets.UTF_8))
        // Feed 4 lines: ESC d 4
        out.write(byteArrayOf(0x0A, 0x1B, 0x64, 0x04))
        // Partial cut (ignored gracefully by printers without cutter): GS V 66 0
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
        return out.toByteArray()
    }

    @SuppressLint("MissingPermission")
    suspend fun printText(context: Context, device: BluetoothDevice, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!hasConnectPermission(context)) {
                    error(tr("يرجى منح صلاحية البلوتوث من إعدادات التطبيق"))
                }
                getAdapter(context)?.cancelDiscovery()
                val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.use { s ->
                    s.connect()
                    val os = s.outputStream
                    os.write(buildEscPosBytes(text))
                    os.flush()
                }
            }
        }
}

@SuppressLint("MissingPermission")
@Composable
fun BluetoothPrintDialog(
    sales: List<Sale>,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasPerm = remember { BluetoothPrinterHelper.hasConnectPermission(ctx) }
    val adapter = remember { BluetoothPrinterHelper.getAdapter(ctx) }
    val btEnabled = remember { runCatching { adapter?.isEnabled == true }.getOrDefault(false) }
    val devices = remember(hasPerm, btEnabled) { BluetoothPrinterHelper.pairedDevices(ctx) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var printing by remember { mutableStateOf(false) }
    var widthChars by remember { mutableStateOf(32) }

    AlertDialog(
        onDismissRequest = { if (!printing) onDismiss() },
        icon = { Icon(Icons.Filled.Print, null, tint = BluePrimary) },
        title = { Text(tr("طباعة إيصال حراري"), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = widthChars == 32,
                        onClick = { widthChars = 32 },
                        label = { Text("58mm") }
                    )
                    FilterChip(
                        selected = widthChars == 48,
                        onClick = { widthChars = 48 },
                        label = { Text("80mm") }
                    )
                }

                when {
                    !hasPerm -> {
                        Text(
                            tr("يرجى منح صلاحية البلوتوث من إعدادات التطبيق"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    !btEnabled -> {
                        Text(
                            tr("البلوتوث متوقف حالياً. فعّل البلوتوث ثم أعد المحاولة."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    devices.isEmpty() -> {
                        Text(
                            tr("لا توجد طابعات بلوتوث مقترنة. قم بإقران الطابعة من إعدادات الهاتف أولاً."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            tr("اختر طابعة بلوتوث مقترنة:"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(devices) { device ->
                                val dName = runCatching { device.name }.getOrNull().orEmpty().ifBlank { device.address }
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !printing) {
                                            printing = true
                                            statusMsg = tr("جاري الاتصال والطباعة...")
                                            scope.launch {
                                                val receipt = ThermalReceiptHelper.buildInvoiceText(ctx, sales, widthChars)
                                                val res = BluetoothPrinterHelper.printText(ctx, device, receipt)
                                                printing = false
                                                statusMsg = if (res.isSuccess) tr("تم إرسال الإيصال للطابعة بنجاح")
                                                else tr("تعذر الاتصال بالطابعة: {0}", res.exceptionOrNull()?.message ?: "")
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Filled.Bluetooth, null, tint = BluePrimary)
                                        Column {
                                            Text(dName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                            Text(device.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (printing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                statusMsg?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = BluePrimary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    ThermalReceiptHelper.shareReceiptText(ctx, sales, widthChars)
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.Share, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("مشاركة كنص"))
            }
        },
        dismissButton = {
            TextButton(enabled = !printing, onClick = onDismiss) { Text(tr("إغلاق")) }
        }
    )
}
