package kz.autostock.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CartAndFormatTest {

    @Test
    fun `line total applies percent discount`() {
        // 2 500 ₸ × 2 шт. со скидкой 10% = 4 500 ₸
        val line = CartLine(productId = 1, name = "Подшипник", quantity = 2, unitPriceKzt = 2500, discountPercent = 10)
        assertEquals(4500L, line.lineTotalKzt)
    }

    @Test
    fun `line total without discount`() {
        val line = CartLine(1, "Ремень", 3, 4000, 0)
        assertEquals(12000L, line.lineTotalKzt)
    }

    @Test
    fun `money is formatted with spaces and tenge sign`() {
        assertEquals("185 000 ₸", kzt(185_000))
        assertEquals("0 ₸", kzt(0))
    }

    @Test
    fun `movement types have russian titles`() {
        assertEquals("Поставка", movementTitle("SUPPLY"))
        assertEquals("Продажа", movementTitle("SALE"))
    }
}
