package kz.autostock.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Цены в тенге целым числом (без копеек). */
@Entity(tableName = "products", indices = [Index("sku", unique = true)])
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
