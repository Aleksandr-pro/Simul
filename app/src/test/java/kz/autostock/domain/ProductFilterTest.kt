package kz.autostock.domain

import kz.autostock.data.ProductRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class ProductFilterTest {

    private fun row(
        id: Long,
        name: String,
        sku: String = "SKU$id",
        category: String = "Подшипники",
        retail: Long = 1000,
        balance: Int = 10,
        minStock: Int = 2,
        archived: Boolean = false,
        barcode: String? = null,
        diameter: Int? = null,
        storage: String = "",
    ) = ProductRow(
        id = id, name = name, sku = sku, category = category, diameterMm = diameter,
        piecesPerPack = 1, purchasePriceKzt = 500, retailPriceKzt = retail, minStock = minStock,
        archived = archived, createdAtEpochMs = 0, unit = "шт", family = null, variantLabel = "",
        barcode = barcode, storageLocation = storage, supplierName = "", specs = "", note = "",
        photoPaths = "", lastSupplyAtEpochMs = null, balance = balance,
    )

    private val items = listOf(
        row(1, "Подшипник", sku = "BR-001", retail = 2500, balance = 24, diameter = 40, barcode = "AS00000001"),
        row(2, "Фильтр масляный", sku = "FL-7", category = "Фильтры", retail = 3000, balance = 1, minStock = 2),
        row(3, "Ремень ГРМ", sku = "BLT-3", category = "Ремни", retail = 4000, balance = 0, storage = "A-03-02"),
        row(4, "Старый товар", archived = true, retail = 100),
    )

    @Test
    fun `active list hides archived and archive view shows only archived`() {
        assertEquals(listOf(1L, 2L, 3L), items.applyFilter(ProductFilterState()).map { it.id }.sorted())
        assertEquals(listOf(4L), items.applyFilter(ProductFilterState(archived = true)).map { it.id })
    }

    @Test
    fun `search by sku, barcode, diameter and storage place`() {
        assertEquals(listOf(1L), items.applyFilter(ProductFilterState(query = "br-00")).map { it.id })
        assertEquals(listOf(1L), items.applyFilter(ProductFilterState(query = "AS0000")).map { it.id })
        assertEquals(listOf(1L), items.applyFilter(ProductFilterState(query = "40")).map { it.id })
        assertEquals(listOf(3L), items.applyFilter(ProductFilterState(query = "A-03")).map { it.id })
    }

    @Test
    fun `category and low stock filters combine`() {
        val res = items.applyFilter(ProductFilterState(category = "Фильтры", lowOnly = true))
        assertEquals(listOf(2L), res.map { it.id })
        val low = items.applyFilter(ProductFilterState(lowOnly = true))
        assertEquals(setOf(2L, 3L), low.map { it.id }.toSet())
    }

    @Test
    fun `sorting by price and balance`() {
        assertEquals(listOf(1L, 2L, 3L), items.applyFilter(ProductFilterState(sort = SortMode.PRICE_ASC)).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), items.applyFilter(ProductFilterState(sort = SortMode.PRICE_DESC)).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), items.applyFilter(ProductFilterState(sort = SortMode.BALANCE_ASC)).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), items.applyFilter(ProductFilterState(sort = SortMode.BALANCE_DESC)).map { it.id })
    }

    @Test
    fun `internal barcode has AS prefix and 8 digits`() {
        val code = newInternalBarcode(Random(42))
        assertTrue(code.matches(Regex("AS\\d{8}")))
    }

    @Test
    fun `units list contains the required units`() {
        assertTrue(UNITS.containsAll(listOf("шт", "упаковка", "комплект", "метр", "литр", "кг")))
    }
}
