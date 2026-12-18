package kz.autostock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantityTest {

    @Test
    fun `plus from empty field gives one`() {
        assertEquals("1", Quantity.step("", +1))
    }

    @Test
    fun `minus never goes below zero`() {
        assertEquals("0", Quantity.step("0", -1))
        assertEquals("0", Quantity.step("", -1))
    }

    @Test
    fun `plus is capped at the maximum`() {
        assertEquals("5", Quantity.step("5", +1, max = 5))
        assertEquals("5", Quantity.step("4", +1, max = 5))
        assertEquals("5", Quantity.step("9", +1, max = 5))
    }

    @Test
    fun `write-off needs at least one piece and not more than stock`() {
        assertFalse(Quantity.canWriteOff(0, available = 3))
        assertTrue(Quantity.canWriteOff(3, available = 3))
        assertFalse(Quantity.canWriteOff(4, available = 3))
    }
}
