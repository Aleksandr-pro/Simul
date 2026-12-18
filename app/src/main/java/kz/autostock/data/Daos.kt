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
    val refId: Long?,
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
               m.comment AS comment, p.name AS productName, m.refId AS refId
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
    protected abstract suspend fun insertSupplyDocument(doc: SupplyDocumentEntity): Long

    @Insert
    protected abstract suspend fun insertSupplyItem(item: SupplyItemEntity): Long

    @Insert
    protected abstract suspend fun insertPriceHistory(row: PriceHistoryEntity): Long

    @Insert
    protected abstract suspend fun insertWriteOff(row: WriteOffEntity): Long

    @Insert
    protected abstract suspend fun insertSupplierReturn(row: SupplierReturnEntity): Long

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

    @Query("SELECT * FROM supply_documents WHERE id = :id")
    protected abstract suspend fun document(id: Long): SupplyDocumentEntity?

    @Query("SELECT * FROM supply_items WHERE documentId = :docId ORDER BY id")
    protected abstract suspend fun itemsOf(docId: Long): List<SupplyItemEntity>

    /** Сколько раз движение уже было отменено встречной записью. */
    @Query("SELECT COUNT(*) FROM stock_movements WHERE type = 'SUPPLY_CANCEL' AND refId = :movementId")
    protected abstract suspend fun cancelledCount(movementId: Long): Int

    @Query("UPDATE supply_documents SET cancelled = 1 WHERE id = :id")
    protected abstract suspend fun markDocumentCancelled(id: Long)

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

    /**
     * Документ поступления из нескольких позиций. Всё или ничего: одна транзакция.
     * Цена за штуку; если она отличается от текущей закупочной, пишется история цен.
     */
    @Transaction
    open suspend fun recordSupplyDocument(
        supplierName: String,
        comment: String,
        lines: List<SupplyLineInput>,
        nowMs: Long,
    ): Long {
        require(lines.isNotEmpty()) { "Добавьте хотя бы одну позицию" }
        val resolved = lines.map { line ->
            val p = product(line.productId) ?: throw IllegalArgumentException("Товар не найден")
            require(!p.archived) { "Товар «${p.name}» в архиве" }
            require(line.priceKzt >= 0) { "Цена не может быть отрицательной" }
            val pieces = StockLedger.piecesFromPacks(line.packs, p.piecesPerPack)
            require(pieces > 0) { "Количество по «${p.name}» должно быть больше нуля" }
            Triple(line, p, pieces)
        }
        val total = resolved.sumOf { (line, _, pieces) -> pieces.toLong() * line.priceKzt }
        val docId = insertSupplyDocument(
            SupplyDocumentEntity(
                createdAtEpochMs = nowMs,
                supplierName = supplierName,
                totalKzt = total,
                cancelled = false,
                comment = comment,
            )
        )
        for ((line, p, pieces) in resolved) {
            val movementId = insertMovement(
                StockMovementEntity(
                    productId = p.id,
                    type = MovementType.SUPPLY.name,
                    delta = pieces,
                    createdAtEpochMs = nowMs,
                    refId = docId,
                    comment = "${line.packs} уп. × ${p.piecesPerPack} шт.",
                )
            )
            insertSupplyItem(
                SupplyItemEntity(
                    documentId = docId,
                    productId = p.id,
                    packs = line.packs,
                    pieces = pieces,
                    priceKzt = line.priceKzt,
                    lineTotalKzt = pieces.toLong() * line.priceKzt,
                    movementId = movementId,
                )
            )
            if (line.priceKzt != p.purchasePriceKzt) {
                insertPriceHistory(
                    PriceHistoryEntity(
                        productId = p.id,
                        oldPriceKzt = p.purchasePriceKzt,
                        priceKzt = line.priceKzt,
                        changedAtEpochMs = nowMs,
                        documentId = docId,
                    )
                )
            }
            setPurchasePrice(p.id, line.priceKzt)
            setLastSupply(p.id, nowMs)
        }
        return docId
    }

    /**
     * Отмена всего документа: по каждой позиции — встречное движение. Исходные записи остаются.
     * Отмена невозможна, если часть товара из поставки уже продана.
     */
    @Transaction
    open suspend fun cancelSupplyDocument(docId: Long, nowMs: Long) {
        val doc = document(docId) ?: throw IllegalArgumentException("Поставка не найдена")
        require(!doc.cancelled) { "Поставка уже отменена" }
        val items = itemsOf(docId)
        for (item in items) {
            require(cancelledCount(item.movementId) == 0) { "Часть позиций уже отменена" }
            val available = balance(item.productId)
            if (available < item.pieces) throw InsufficientStockException(item.productId, available, item.pieces)
        }
        for (item in items) {
            insertMovement(
                StockMovementEntity(
                    productId = item.productId,
                    type = MovementType.SUPPLY_CANCEL.name,
                    delta = -item.pieces,
                    createdAtEpochMs = nowMs,
                    refId = item.movementId,
                    comment = "отмена поставки №$docId",
                )
            )
        }
        markDocumentCancelled(docId)
    }

    /** Быстрая поставка одной позицией: тоже оформляется документом. */
    @Transaction
    open suspend fun recordQuickSupply(productId: Long, packs: Int, priceKzt: Long, nowMs: Long): Long =
        recordSupplyDocument(
            supplierName = "",
            comment = "",
            lines = listOf(SupplyLineInput(productId, packs, priceKzt)),
            nowMs = nowMs,
        )

    /** Отмена поступления без документа (записи до версии 3). */
    @Transaction
    open suspend fun cancelSupply(movementId: Long, nowMs: Long): Long {
        val original = movement(movementId) ?: throw IllegalArgumentException("Движение не найдено")
        require(original.type == MovementType.SUPPLY.name) { "Отменить можно только поставку" }
        require(original.refId == null) { "Поставка оформлена документом: отменяйте её целиком" }
        require(cancelledCount(movementId) == 0) { "Поставка уже отменена" }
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

    /** Списание с причиной, комментарием и фото. Остаток не может уйти в минус. */
    @Transaction
    open suspend fun recordWriteOff(
        productId: Long,
        quantity: Int,
        reason: String,
        comment: String,
        photoPath: String?,
        nowMs: Long,
    ): Long {
        require(quantity > 0) { "Количество должно быть больше нуля" }
        product(productId) ?: throw IllegalArgumentException("Товар не найден")
        val available = balance(productId)
        if (available < quantity) throw InsufficientStockException(productId, available, quantity)
        val movementId = insertMovement(
            StockMovementEntity(
                productId = productId,
                type = MovementType.WRITE_OFF.name,
                delta = -quantity,
                createdAtEpochMs = nowMs,
                comment = reason,
            )
        )
        return insertWriteOff(
            WriteOffEntity(
                productId = productId,
                quantity = quantity,
                reason = reason,
                comment = comment,
                photoPath = photoPath,
                createdAtEpochMs = nowMs,
                movementId = movementId,
            )
        )
    }

    /** Возврат товара поставщику: уменьшает склад, сумма — по закупочной цене. */
    @Transaction
    open suspend fun recordSupplierReturn(
        productId: Long,
        quantity: Int,
        supplierName: String,
        reason: String,
        nowMs: Long,
    ): Long {
        require(quantity > 0) { "Количество должно быть больше нуля" }
        val p = product(productId) ?: throw IllegalArgumentException("Товар не найден")
        val available = balance(productId)
        if (available < quantity) throw InsufficientStockException(productId, available, quantity)
        val movementId = insertMovement(
            StockMovementEntity(
                productId = productId,
                type = MovementType.SUPPLIER_RETURN.name,
                delta = -quantity,
                createdAtEpochMs = nowMs,
                comment = "возврат поставщику: $reason",
            )
        )
        return insertSupplierReturn(
            SupplierReturnEntity(
                productId = productId,
                quantity = quantity,
                supplierName = supplierName,
                reason = reason,
                createdAtEpochMs = nowMs,
                movementId = movementId,
                amountKzt = quantity.toLong() * p.purchasePriceKzt,
            )
        )
    }
}
