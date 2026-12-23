package com.smartstore.app.ui

import com.smartstore.app.data.Expense
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale

/** ملخص إجمالي عبر السنوات المالية المستخدم في MainViewModel والتقارير. */
data class HistoricalTotals(
    val salesRevenue: Double = 0.0,
    val purchaseTotal: Double = 0.0,
    val expenseTotal: Double = 0.0,
    val netProfit: Double = 0.0
)

/** حساب إجمالي المبيعات والمشتريات والمصاريف وصافي الربح بشكل نقي قابل للاختبار. */
fun computeHistoricalTotals(
    sales: List<Sale>,
    purchases: List<Purchase>,
    expenses: List<Expense>
): HistoricalTotals {
    val salesRevenue = sales.sumOf { it.amount }
    val grossProfit = sales.sumOf { it.amount - it.qty * it.unitCost }
    val purchaseTotal = purchases.sumOf { it.amount }
    val expenseTotal = expenses.sumOf { it.amount }
    return HistoricalTotals(
        salesRevenue = salesRevenue,
        purchaseTotal = purchaseTotal,
        expenseTotal = expenseTotal,
        netProfit = grossProfit - expenseTotal
    )
}
