package com.smartstore.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Money-path tests on a real in-memory Room database:
 * stock, partial payment, customer/supplier debt, cancellation, closed year,
 * and backup round-trip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MoneyFlowTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: StoreRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = StoreRepository(db)
        db.financialYearDao().insert(
            FinancialYear(id = 1, label = "2026", startAt = 0L, endAt = 1L, passwordHash = "")
        )
        db.appSettingsDao().save(AppSettings(id = 1, activeYearId = 1, masterPasswordHash = ""))
        repo.ensureDefaultUsers()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun partialSaleReducesStockAndBooksDebtAndCash() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 10.0, price = 20.0, qty = 10))
        val customerId = db.customerDao().insert(Customer(name = "علي"))
        val customer = db.customerDao().getById(customerId)!!

        repo.recordSaleBatch(
            lines = listOf(InvoiceLine(productId, "قلم", 2, 20.0)),
            note = "",
            customer = customer,
            paid = 25.0
        )

        assertEquals(8, db.productDao().getById(productId)!!.qty)
        val sale = db.saleDao().getAll().single()
        assertEquals(40.0, sale.amount, 0.001)
        assertEquals(15.0, sale.debtPart, 0.001)
        assertEquals(15.0, db.customerDao().getById(customerId)!!.debt, 0.001)
        assertEquals(25.0, db.cashDao().getAllForYear(1).sumOf { it.amount }, 0.001)
    }

    @Test
    fun fullCashSaleCreatesNoDebt() = runBlocking {
        val productId = db.productDao().insert(Product(name = "دفتر", cost = 5.0, price = 8.0, qty = 3))
        val customerId = db.customerDao().insert(Customer(name = "سامي"))
        val customer = db.customerDao().getById(customerId)!!

        repo.recordSaleBatch(listOf(InvoiceLine(productId, "دفتر", 3, 8.0)), "", customer, paid = null)

        assertEquals(0, db.productDao().getById(productId)!!.qty)
        assertEquals(0.0, db.saleDao().getAll().sumOf { it.debtPart }, 0.001)
        assertEquals(0.0, db.customerDao().getById(customerId)!!.debt, 0.001)
        assertEquals(24.0, db.cashDao().getAllForYear(1).sumOf { it.amount }, 0.001)
    }

    @Test
    fun debtSaleWithoutCustomerIsRejectedAndChangesNothing() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 1.0, price = 2.0, qty = 5))

        val error = runCatching {
            repo.recordSaleBatch(listOf(InvoiceLine(productId, "قلم", 1, 2.0)), "", customer = null, paid = 0.0)
        }.exceptionOrNull()

        assertNotNull(error)
        assertEquals(5, db.productDao().getById(productId)!!.qty)
        assertTrue(db.saleDao().getAll().isEmpty())
    }

    @Test
    fun overStockSaleIsRejectedWithoutChanges() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 1.0, price = 2.0, qty = 1))

        val error = runCatching {
            repo.recordSaleBatch(listOf(InvoiceLine(productId, "قلم", 5, 2.0)), "", null, paid = 10.0)
        }.exceptionOrNull()

        assertNotNull(error)
        assertEquals(1, db.productDao().getById(productId)!!.qty)
        assertTrue(db.saleDao().getAll().isEmpty())
        assertTrue(db.cashDao().getAllForYear(1).isEmpty())
    }

    @Test
    fun cancelSaleRestoresStockDebtAndCash() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 10.0, price = 20.0, qty = 10))
        val customerId = db.customerDao().insert(Customer(name = "علي"))
        val customer = db.customerDao().getById(customerId)!!
        repo.recordSaleBatch(listOf(InvoiceLine(productId, "قلم", 2, 20.0)), "", customer, paid = 25.0)

        repo.cancelSale(db.saleDao().getAll().single())

        assertEquals(10, db.productDao().getById(productId)!!.qty)
        assertEquals(0.0, db.customerDao().getById(customerId)!!.debt, 0.001)
        assertEquals(0.0, db.cashDao().getAllForYear(1).sumOf { it.amount }, 0.001)
        assertTrue(db.saleDao().getAll().isEmpty())
    }


    @Test
    fun cancellingReturnedSaleRestoresDebtAndStock() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 5.0, price = 20.0, qty = 5))
        val customerId = db.customerDao().insert(Customer(name = "ليلى"))
        val customer = db.customerDao().getById(customerId)!!
        repo.recordSaleBatch(listOf(InvoiceLine(productId, "قلم", 2, 20.0)), "", customer, paid = 0.0)

        val originalSale = db.saleDao().getAll().single()
        repo.returnSaleLine(originalSale, 1)
        val returnRow = db.saleDao().getAll().first { it.qty < 0 }
        assertEquals(20.0, db.customerDao().getById(customerId)!!.debt, 0.001)
        assertEquals(4, db.productDao().getById(productId)!!.qty)

        repo.cancelSale(returnRow)

        assertEquals(40.0, db.customerDao().getById(customerId)!!.debt, 0.001)
        assertEquals(3, db.productDao().getById(productId)!!.qty)
    }

    @Test
    fun purchaseOnCreditAddsSupplierDebt() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 4.0, price = 6.0, qty = 1))
        db.supplierDao().insert(Supplier(name = "مورد"))

        repo.recordPurchaseBatch(listOf(PurchaseLine(productId, "قلم", 3, 5.0)), "مورد", paid = 10.0)

        val product = db.productDao().getById(productId)!!
        assertEquals(4, product.qty)
        assertEquals(5.0, product.cost, 0.001)
        assertEquals(5.0, db.supplierDao().getByName("مورد", 1)!!.debt, 0.001)
        assertEquals(-10.0, db.cashDao().getAllForYear(1).sumOf { it.amount }, 0.001)
    }

    @Test
    fun writesToClosedYearAreRejected() = runBlocking {
        val year = db.financialYearDao().get(1)!!
        db.financialYearDao().update(year.copy(isClosed = true))

        val error = runCatching { repo.recordExpense("إيجار", "عام", 100.0, "") }.exceptionOrNull()

        assertNotNull(error)
        assertTrue(db.expenseDao().getAll().isEmpty())
    }

    @Test
    fun snapshotRestoreRoundTripKeepsAllMoneyRows() = runBlocking {
        val productId = db.productDao().insert(Product(name = "قلم", cost = 10.0, price = 20.0, qty = 10))
        val customerId = db.customerDao().insert(Customer(name = "علي"))
        val customer = db.customerDao().getById(customerId)!!
        repo.recordSaleBatch(listOf(InvoiceLine(productId, "قلم", 2, 20.0)), "", customer, paid = 25.0)
        repo.recordExpense("إيجار", "عام", 100.0, "")
        val before = repo.snapshot()

        repo.wipeAll()
        assertTrue(db.saleDao().getAll().isEmpty())

        repo.restore(before)

        assertEquals(1, db.saleDao().getAll().size)
        assertEquals(15.0, db.customerDao().getAllForYear(1).single().debt, 0.001)
        assertEquals(1, db.expenseDao().getAll().size)
        assertEquals(8, db.productDao().getById(productId)!!.qty)
    }
}
