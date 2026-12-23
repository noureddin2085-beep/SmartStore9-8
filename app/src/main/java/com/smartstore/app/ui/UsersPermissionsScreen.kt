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
fun UsersPermissionsScreen(
    users: List<UserAccount>,
    currentUser: UserAccount,
    onSaveUser: (UserAccount) -> Unit,
    onDeleteUser: (UserAccount) -> Unit,
    onSwitchUser: (UserAccount) -> Unit
) {
    var editingUser by remember { mutableStateOf<UserAccount?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var userToDelete by remember { mutableStateOf<UserAccount?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .background(Brush.linearGradient(listOf(NavyHeroStart, NavyHeroEnd)))
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.users_title), color = CyanAccent, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.users_desc),
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        items(users, key = { it.id }) { u ->
            val enabledCount = listOf(
                u.canAccessDashboard, u.canAccessStock, u.canEditStock,
                u.canAccessSales, u.canCancelSale, u.canAccessPurchases,
                u.canCancelPurchase, u.canAccessReports, u.canAccessBackup,
                u.canManageUsers, u.canUseBarcode
            ).count { it }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(u.username, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleSmall)
                                if (u.id == currentUser.id) {
                                    Surface(color = EmeraldProfit.copy(alpha = 0.16f), shape = CircleShape) {
                                        Text(stringResource(R.string.users_current), color = EmeraldProfit, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.users_role_pin_fmt, AppStrings.s(u.role.labelRes), "••••", enabledCount.toString()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            if (u.id != currentUser.id) {
                                IconButton(onClick = { onSwitchUser(u) }) {
                                    Icon(Icons.Filled.Login, stringResource(R.string.users_switch_cd), tint = BluePrimary)
                                }
                            }
                            IconButton(onClick = { editingUser = u; showEditDialog = true }) {
                                Icon(Icons.Filled.Tune, stringResource(R.string.users_edit_perm_cd), tint = CyanAccent)
                            }
                            if (users.size > 1) {
                                IconButton(onClick = { userToDelete = u }) {
                                    Icon(Icons.Filled.Delete, stringResource(R.string.users_delete_cd), tint = RoseAlert)
                                }
                            }
                        }
                    }

                    // Quick permission badges
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (u.canAccessSales) PermBadge(stringResource(R.string.perm_sales), EmeraldProfit)
                        if (u.canCancelSale) PermBadge(stringResource(R.string.perm_cancel_sale), AmberWarn)
                        if (u.canAccessStock) PermBadge(stringResource(R.string.perm_stock), BluePrimary)
                        if (u.canEditStock) PermBadge(stringResource(R.string.perm_edit_stock), Color(0xFF0891B2))
                        if (u.canAccessPurchases) PermBadge(stringResource(R.string.perm_purchases), AmberWarn)
                        if (u.canCancelPurchase) PermBadge(stringResource(R.string.perm_cancel_purchase), RoseAlert)
                        if (u.canAccessReports) PermBadge(stringResource(R.string.perm_reports), EmeraldProfit)
                        if (u.canAccessBackup) PermBadge(stringResource(R.string.perm_backup), BluePrimary)
                        if (u.canUseBarcode) PermBadge(stringResource(R.string.perm_barcode), CyanAccent)
                        if (u.canManageUsers) PermBadge(stringResource(R.string.perm_manage_users), RoseAlert)
                    }
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        ExtendedFloatingActionButton(
            onClick = {
                editingUser = UserAccount.defaultsFor(UserRole.SELLER, "", "123456")
                showEditDialog = true
            },
            icon = { Icon(Icons.Filled.PersonAdd, null) },
            text = { Text(stringResource(R.string.users_new)) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        )
    }

    if (showEditDialog && editingUser != null) {
        EditUserPermissionsDialog(
            initial = editingUser!!,
            onDismiss = { showEditDialog = false; editingUser = null },
            onSave = { updated ->
                onSaveUser(updated)
                showEditDialog = false
                editingUser = null
            }
        )
    }

    userToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { userToDelete = null },
            title = { Text(stringResource(R.string.users_delete_title)) },
            text = { Text(stringResource(R.string.users_delete_msg, target.username)) },
            confirmButton = {
                TextButton(onClick = { onDeleteUser(target); userToDelete = null }) {
                    Text(stringResource(R.string.common_delete), color = RoseAlert)
                }
            },
            dismissButton = { TextButton(onClick = { userToDelete = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun PermBadge(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EditUserPermissionsDialog(
    initial: UserAccount,
    onDismiss: () -> Unit,
    onSave: (UserAccount) -> Unit
) {
    val appCtx = LocalContext.current
    var username by remember(initial) { mutableStateOf(initial.username) }
    var pin by remember(initial) { mutableStateOf("") }
    var role by remember(initial) { mutableStateOf(initial.role) }

    var canAccessDashboard by remember(initial) { mutableStateOf(initial.canAccessDashboard) }
    var canAccessStock by remember(initial) { mutableStateOf(initial.canAccessStock) }
    var canEditStock by remember(initial) { mutableStateOf(initial.canEditStock) }
    var canAccessSales by remember(initial) { mutableStateOf(initial.canAccessSales) }
    var canCancelSale by remember(initial) { mutableStateOf(initial.canCancelSale) }
    var canAccessPurchases by remember(initial) { mutableStateOf(initial.canAccessPurchases) }
    var canCancelPurchase by remember(initial) { mutableStateOf(initial.canCancelPurchase) }
    var canAccessReports by remember(initial) { mutableStateOf(initial.canAccessReports) }
    var canAccessBackup by remember(initial) { mutableStateOf(initial.canAccessBackup) }
    var canManageUsers by remember(initial) { mutableStateOf(initial.canManageUsers) }
    var canUseBarcode by remember(initial) { mutableStateOf(initial.canUseBarcode) }
    var error by remember { mutableStateOf<String?>(null) }

    fun applyPreset(newRole: UserRole) {
        role = newRole
        val preset = UserAccount.defaultsFor(newRole, username, pin)
        canAccessDashboard = preset.canAccessDashboard
        canAccessStock = preset.canAccessStock
        canEditStock = preset.canEditStock
        canAccessSales = preset.canAccessSales
        canCancelSale = preset.canCancelSale
        canAccessPurchases = preset.canAccessPurchases
        canCancelPurchase = preset.canCancelPurchase
        canAccessReports = preset.canAccessReports
        canAccessBackup = preset.canAccessBackup
        canManageUsers = preset.canManageUsers
        canUseBarcode = preset.canUseBarcode
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) stringResource(R.string.users_add_title) else stringResource(R.string.users_edit_title, initial.username), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; error = null },
                    label = { Text(stringResource(R.string.users_username)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it; error = null },
                    label = { Text(stringResource(R.string.users_pin)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )

                Text(stringResource(R.string.users_role_template), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    UserRole.entries.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { applyPreset(r) },
                            label = { Text(AppStrings.s(r.labelRes)) }
                        )
                    }
                }

                HorizontalDivider()
                Text(stringResource(R.string.users_control), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)

                PermissionSwitchRow(stringResource(R.string.pswitch_dashboard), canAccessDashboard) { canAccessDashboard = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_stock_view), canAccessStock) { canAccessStock = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_stock_edit), canEditStock) { canEditStock = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_sales), canAccessSales) { canAccessSales = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_cancel_sale), canCancelSale) { canCancelSale = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_purchases), canAccessPurchases) { canAccessPurchases = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_cancel_purchase), canCancelPurchase) { canCancelPurchase = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_reports), canAccessReports) { canAccessReports = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_backup), canAccessBackup) { canAccessBackup = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_barcode), canUseBarcode) { canUseBarcode = it }
                PermissionSwitchRow(stringResource(R.string.pswitch_manage_users), canManageUsers) { canManageUsers = it }

                error?.let { Text(it, color = RoseAlert, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (username.isBlank()) {
                    error = appCtx.getString(R.string.users_err_name)
                } else if (pin.trim().length < 4) {
                    error = appCtx.getString(R.string.users_err_pin)
                } else {
                    onSave(
                        UserAccount(
                            id = initial.id,
                            username = username.trim(),
                            pin = pin.trim(),
                            role = role,
                            canAccessDashboard = canAccessDashboard,
                            canAccessStock = canAccessStock,
                            canEditStock = canEditStock,
                            canAccessSales = canAccessSales,
                            canCancelSale = canCancelSale,
                            canAccessPurchases = canAccessPurchases,
                            canCancelPurchase = canCancelPurchase,
                            canAccessReports = canAccessReports,
                            canAccessBackup = canAccessBackup,
                            canManageUsers = canManageUsers,
                            canUseBarcode = canUseBarcode
                        )
                    )
                }
            }) { Text(stringResource(R.string.users_save_perm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@Composable
private fun PermissionSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/* ================= التقارير والتحليلات (Sales Analytics) ================= */
