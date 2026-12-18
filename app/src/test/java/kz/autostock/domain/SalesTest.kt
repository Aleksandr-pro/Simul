package kz.autostock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SalesTest {

    @Test
    fun `two items at 2500 with 10 percent discount give 4500 (example from spec)`() {
        assertEquals(4_500L, lineTotal(unitPrice = 2_500, quantity = 2, percent = 10, amountPerUnit = 0))
    }

    @Test
    fun `fixed amount discount is taken per unit`() {
        assertEquals(4_400L, lineTotal(unitPrice = 2_500, quantity = 2, percent = 0, amountPerUnit = 300))
    }

    @Test
    fun `line total never goes below zero`() {
        assertEquals(0L, lineTotal(unitPrice = 100, quantity = 1, percent = 0, amountPerUnit = 500))
    }

    @Test
    fun `product discount is off when disabled or expired`() {
        val now = 1_000L
        assertEquals(ProductDiscountOff(0, 0), productDiscount("PERCENT", 10, untilMs = null, on = false, nowMs = now))
        assertEquals(ProductDiscountOff(0, 0), productDiscount("PERCENT", 10, untilMs = 500L, on = true, nowMs = now))
        assertEquals(ProductDiscountOff(10, 0), productDiscount("PERCENT", 10, untilMs = 2_000L, on = true, nowMs = now))
        assertEquals(ProductDiscountOff(0, 200), productDiscount("AMOUNT", 200, untilMs = null, on = true, nowMs = now))
    }

    @Test
    fun `check discount is percent plus amount and capped by subtotal`() {
        assertEquals(1_000L, checkDiscountOff(subtotal = 10_000, percent = 10, amount = 0))
        assertEquals(1_500L, checkDiscountOff(subtotal = 10_000, percent = 10, amount = 500))
        assertEquals(3_000L, checkDiscountOff(subtotal = 3_000, percent = 0, amount = 9_000))
    }

    @Test
    fun `allocation keeps the exact total`() {
        val parts = allocate(total = 100, weights = listOf(1, 1, 1))
        assertEquals(100L, parts.sum())
        assertEquals(listOf(33L, 33L, 34L), parts)
    }

    @Test
    fun `debt is closed by parts`() {
        var debt = debtOf(netTotal = 5_000, paid = 1_000, repaid = 0)
        assertEquals(4_000L, debt)
        repayable(debt, 1_500)
        debt = debtOf(netTotal = 5_000, paid = 1_000, repaid = 1_500)
        assertEquals(2_500L, debt)
        repayable(debt, 2_500)
        assertEquals(0L, debtOf(netTotal = 5_000, paid = 1_000, repaid = 4_000))
        assertThrows(IllegalArgumentException::class.java) { repayable(debt = 0, amount = 1) }
    }

    @Test
    fun `return refunds proportionally and reduces the debt`() {
        assertEquals(2_250L, returnAmount(lineTotal = 4_500, soldQty = 2, qty = 1))
        assertEquals(0L, debtOf(netTotal = 4_500 - 2_250 - 2_250, paid = 0, repaid = 0))
        assertThrows(IllegalArgumentException::class.java) { returnAmount(4_500, soldQty = 2, qty = 3) }
    }

    @Test
    fun `returnable quantity is what was sold minus what was returned`() {
        assertEquals(3, returnable(sold = 5, returned = 2))
        assertEquals(0, returnable(sold = 5, returned = 5))
    }

    @Test
    fun `draft survives encode and decode`() {
        val lines = listOf(DraftLine(7, 2, 10, 0), DraftLine(9, 1, 0, 300))
        assertEquals(lines, decodeDraft(encodeDraft(lines)))
        assertEquals(emptyList<DraftLine>(), decodeDraft(""))
    }
}
