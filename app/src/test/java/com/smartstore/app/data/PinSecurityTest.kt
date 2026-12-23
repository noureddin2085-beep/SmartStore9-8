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
class PinSecurityTest {

    @Test
    fun hashIsSaltedAndVerifies() {
        val a = PinSecurity.hash("123456")
        val b = PinSecurity.hash("123456")
        assertNotEquals("same PIN must not give the same stored value", a, b)
        assertTrue(PinSecurity.isHashed(a))
        assertTrue(PinSecurity.verify("123456", a))
        assertTrue(PinSecurity.verify("123456", b))
    }

    @Test
    fun wrongPinIsRejected() {
        val stored = PinSecurity.hash("123456")
        assertFalse(PinSecurity.verify("1235", stored))
        assertFalse(PinSecurity.verify("", stored))
    }

    @Test
    fun legacyPlaintextPinStillVerifies() {
        assertTrue(PinSecurity.verify("0000", "0000"))
        assertFalse(PinSecurity.verify("1111", "0000"))
    }

    @Test
    fun hashIfNeededDoesNotRehash() {
        val stored = PinSecurity.hash("654321")
        assertTrue(PinSecurity.hashIfNeeded(stored) == stored)
        assertTrue(PinSecurity.isHashed(PinSecurity.hashIfNeeded("654321")))
    }

    @Test
    fun tamperedHashIsRejected() {
        val stored = PinSecurity.hash("123456")
        assertFalse(PinSecurity.verify("123456", stored.dropLast(4) + "AAAA"))
        assertFalse(PinSecurity.verify("123456", "pbkdf2\$bad\$data"))
    }
}
