package com.smartstore.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FinancialYearSecurityTest {

    @Test
    fun hashIsSaltedAndVerifies() {
        val first = FinancialYearSecurity.hash("year-password-1")
        val second = FinancialYearSecurity.hash("year-password-1")
        assertNotEquals(first, second)
        assertTrue(FinancialYearSecurity.verify("year-password-1", first))
        assertTrue(FinancialYearSecurity.verify("year-password-1", second))
        assertFalse(FinancialYearSecurity.verify("wrong-password", first))
    }

    @Test
    fun malformedOrExcessiveWorkFactorIsRejected() {
        assertFalse(FinancialYearSecurity.verify("year-password-1", "pbkdf2-sha256\$999999999\$AA\$AA"))
        assertFalse(FinancialYearSecurity.verify("year-password-1", "pbkdf2-sha256\$210000\$AA\$AA"))
        assertFalse(FinancialYearSecurity.verify("year-password-1", "not-a-hash"))
    }
}
