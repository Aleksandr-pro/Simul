package kz.autostock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SupplyTest {

    @Test
    fun `supply from spec totals 65 000 tenge`() {
        // Пример из ТЗ: подшипник 20 шт × 1 500 ₸, фильтр 10 шт × 2 000 ₸, ремень 5 шт × 3 000 ₸
        val lines = listOf(
            SupplyLine(1, "Подшипник 40 мм", piecesPerPack = 1, packs = 20, priceKzt = 1500),
            SupplyLine(2, "Фильтр масляный", piecesPerPack = 1, packs = 10, priceKzt = 2000),
            SupplyLine(3, "Ремень", piecesPerPack = 1, packs = 5, priceKzt = 3000),
        )
        assertEquals(65_000L, supplyTotal(lines))
    }

    @Test
    fun `packs are converted to pieces before pricing`() {
        // 10 упаковок по 5 шт. по 300 ₸ за штуку = 50 шт. = 15 000 ₸
        val line = SupplyLine(1, "Свеча", piecesPerPack = 5, packs = 10, priceKzt = 300)
        assertEquals(50, line.pieces)
        assertEquals(15_000L, line.lineTotalKzt)
    }

    @Test
    fun `document number has six digits`() {
        assertEquals("№000124", documentNumber(124))
        assertEquals("№000001", documentNumber(1))
    }
}
