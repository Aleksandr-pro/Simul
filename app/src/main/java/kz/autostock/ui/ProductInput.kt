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
    /** Скидка на товар: NONE, PERCENT или AMOUNT. */
    val discountKind: String = "NONE",
    val discountValue: String = "",
    /** Срок действия скидки dd.мм.гггг; пусто — бессрочно. */
    val discountUntil: String = "",
    val discountOn: Boolean = true,
)

private val DATE_FORMAT = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Дата для поля формы из миллисекунд (местное время). */
fun epochToDateText(ms: Long?): String =
    ms?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(DATE_FORMAT) }.orEmpty()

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
    discountKind = discountKind,
    discountValue = if (discountValue == 0) "" else discountValue.toString(),
    discountUntil = epochToDateText(discountUntilEpochMs),
    discountOn = discountOn,
)
