package com.smartstore.app.ui
import com.smartstore.app.AppStrings

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartstore.app.data.Product
import com.smartstore.app.data.FinancialYear
import com.smartstore.app.data.AdminAuditLog
import com.smartstore.app.data.AutoBackup
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Customer
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.ProductCategory
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import com.smartstore.app.data.UserAccount
import com.smartstore.app.data.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import com.smartstore.app.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext


@Composable
fun DashboardScreen(
    products: List<Product>,
    sales: List<Sale>,
    purchases: List<Purchase>,
    expenses: List<Expense> = emptyList(),
    customers: List<Customer> = emptyList(),
    suppliers: List<Supplier> = emptyList(),
    currentUser: UserAccount,
    onNavigate: (Tab) -> Unit,
    onQuickAddProduct: () -> Unit
) {
    val dashCtx = LocalContext.current
    val storeProfile = remember(sales.size) { StoreProfilePrefs.load(dashCtx) }
    val totalSales = sales.sumOf { it.amount }
    val totalPurch = purchases.sumOf { it.amount }
    val totalExpenses = expenses.sumOf { it.amount }
    val stockValue = products.sumOf { it.qty * it.cost }
    val grossProfit = sales.sumOf { it.amount - it.qty * it.unitCost }
    val profit = grossProfit - totalExpenses
    val customerDebts = customers.sumOf { it.debt.coerceAtLeast(0.0) }
    val supplierDebts = suppliers.sumOf { it.debt.coerceAtLeast(0.0) }
    val low = products.filter { it.qty <= it.minQty }.sortedBy { it.qty }
    val recentSales = sales.take(4)

    // Real daily sales totals for the last 7 days (never fake data).
    val last7DaysSales = remember(sales) {
        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val totalsByDay = sales.groupBy { dayFormat.format(Date(it.date)) }
            .mapValues { (_, list) -> list.sumOf { it.amount }.toFloat() }
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -6)
        (0 until 7).map {
            val key = dayFormat.format(cal.time)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            totalsByDay[key] ?: 0f
        }
    }
    val hasChartData = last7DaysSales.count { it > 0f } >= 1 && sales.isNotEmpty()

    LazyColumn(
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.18f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .background(Brush.linearGradient(listOf(NavyHeroStart, Color(0xFF142B4E), NavyHeroEnd)))
                ) {
                    Box(
                        modifier = Modifier
                            .size(160.dp)
                            .align(Alignment.TopEnd)
                            .offset(x = 50.dp, y = (-50).dp)
                            .clip(CircleShape)
                            .background(CyanAccent.copy(alpha = 0.10f))
                    )
                    Box(modifier = Modifier.padding(20.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(stringResource(R.string.dash_total_sales), color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = formatMoneyWithProfile(totalSales, storeProfile),
                                    color = Color.White,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = Color(0xFF10B981).copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.dash_ops_count, sales.size),
                                        color = Color(0xFF34D399),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                                if (totalSales > 0.0) {
                                    val marginPct = ((profit / totalSales) * 100).coerceIn(-999.0, 999.0)
                                    val marginColor = if (marginPct >= 0) Color(0xFF38BDF8) else Color(0xFFF87171)
                                    Surface(
                                        color = marginColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%+.1f%%", marginPct),
                                            color = marginColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            HeroSubBox(
                                title = stringResource(R.string.dash_net_profit),
                                value = money(profit),
                                accent = if (profit >= 0) Color(0xFF34D399) else Color(0xFFF87171),
                                modifier = Modifier.weight(1f)
                            )
                            HeroSubBox(
                                title = stringResource(R.string.dash_stock_alerts),
                                value = stringResource(R.string.dash_low_count, low.size),
                                accent = if (low.isEmpty()) Color(0xFF38BDF8) else Color(0xFFFBBF24),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (totalExpenses > 0.0) {
                            Text(
                                text = tr("بعد طرح المصاريف: {0}", money(totalExpenses)),
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        if (hasChartData) {
                            Text(
                                text = tr("مبيعات آخر 7 أيام"),
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.labelSmall
                            )
                            SalesSparkline(points = last7DaysSales)
                        } else {
                            Surface(
                                color = Color.White.copy(alpha = 0.06f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr("لا توجد مبيعات في آخر 7 أيام لعرض الرسم البياني"),
                                    color = Color(0xFF94A3B8),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (currentUser.canAccessSales) {
                    item {
                        QuickActionTile(stringResource(R.string.dash_action_sale), Icons.Filled.PointOfSale, BluePrimary, Modifier.width(112.dp)) { onNavigate(Tab.SALES) }
                    }
                }
                if (currentUser.canAccessStock && currentUser.canEditStock) {
                    item {
                        QuickActionTile(stringResource(R.string.dash_action_add_product), Icons.Filled.AddBox, Color(0xFF0891B2), Modifier.width(112.dp)) { onQuickAddProduct() }
                    }
                }
                if (currentUser.canAccessPurchases) {
                    item {
                        QuickActionTile(stringResource(R.string.dash_action_buy), Icons.Filled.LocalShipping, AmberWarn, Modifier.width(112.dp)) { onNavigate(Tab.PURCH) }
                    }
                }
                if (currentUser.canAccessReports) {
                    item {
                        QuickActionTile(stringResource(R.string.dash_action_reports), Icons.Filled.Insights, EmeraldProfit, Modifier.width(112.dp)) { onNavigate(Tab.REPORTS) }
                    }
                }
                if (currentUser.canManageUsers) {
                    item {
                        QuickActionTile(stringResource(R.string.dash_action_permissions), Icons.Filled.ManageAccounts, CyanAccent, Modifier.width(112.dp)) { onNavigate(Tab.USERS) }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                StatMiniCard(stringResource(R.string.dash_stock_value), money(stockValue), stringResource(R.string.dash_items_count, products.size), Icons.Filled.Inventory2, BluePrimary, Modifier.weight(1f))
                StatMiniCard(stringResource(R.string.dash_total_purchases), money(totalPurch), stringResource(R.string.dash_invoices_count, purchases.size), Icons.Filled.ShoppingBag, AmberWarn, Modifier.weight(1f))
            }
        }
        if (customerDebts > 0.0 || supplierDebts > 0.0) {
            item {
                val sc = LocalSmartStoreColors.current
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    StatMiniCard(
                        title = tr("ديون الزبائن"),
                        value = money(customerDebts),
                        sub = tr("لك على الزبائن"),
                        icon = Icons.Filled.People,
                        color = sc.warnFg,
                        modifier = Modifier.weight(1f).clickable(enabled = currentUser.canAccessSales) { onNavigate(Tab.CUSTOMERS) }
                    )
                    StatMiniCard(
                        title = tr("ديون الموردين"),
                        value = money(supplierDebts),
                        sub = tr("عليك للموردين"),
                        icon = Icons.Filled.LocalShipping,
                        color = sc.dangerFg,
                        modifier = Modifier.weight(1f).clickable(enabled = currentUser.canAccessPurchases) { onNavigate(Tab.SUPPLIERS) }
                    )
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.dash_need_restock, low.size)) }
                if (low.isNotEmpty() && currentUser.canAccessPurchases) {
                    TextButton(onClick = { onNavigate(Tab.PURCH) }) { Text(stringResource(R.string.dash_order), maxLines = 1, softWrap = false) }
                }
            }
        }
        if (low.isEmpty()) {
            item { EmptyCard(stringResource(R.string.dash_all_good)) }
        } else {
            items(low.take(4)) { p ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AmberWarn.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.WarningAmber, null, tint = AmberWarn)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.dash_remaining_min, p.qty, p.minQty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusChip(p)
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.dash_recent_ops))
                if (sales.isNotEmpty() && currentUser.canAccessSales) {
                    TextButton(onClick = { onNavigate(Tab.SALES) }) { Text(stringResource(R.string.dash_view_all)) }
                }
            }
        }
        if (recentSales.isEmpty()) {
            item { EmptyCard(stringResource(R.string.dash_no_sales)) }
        } else {
            items(recentSales) { s ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(EmeraldProfit.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.ReceiptLong, null, tint = EmeraldProfit)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.productName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.dash_units_date, s.qty, dateText(s.date)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("+${money(s.amount)}", fontWeight = FontWeight.ExtraBold, color = EmeraldProfit)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroSubBox(title: String, value: String, accent: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(12.dp)
    ) {
        Text(title, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(4.dp))
        Text(value, color = accent, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SalesSparkline(points: List<Float>) {
    Canvas(modifier = Modifier.fillMaxWidth().height(42.dp)) {
        if (points.size < 2) return@Canvas
        val maxVal = points.maxOrNull() ?: 1f
        val minVal = points.minOrNull() ?: 0f
        val range = (maxVal - minVal).coerceAtLeast(1f)
        val stepX = size.width / (points.size - 1)

        val strokePath = Path()
        val fillPath = Path()

        points.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - ((v - minVal) / range) * (size.height * 0.78f) - size.height * 0.1f
            if (idx == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == points.lastIndex) {
                fillPath.lineTo(x, size.height)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(CyanAccent.copy(alpha = 0.32f), Color.Transparent))
        )
        drawPath(
            path = strokePath,
            color = CyanAccent,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val lastY = size.height - ((points.last() - minVal) / range) * (size.height * 0.78f) - size.height * 0.1f
        drawCircle(color = CyanAccent, radius = 4.dp.toPx(), center = Offset(size.width, lastY))
    }
}

@Composable
private fun QuickActionTile(label: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, label, tint = color, modifier = Modifier.size(20.dp))
            }
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatMiniCard(title: String, value: String, sub: String, icon: ImageVector, color: Color, modifier: Modifier) {
    val sc = LocalSmartStoreColors.current
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = modifier
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
}

@Composable
fun EmptyCard(text: String) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Filled.Inbox,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
            Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun StatusChip(p: Product) {
    val sc = LocalSmartStoreColors.current
    val (label, bg, fg) = when {
        p.qty <= 0 -> Triple(tr("نفد"), sc.dangerBg, sc.dangerFg)
        p.qty <= p.minQty -> Triple(tr("منخفض ({0})", p.qty), sc.warnBg, sc.warnFg)
        else -> Triple(tr("متوفر ({0})", p.qty), sc.successBg, sc.successFg)
    }
    Surface(color = bg, shape = CircleShape) {
        Text(label, color = fg, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/* ================= المخزون (Smart Inventory + Camera Barcode) ================= */
