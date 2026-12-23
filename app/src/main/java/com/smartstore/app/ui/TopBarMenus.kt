package com.smartstore.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartstore.app.AppLanguage
import com.smartstore.app.R

/** زر الكرة الأرضية: قائمة منسدلة لاختيار اللغة */
@Composable
fun LanguageMenuButton() {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val current = AppLanguage.get(context)
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.Language, contentDescription = tr("اللغة"))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf("ar" to "العربية", "fr" to "Français", "en" to "English").forEach { (code, name) ->
                DropdownMenuItem(
                    text = { Text(if (code == current) "✓  $name" else name) },
                    onClick = {
                        expanded = false
                        if (code != current) {
                            AppLanguage.set(context, code)
                            (context as? Activity)?.recreate()
                        }
                    }
                )
            }
        }
    }
}

/** حول البرنامج */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "-"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        icon = { Icon(Icons.Filled.Info, null, tint = BluePrimary) },
        title = { Text(stringResource(R.string.about_title), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SmartStore", fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.about_version, version))
                Text(stringResource(R.string.about_developer))
            }
        }
    )
}

/** تواصل معنا: الهاتف والواتساب والإيميل */
@Composable
fun ContactDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val phone = "+213554554420"
    val email = "gacem.noureddine@gmail.com"
    fun open(uri: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        icon = { Icon(Icons.Filled.Send, null, tint = BluePrimary) },
        title = { Text(stringResource(R.string.about_contact), fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { open("tel:$phone") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Phone, null); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.about_phone, phone))
                }
                OutlinedButton(onClick = { open("https://wa.me/${phone.removePrefix("+")}") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(R.drawable.ic_whatsapp), null, tint = Color.Unspecified); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.about_whatsapp, phone))
                }
                OutlinedButton(onClick = { open("mailto:$email") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Email, null); Spacer(Modifier.width(8.dp))
                    Text(email, fontSize = 13.sp, softWrap = false)
                }
            }
        }
    )
}
