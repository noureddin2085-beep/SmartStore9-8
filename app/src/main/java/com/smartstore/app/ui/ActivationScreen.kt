package com.smartstore.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.smartstore.app.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smartstore.app.license.LicenseManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ACTIVATION_CONTACT_EMAIL = "gacem.noureddine@gmail.com"

@Composable
fun ActivationGate(
    onActivatedOrTrial: @Composable () -> Unit
) {
    val context = LocalContext.current
    var status by remember { mutableStateOf(LicenseManager.status(context)) }

    if (status.blocked) {
        ActivationScreen(
            status = status,
            forced = true,
            onActivated = { status = LicenseManager.status(context) },
            onDismiss = null
        )
    } else {
        onActivatedOrTrial()
    }
}

@Composable
fun ActivationScreen(
    status: LicenseManager.Status,
    forced: Boolean = true,
    onActivated: () -> Unit,
    onDismiss: (() -> Unit)? = null
) {
    val appCtx = LocalContext.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFF4F7FC), Color(0xFFE8EEF8))
                )
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(17.dp)
        ) {
            if (!forced && onDismiss != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.act_close_cd))
                    }
                }
            }
            Text(
                text = if (forced)
                    stringResource(R.string.act_expired)
                else
                    stringResource(R.string.act_intro),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF172B4D),
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .size(104.dp)
                    .background(Color(0xFFE0EAFB), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = stringResource(R.string.act_lock_cd),
                    tint = Color(0xFF2456A6),
                    modifier = Modifier.size(58.dp)
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text(stringResource(R.string.act_code_label)) },
                        placeholder = { Text("XXXX-XXXX-XXXX") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )

                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    }
                    info?.let {
                        Text(it, color = Color(0xFF16834A), textAlign = TextAlign.Center)
                    }

                    Button(
                        onClick = {
                            error = null
                            info = null
                            if (key.isBlank()) {
                                error = appCtx.getString(R.string.act_err_empty)
                                return@Button
                            }
                            loading = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    if (key.contains('.')) LicenseManager.activateOffline(context, key)
                                    else LicenseManager.activateOnline(context, key, ACTIVATION_CONTACT_EMAIL)
                                }
                                loading = false
                                result.fold(
                                    onSuccess = {
                                        info = appCtx.getString(R.string.act_success)
                                        onActivated()
                                    },
                                    onFailure = { e ->
                                        error = e.message ?: appCtx.getString(R.string.act_fail)
                                    }
                                )
                            }
                        },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.Verified, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.act_button), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // معرف الجهاز ضروري حتى يتمكن المسؤول من إنشاء كود صالح لهذا الهاتف.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFDFEFF))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.act_device_id_label), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                        Text(status.deviceId, fontWeight = FontWeight.SemiBold, color = Color(0xFF263B5A))
                    }
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Device ID", status.deviceId))
                        info = appCtx.getString(R.string.act_copied)
                    }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.act_copy_cd))
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(stringResource(R.string.act_contact_title), fontWeight = FontWeight.Bold, color = Color(0xFF172B4D))
                Text(stringResource(R.string.act_phone), color = Color(0xFF344563), textAlign = TextAlign.Center)
                Text(stringResource(R.string.act_whatsapp), color = Color(0xFF16834A), textAlign = TextAlign.Center)
                Text("Email: $ACTIVATION_CONTACT_EMAIL", color = Color(0xFF2456A6), textAlign = TextAlign.Center)
            }
        }
    }
}

/** شريط التجربة — اضغط عليه لفتح شاشة التفعيل */
@Composable
fun TrialBanner(daysLeft: Int, onActivateClick: () -> Unit, modifier: Modifier = Modifier) {
    if (daysLeft < 0) return
    Surface(
        color = AmberWarn.copy(alpha = 0.15f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth().clickable(onClick = onActivateClick)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (daysLeft <= 3)
                    stringResource(R.string.act_days_left_bar, daysLeft.toString())
                else
                    stringResource(R.string.act_trial_bar, daysLeft.toString()),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(stringResource(R.string.act_activate_short), color = BluePrimary, fontWeight = FontWeight.Bold)
        }
    }
}
