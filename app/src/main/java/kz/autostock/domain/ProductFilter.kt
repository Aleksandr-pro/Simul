package kz.autostock.domain

import kz.autostock.data.ProductRow

/** Единицы учёта, которые можно выбрать в карточке товара. */
val UNITS: List<String> = listOf("шт", "упаковка", "комплект", "метр", "литр", "кг")

enum class SortMode(val label: String) {
    NAME("По названию"),
    PRICE_ASC("Дешевле"),
    PRICE_DESC("Дороже"),
    BALANCE_ASC("Остаток ↑"),
    BALANCE_DESC("Остаток ↓"),
}

data class ProductFilterState(
    val query: String = "",
    val category: String? = null,
    val lowOnly: Boolean = false,
    val sort: SortMode = SortMode.NAME,
    /** true — показать архив, false — только активные товары. */
    val archived: Boolean = false,
)

/** Поиск по названию, артикулу, штрихкоду, диаметру, категории, месту хранения и поставщику. */
fun List<ProductRow>.applyFilter(f: ProductFilterState): List<ProductRow> {
    val q = f.query.trim()
    val base = this
        .filter { it.archived == f.archived }
        .filter { f.category == null || it.category == f.category }
        .filter { !f.lowOnly || it.balance <= it.minStock }
        .filter { q.isEmpty() || searchFields(it).any { field -> field.contains(q, ignoreCase = true) } }
    return when (f.sort) {
        SortMode.NAME -> base.sortedBy { it.name.lowercase() }
        SortMode.PRICE_ASC -> base.sortedBy { it.retailPriceKzt }
        SortMode.PRICE_DESC -> base.sortedByDescending { it.retailPriceKzt }
        SortMode.BALANCE_ASC -> base.sortedBy { it.balance }
        SortMode.BALANCE_DESC -> base.sortedByDescending { it.balance }
    }
}

private fun searchFields(p: ProductRow): List<String> = listOf(
    p.name,
    p.sku,
    p.category,
    p.barcode.orEmpty(),
    p.storageLocation,
    p.supplierName,
    p.family.orEmpty(),
    p.variantLabel,
    p.diameterMm?.toString().orEmpty(),
)
