package com.smartstore.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupCodecTest {

    private fun sample(): Snapshot = Snapshot(
        products = listOf(
            Product(id = 1, name = "قلم", category = "قرطاسية", sku = "P1", cost = 10.0, price = 20.0, qty = 5, financialYearId = 1),
            Product(id = 2, name = "دفتر", cost = 30.0, price = 50.0, qty = 2, financialYearId = 2)
        ),
        sales = listOf(
            Sale(
                id = 1, productId = 1, productName = "قلم", qty = 2, unitPrice = 20.0,
                unitCost = 10.0, amount = 40.0, date = 1000L, financialYearId = 1,
                customerId = 1, customerName = "علي", debtPart = 15.0, invoiceNo = 3L
            )
        ),
        purchases = listOf(
            Purchase(
                id = 1, productId = 1, productName = "قلم", qty = 5, unitCost = 10.0,
                amount = 50.0, supplier = "مورد", date = 900L, financialYearId = 1, debtPart = 20.0
            )
        ),
        customers = listOf(
            Customer(id = 1, name = "علي", phone = "0500", debt = 15.0, financialYearId = 1)
        ),
        suppliers = listOf(
            Supplier(id = 1, name = "مورد", phone = "0600", debt = 20.0, financialYearId = 1)
        ),
        cashEntries = listOf(
            CashEntry(id = 1, date = 1000L, type = "SALE", label = "بيع", amount = 25.0, financialYearId = 1)
        ),
        expenses = listOf(
            Expense(id = 1, title = "إيجار", amount = 500.0, financialYearId = 1)
        ),
        categories = listOf(ProductCategory(id = 1, name = "قرطاسية", financialYearId = 1)),
        financialYears = listOf(
            FinancialYear(id = 1, label = "2026", startAt = 0L, endAt = 1L, passwordHash = "hash"),
            FinancialYear(id = 2, label = "2027", startAt = 2L, endAt = 3L, passwordHash = "hash2")
        ),
        appSettings = AppSettings(id = 1, activeYearId = 1, masterPasswordHash = "master"),
        users = listOf(UserAccount.defaultsFor(UserRole.ADMIN, "المدير", "123456"))
    )

    @Test
    fun encodeDecodeKeepsMoneyFields() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sample()))

        assertEquals(2, decoded.products.size)
        assertEquals(5, decoded.products.first().qty)
        assertEquals(1, decoded.sales.size)
        assertEquals(40.0, decoded.sales.first().amount, 0.001)
        assertEquals(15.0, decoded.sales.first().debtPart, 0.001)
        assertEquals(3L, decoded.sales.first().invoiceNo ?: -1L)
        assertEquals(20.0, decoded.purchases.first().debtPart, 0.001)
        assertEquals(15.0, decoded.customers.first().debt, 0.001)
        assertEquals(20.0, decoded.suppliers.first().debt, 0.001)
        assertEquals(25.0, decoded.cashEntries.first().amount, 0.001)
        assertEquals(500.0, decoded.expenses.first().amount, 0.001)
        assertEquals(2, decoded.financialYears.size)
        assertEquals(1L, decoded.appSettings.activeYearId)
    }

    @Test
    fun decodedPinsAreHashed() {
        val decoded = BackupCodec.decode(BackupCodec.encode(sample()))
        val user = decoded.users.first()
        assertTrue("PIN in backup must be hashed", PinSecurity.isHashed(user.pin))
        assertTrue(PinSecurity.verify("123456", user.pin))
    }

    @Test
    fun foreignFileIsRejected() {
        val error = runCatching { BackupCodec.decode("""{"app":"Other","products":[]}""") }.exceptionOrNull()
        assertNotNull(error)
    }

    @Test
    fun legacyBackupWithoutYearsGetsPlaceholderYears() {
        val root = JSONObject(BackupCodec.encode(sample()))
        root.remove("financialYears")
        root.remove("appSettings")
        root.remove("adminAuditLogs")

        val decoded = BackupCodec.decode(root.toString())

        assertTrue(decoded.financialYears.isNotEmpty())
        assertTrue(decoded.financialYears.map { it.id }.contains(1L))
        assertTrue(decoded.financialYears.map { it.id }.contains(2L))
        assertEquals(2, decoded.products.size)
    }

    @Test
    fun missingOptionalSectionsDecodeAsEmpty() {
        val root = JSONObject(BackupCodec.encode(sample()))
        root.remove("expenses")
        root.remove("cashEntries")
        root.remove("customers")

        val decoded = BackupCodec.decode(root.toString())

        assertTrue(decoded.expenses.isEmpty())
        assertTrue(decoded.cashEntries.isEmpty())
        assertTrue(decoded.customers.isEmpty())
        assertEquals(1, decoded.sales.size)
    }
}
