package com.smartstore.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartstore.app.AppStrings
import com.smartstore.app.data.UserAccount

private data class HubItem(
    val title: String,
    val icon: ImageVector,
    val color: Color,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreHubSheet(
    currentUser: UserAccount,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onNavigate: (Tab) -> Unit,
    onOpenStoreSettings: () -> Unit,
    onOpenShiftStart: () -> Unit,
    onOpenShiftClose: () -> Unit,
    onSwitchAccount: () -> Unit,
    onToggleDark: () -> Unit,
    onLogout: () -> Unit
) {
    val sc = LocalSmartStoreColors.current

    val dailyItems = buildList {
        if (currentUser.canAccessSales) {
            add(HubItem(tr("الزبائن"), Icons.Filled.People, Color(0xFF0891B2)) { onDismiss(); onNavigate(Tab.CUSTOMERS) })
            add(HubItem(tr("الصندوق"), Icons.Filled.AccountBalanceWallet, EmeraldProfit) { onDismiss(); onNavigate(Tab.CASH) })
            add(HubItem(tr("المخزون والفواتير"), Icons.AutoMirrored.Filled.List, BluePrimary) { onDismiss(); onNavigate(Tab.INVENTORY) })
        }
        if (currentUser.canAccessPurchases) {
            add(HubItem(tr("الموردون"), Icons.Filled.LocalShipping, AmberWarn) { onDismiss(); onNavigate(Tab.SUPPLIERS) })
        }
        if (currentUser.canAccessSales) {
            add(HubItem(tr("بداية الدوام"), Icons.Filled.PlayArrow, EmeraldProfit) { onDismiss(); onOpenShiftStart() })
            add(HubItem(tr("إغلاق الدوام"), Icons.Filled.Assessment, Color(0xFF7C3AED)) { onDismiss(); onOpenShiftClose() })
        }
    }

    val adminItems = buildList {
        if (currentUser.canManageUsers) {
            add(HubItem(tr("المستخدمون والصلاحيات"), Icons.Filled.ManageAccounts, CyanAccent) { onDismiss(); onNavigate(Tab.USERS) })
        }
        if (currentUser.canAccessBackup) {
            add(HubItem(tr("النسخ الاحتياطي"), Icons.Filled.CloudSync, BluePrimary) { onDismiss(); onNavigate(Tab.BACKUP) })
            add(HubItem(tr("مركز الاستيراد"), Icons.Filled.CloudUpload, Color(0xFF0D9488)) { onDismiss(); onNavigate(Tab.IMPORT) })
        }
        add(HubItem(tr("إعدادات المتجر والعملة"), Icons.Filled.Storefront, EmeraldProfit) { onDismiss(); onOpenStoreSettings() })
        add(HubItem(tr("تبديل الحساب"), Icons.Filled.SwitchAccount, Color(0xFF0891B2)) { onDismiss(); onSwitchAccount() })
        add(HubItem(if (isDark) tr("الوضع الفاتح") else tr("الوضع الداكن"), if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode, AmberWarn) { onDismiss(); onToggleDark() })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Executive User Profile Card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
                border = BorderStroke(1.dp, sc.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(NavyHeroStart, Color(0xFF0891B2)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = currentUser.username.trim().take(1).uppercase().ifEmpty { "S" },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentUser.username,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = AppStrings.s(currentUser.role.labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                            )
                        }
                    }
                    FilledTonalIconButton(onClick = { onDismiss(); onToggleDark() }) {
                        Icon(
                            if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = if (isDark) tr("الوضع الفاتح") else tr("الوضع الداكن"),
                            tint = AmberWarn,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (dailyItems.isNotEmpty()) {
                Text(
                    text = tr("العمليات اليومية"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
                HubSectionList(dailyItems)
            }

            Text(
                text = tr("الإدارة والإعدادات"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
            HubSectionList(adminItems)

            OutlinedButton(
                onClick = { onDismiss(); onLogout() },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseAlert),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(top = 2.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("تسجيل الخروج"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }

            Text(
                text = "SmartStore v9.9.0",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun HubSectionList(items: List<HubItem>) {
    val sc = LocalSmartStoreColors.current
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = item.onClick)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(item.color.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(item.icon, null, tint = item.color, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                if (index < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        color = sc.cardBorder.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
