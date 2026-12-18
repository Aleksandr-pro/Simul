package kz.autostock.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Цены в тенге целым числом (без копеек). Один вариант = одна строка (например, Ø40 и Ø25). */
@Entity(
    tableName = "products",
    indices = [
        Index("sku", unique = true),
        Index("barcode", unique = true),
        Index("family"),
    ],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sku: String,
    val category: String,
    val diameterMm: Int? = null,
    val piecesPerPack: Int = 1,
    val purchasePriceKzt: Long,
    val retailPriceKzt: Long,
    val minStock: Int = 0,
    val archived: Boolean = false,
    val createdAtEpochMs: Long,
    @ColumnInfo(defaultValue = "'шт'") val unit: String = "шт",
    /** Группа вариантов: товары с одинаковым значением — варианты одного изделия. */
    val family: String? = null,
    @ColumnInfo(defaultValue = "''") val variantLabel: String = "",
    val barcode: String? = null,
    @ColumnInfo(defaultValue = "''") val storageLocation: String = "",
    @ColumnInfo(defaultValue = "''") val supplierName: String = "",
    @ColumnInfo(defaultValue = "''") val specs: String = "",
    @ColumnInfo(defaultValue = "''") val note: String = "",
    /** Пути к файлам фото через перевод строки. */
    @ColumnInfo(defaultValue = "''") val photoPaths: String = "",
    val lastSupplyAtEpochMs: Long? = null,
)

/**
 * Журнал движений склада. Только вставка: строки не обновляются и не удаляются.
 * Исправления — встречными движениями (например, SUPPLY_CANCEL с отрицательным delta).
 */
@Entity(
    tableName = "stock_movements",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("productId")],
)
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val type: String,
    val delta: Int,
    val createdAtEpochMs: Long,
    val refId: Long? = null,
    val comment: String = "",
)

@Entity(tableName = "sales", indices = [Index("createdAtEpochMs")])
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtEpochMs: Long,
    val paymentMethod: String,
    val subtotalKzt: Long,
    val discountKzt: Long,
    val totalKzt: Long,
    val comment: String = "",
)

@Entity(
    tableName = "sale_items",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("saleId"), Index("productId")],
)
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long,
    val quantity: Int,
    val unitPriceKzt: Long,
    val discountKzt: Long = 0,
    val lineTotalKzt: Long,
)
