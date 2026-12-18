package kz.autostock.ui

import kz.autostock.data.ProductRow

/** Значения формы карточки товара. Числа хранятся строками, пока пользователь их вводит. */
data class ProductInput(
    val id: Long = 0,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val lastSupplyAtEpochMs: Long? = null,
    val archived: Boolean = false,
    val name: String = "",
    val sku: String = "",
    val category: String = "",
    val diameterMm: String = "",
    val variantLabel: String = "",
    val family: String = "",
    val unit: String = "шт",
    val piecesPerPack: String = "1",
    val purchasePrice: String = "",
    val retailPrice: String = "",
    val minStock: String = "0",
    val barcode: String = "",
    val storageLocation: String = "",
    val supplierName: String = "",
    val specs: String = "",
    val note: String = "",
    val photoPaths: List<String> = emptyList(),
)

fun ProductRow.toInput(): ProductInput = ProductInput(
    id = id,
    createdAtEpochMs = createdAtEpochMs,
    lastSupplyAtEpochMs = lastSupplyAtEpochMs,
    archived = archived,
    name = name,
    sku = sku,
    category = category,
    diameterMm = diameterMm?.toString().orEmpty(),
    variantLabel = variantLabel,
    family = family.orEmpty(),
    unit = unit,
    piecesPerPack = piecesPerPack.toString(),
    purchasePrice = purchasePriceKzt.toString(),
    retailPrice = retailPriceKzt.toString(),
    minStock = minStock.toString(),
    barcode = barcode.orEmpty(),
    storageLocation = storageLocation,
    supplierName = supplierName,
    specs = specs,
    note = note,
    photoPaths = photoPaths.split("\n").filter { it.isNotBlank() },
)
