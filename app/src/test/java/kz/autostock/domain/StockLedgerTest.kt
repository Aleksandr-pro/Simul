package kz.autostock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StockLedgerTest {

    private fun m(product: Long, type: MovementType, delta: Int, id: Long = 0) =
        StockMovement(id, product, type, delta, createdAtEpochMs = 0)

    @Test
    fun `example from spec 50 plus 20 minus 5 is 65`() {
        val journal = listOf(
            m(1, MovementType.OPENING, 50, 1),
            m(1, MovementType.SUPPLY, 20, 2),
            m(1, MovementType.SALE, -5, 3),
        )
        assertEquals(65, StockLedger.balance(journal, 1))
    }

    @Test
    fun `balances are independent per product`() {
        val journal = listOf(
            m(1, MovementType.OPENING, 10),
            m(2, MovementType.OPENING, 7),
            m(1, MovementType.SALE, -3),
        )
        assertEquals(mapOf(1L to 7, 2L to 7), StockLedger.balances(journal))
    }

    @Test
    fun `cancelled supply is reversed by a counter movement, not by deleting`() {
        val journal = listOf(
            m(1, MovementType.OPENING, 10, 1),
            m(1, MovementType.SUPPLY, 20, 2),
            m(1, MovementType.SUPPLY_CANCEL, -20, 3),
        )
        assertEquals(10, StockLedger.balance(journal, 1))
        assertEquals(3, journal.size)
    }

    @Test
    fun `sale above available stock is rejected`() {
        val journal = listOf(m(1, MovementType.OPENING, 4))
        val error = assertThrows(InsufficientStockException::class.java) {
            StockLedger.requireAvailable(journal, 1, 5)
        }
        assertEquals(4, error.available)
        assertEquals(5, error.requested)
    }

    @Test
    fun `sale of exact stock is allowed`() {
        StockLedger.requireAvailable(listOf(m(1, MovementType.OPENING, 4)), 1, 4)
    }

    @Test
    fun `packs convert to pieces`() {
        assertEquals(50, StockLedger.piecesFromPacks(packs = 10, piecesPerPack = 5))
    }
}
