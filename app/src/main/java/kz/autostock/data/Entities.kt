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
    /** Скидка на товар: NONE, PERCENT или AMOUNT (сумма за штуку). */
    @ColumnInfo(defaultValue = "'NONE'") val discountKind: String = "NONE",
    @ColumnInfo(defaultValue = "0") val discountValue: Int = 0,
    val discountUntilEpochMs: Long? = null,
    @ColumnInfo(defaultValue = "1") val discountOn: Boolean = true,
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
    @ColumnInfo(defaultValue = "''") val customerName: String = "",
    @ColumnInfo(defaultValue = "''") val customerPhone: String = "",
    @ColumnInfo(defaultValue = "0") val paidKzt: Long = 0,
)

/** Погашение долга по чеку. Записи не удаляются. */
@Entity(tableName = "debt_payments")
data class DebtPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val amountKzt: Long,
    val paymentMethod: String,
    val createdAtEpochMs: Long,
)

/** Возврат от покупателя. toStock = true — вернуть на склад, false — списать. */
@Entity(tableName = "sale_returns")
data class SaleReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val saleItemId: Long,
    val productId: Long,
    val quantity: Int,
    val reason: String,
    val toStock: Boolean,
    val amountKzt: Long,
    val createdAtEpochMs: Long,
    val movementId: Long? = null,
)

/** Черновик корзины: строки сохранены текстом в payload (см. domain/Sales.kt). */
@Entity(tableName = "cart_drafts")
data class CartDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAtEpochMs: Long,
    val payload: String,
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

/** Документ поступления («Поставка №000124»). Сам документ не удаляется, отмена — флаг и встречные движения. */
@Entity(tableName = "supply_documents")
data class SupplyDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtEpochMs: Long,
    val supplierName: String,
    val totalKzt: Long,
    val cancelled: Boolean = false,
    val comment: String = "",
)

/** Позиция документа поступления. movementId — движение склада, созданное этой позицией. */
@Entity(tableName = "supply_items")
data class SupplyItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val productId: Long,
    val packs: Int,
    val pieces: Int,
    val priceKzt: Long,
    val lineTotalKzt: Long,
    val movementId: Long,
)

/** История закупочных цен: одна строка при каждом изменении цены за штуку. */
@Entity(tableName = "price_history")
data class PriceHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val oldPriceKzt: Long,
    val priceKzt: Long,
    val changedAtEpochMs: Long,
    val documentId: Long,
)

@Entity(tableName = "write_offs")
data class WriteOffEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val quantity: Int,
    val reason: String,
    val comment: String,
    val photoPath: String?,
    val createdAtEpochMs: Long,
    val movementId: Long,
)

@Entity(tableName = "supplier_returns")
data class SupplierReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val quantity: Int,
    val supplierName: String,
    val reason: String,
    val createdAtEpochMs: Long,
    val movementId: Long,
    val amountKzt: Long,
)
