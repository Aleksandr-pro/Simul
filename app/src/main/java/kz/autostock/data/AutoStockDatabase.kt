package kz.autostock.data

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Единственное место хранения данных — локальная база на телефоне.
 * Схема версионируется: при изменении таблиц увеличивайте version и добавляйте миграцию,
 * иначе обновление приложения может потерять данные.
 */
@Database(
    entities = [
        ProductEntity::class,
        StockMovementEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        SupplyDocumentEntity::class,
        SupplyItemEntity::class,
        PriceHistoryEntity::class,
        WriteOffEntity::class,
        SupplierReturnEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AutoStockDatabase : RoomDatabase() {
    abstract fun products(): ProductDao
    abstract fun movements(): MovementDao
    abstract fun operations(): OperationsDao
    abstract fun sales(): SalesDao
    abstract fun supplyQueries(): SupplyQueryDao
    abstract fun writeOffs(): WriteOffDao
    abstract fun supplierReturns(): SupplierReturnDao

    companion object {
        const val NAME = "autostock.db"
    }
}
