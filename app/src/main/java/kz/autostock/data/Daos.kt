package kz.autostock.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import kz.autostock.domain.InsufficientStockException
import kz.autostock.domain.MovementType
import kz.autostock.domain.StockLedger

/** Товар со всеми полями карточки и текущим остатком (считается из журнала движений). */
data class ProductRow(
    val id: Long,
    val name: String,
    val sku: String,
    val category: String,
    val diameterMm: Int?,
    val piecesPerPack: Int,
    val purchasePriceKzt: Long,
    val retailPriceKzt: Long,
    val minStock: Int,
    val archived: Boolean,
    val createdAtEpochMs: Long,
    val unit: String,
    val family: String?,
    val variantLabel: String,
    val barcode: String?,
    val storageLocation: String,
    val supplierName: String,
    val specs: String,
    val note: String,
    val photoPaths: String,
    val lastSupplyAtEpochMs: Long?,
    val balance: Int,
)

data class MovementRow(
    val id: Long,
    val type: String,
    val delta: Int,
    val createdAtEpochMs: Long,
    val comment: String,
    val productName: String,
)

data class SalesSummary(val count: Int, val revenueKzt: Long)

private const val PRODUCT_WITH_BALANCE = """
    SELECT p.*, COALESCE((SELECT SUM(m.delta) FROM stock_movements m WHERE m.productId = p.id), 0) AS balance
    FROM products p
"""

@Dao
interface ProductDao {
    @Insert
    suspend fun insert(product: ProductEntity): Long

    @Update
    suspend fun update(product: ProductEntity): Int

    @Query("UPDATE products SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("$PRODUCT_WITH_BALANCE ORDER BY p.name")
    fun observeAll(): Flow<List<ProductRow>>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun entity(id: Long): ProductEntity?

    @Query("SELECT COUNT(*) FROM products WHERE sku = :sku AND id != :exceptId")
    suspend fun countSku(sku: String, exceptId: Long): Int

    @Query("SELECT COUNT(*) FROM products WHERE barcode = :barcode AND id != :exceptId")
    suspend fun countBarcode(barcode: String, exceptId: Long): Int
}

@Dao
interface MovementDao {
    @Query(
        """
        SELECT m.id AS id, m.type AS type, m.delta AS delta, m.createdAtEpochMs AS createdAtEpochMs,
               m.comment AS comment, p.name AS productName
        FROM stock_movements m JOIN products p ON p.id = m.productId
        ORDER BY m.createdAtEpochMs DESC, m.id DESC
        LIMIT 300
        """
    )
    fun observeRecent(): Flow<List<MovementRow>>

    @Query("SELECT COALESCE(SUM(delta), 0) FROM stock_movements")
    fun observeTotalUnits(): Flow<Int>
}

@Dao
interface SalesDao {
    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(totalKzt), 0) AS revenueKzt " +
            "FROM sales WHERE createdAtEpochMs >= :fromMs"
    )
    fun observeSince(fromMs: Long): Flow<SalesSummary>
}

/**
 * Операции, которые меняют склад. Каждая выполняется одной транзакцией:
 * проверки и запись в журнал либо проходят целиком, либо не проходят вовсе.
 */
@Dao
abstract class OperationsDao {

    @Insert
    protected abstract suspend fun insertSale(sale: SaleEntity): Long

    @Insert
    protected abstract suspend fun insertSaleItem(item: SaleItemEntity): Long

    @Insert
    protected abstract suspend fun insertMovement(movement: StockMovementEntity): Long

    @Query("SELECT COALESCE(SUM(delta), 0) FROM stock_movements WHERE productId = :productId")
    protected abstract suspend fun balance(productId: Long): Int

    @Query("SELECT COUNT(*) FROM products WHERE id = :productId AND archived = 0")
    protected abstract suspend fun activeCount(productId: Long): Int

    @Query("SELECT * FROM products WHERE id = :productId")
    protected abstract suspend fun product(productId: Long): ProductEntity?

    @Query("SELECT * FROM stock_movements WHERE id = :id")
    protected abstract suspend fun movement(id: Long): StockMovementEntity?

    @Query("UPDATE products SET purchasePriceKzt = :price WHERE id = :productId")
    protected abstract suspend fun setPurchasePrice(productId: Long, price: Long)

    @Query("UPDATE products SET lastSupplyAtEpochMs = :ts WHERE id = :productId")
    protected abstract suspend fun setLastSupply(productId: Long, ts: Long)

    @Transaction
    open suspend fun recordSale(sale: SaleEntity, items: List<SaleItemEntity>, nowMs: Long): Long {
        require(items.isNotEmpty()) { "Продажа без позиций" }
        items.forEach { require(it.quantity > 0) { "Количество должно быть больше нуля" } }
        // Один товар может стоять в нескольких строках: сравниваем сумму с остатком.
        val totals = items.groupBy { it.productId }.mapValues { (_, rows) -> rows.sumOf { it.quantity } }
        for ((productId, needed) in totals) {
            require(activeCount(productId) == 1) { "Товар $productId недоступен (в архиве?)" }
            val available = balance(productId)
            if (available < needed) throw InsufficientStockException(productId, available, needed)
        }
        val saleId = insertSale(sale)
        for (item in items) {
            insertSaleItem(item.copy(saleId = saleId))
            insertMovement(
                StockMovementEntity(
                    productId = item.productId,
                    type = MovementType.SALE.name,
                    delta = -item.quantity,
                    createdAtEpochMs = nowMs,
                    refId = saleId,
                )
            )
        }
        return saleId
    }

    /** Приход: packs упаковок по piecesPerPack штук, закупочная цена за штуку. */
    @Transaction
    open suspend fun recordSupply(productId: Long, packs: Int, purchasePriceKzt: Long, nowMs: Long): Long {
        val p = product(productId) ?: throw IllegalArgumentException("Товар не найден")
        require(!p.archived) { "Товар в архиве" }
        require(purchasePriceKzt >= 0) { "Цена не может быть отрицательной" }
        val pieces = StockLedger.piecesFromPacks(packs, p.piecesPerPack)
        require(pieces > 0) { "Количество должно быть больше нуля" }
        val movementId = insertMovement(
            StockMovementEntity(
                productId = productId,
                type = MovementType.SUPPLY.name,
                delta = pieces,
                createdAtEpochMs = nowMs,
                comment = "$packs уп. × ${p.piecesPerPack} шт., закупка $purchasePriceKzt ₸ за шт.",
            )
        )
        setPurchasePrice(productId, purchasePriceKzt)
        setLastSupply(productId, nowMs)
        return movementId
    }

    /** Списание: товар испортился, потерян и т. п. Остаток не может уйти в минус. */
    @Transaction
    open suspend fun recordWriteOff(productId: Long, quantity: Int, reason: String, nowMs: Long): Long {
        require(quantity > 0) { "Количество должно быть больше нуля" }
        val available = balance(productId)
        if (available < quantity) throw InsufficientStockException(productId, available, quantity)
        return insertMovement(
            StockMovementEntity(
                productId = productId,
                type = MovementType.WRITE_OFF.name,
                delta = -quantity,
                createdAtEpochMs = nowMs,
                comment = reason,
            )
        )
    }

    /**
     * Отмена ошибочной поставки: исходная запись остаётся, добавляется встречное движение.
     * Отмена возможна, только если оприходованный товар ещё не продан.
     */
    @Transaction
    open suspend fun cancelSupply(movementId: Long, nowMs: Long): Long {
        val original = movement(movementId) ?: throw IllegalArgumentException("Движение не найдено")
        require(original.type == MovementType.SUPPLY.name) { "Отменить можно только поставку" }
        val available = balance(original.productId)
        if (available < original.delta) {
            throw InsufficientStockException(original.productId, available, original.delta)
        }
        return insertMovement(
            StockMovementEntity(
                productId = original.productId,
                type = MovementType.SUPPLY_CANCEL.name,
                delta = -original.delta,
                createdAtEpochMs = nowMs,
                refId = movementId,
                comment = "отмена поставки №$movementId",
            )
        )
    }
}
