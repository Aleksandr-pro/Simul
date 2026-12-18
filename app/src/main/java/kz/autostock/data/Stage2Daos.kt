package kz.autostock.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Строка приходного документа с названием товара. */
data class SupplyItemRow(
    val id: Long,
    val documentId: Long,
    val productName: String,
    val packs: Int,
    val pieces: Int,
    val priceKzt: Long,
    val lineTotalKzt: Long,
)

/** Позиция, которую вводят в форме поставки (до записи в базу). */
data class SupplyLineInput(val productId: Long, val packs: Int, val priceKzt: Long)

data class WriteOffRow(
    val id: Long,
    val productName: String,
    val quantity: Int,
    val reason: String,
    val comment: String,
    val photoPath: String?,
    val createdAtEpochMs: Long,
)

data class SupplierReturnRow(
    val id: Long,
    val productName: String,
    val quantity: Int,
    val supplierName: String,
    val reason: String,
    val createdAtEpochMs: Long,
    val amountKzt: Long,
)

data class PriceHistoryRow(
    val id: Long,
    val productName: String,
    val oldPriceKzt: Long,
    val priceKzt: Long,
    val changedAtEpochMs: Long,
    val documentId: Long,
)

@Dao
interface SupplyQueryDao {
    @Query("SELECT * FROM supply_documents WHERE id = :id")
    suspend fun getDocument(id: Long): SupplyDocumentEntity?

    @Query(
        """
        SELECT i.id AS id, i.documentId AS documentId, p.name AS productName, i.packs AS packs,
               i.pieces AS pieces, i.priceKzt AS priceKzt, i.lineTotalKzt AS lineTotalKzt
        FROM supply_items i JOIN products p ON p.id = i.productId
        WHERE i.documentId = :docId ORDER BY i.id
        """
    )
    suspend fun getItems(docId: Long): List<SupplyItemRow>

    @Query(
        """
        SELECT h.id AS id, p.name AS productName, h.oldPriceKzt AS oldPriceKzt, h.priceKzt AS priceKzt,
               h.changedAtEpochMs AS changedAtEpochMs, h.documentId AS documentId
        FROM price_history h JOIN products p ON p.id = h.productId
        ORDER BY h.changedAtEpochMs DESC, h.id DESC
        """
    )
    fun observePriceHistory(): Flow<List<PriceHistoryRow>>

    @Query("SELECT * FROM supply_documents ORDER BY createdAtEpochMs DESC, id DESC")
    fun observeDocuments(): Flow<List<SupplyDocumentEntity>>

    @Query(
        """
        SELECT i.id AS id, i.documentId AS documentId, p.name AS productName, i.packs AS packs,
               i.pieces AS pieces, i.priceKzt AS priceKzt, i.lineTotalKzt AS lineTotalKzt
        FROM supply_items i JOIN products p ON p.id = i.productId
        WHERE i.documentId = :docId
        ORDER BY i.id
        """
    )
    fun observeItems(docId: Long): Flow<List<SupplyItemRow>>
}

@Dao
interface WriteOffDao {
    @Query(
        """
        SELECT w.id AS id, p.name AS productName, w.quantity AS quantity, w.reason AS reason,
               w.comment AS comment, w.photoPath AS photoPath, w.createdAtEpochMs AS createdAtEpochMs
        FROM write_offs w JOIN products p ON p.id = w.productId
        ORDER BY w.createdAtEpochMs DESC, w.id DESC
        """
    )
    fun observeAll(): Flow<List<WriteOffRow>>
}

@Dao
interface SupplierReturnDao {
    @Query(
        """
        SELECT r.id AS id, p.name AS productName, r.quantity AS quantity, r.supplierName AS supplierName,
               r.reason AS reason, r.createdAtEpochMs AS createdAtEpochMs, r.amountKzt AS amountKzt
        FROM supplier_returns r JOIN products p ON p.id = r.productId
        ORDER BY r.createdAtEpochMs DESC, r.id DESC
        """
    )
    fun observeAll(): Flow<List<SupplierReturnRow>>
}
