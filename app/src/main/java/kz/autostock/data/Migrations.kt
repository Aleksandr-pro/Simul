package kz.autostock.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Схема v1 → v2: новые поля карточки товара. Данные существующих товаров и журнал сохраняются.
 * Любое будущее изменение таблиц — новая миграция, а не пересоздание базы.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE products ADD COLUMN unit TEXT NOT NULL DEFAULT 'шт'")
        db.execSQL("ALTER TABLE products ADD COLUMN family TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN variantLabel TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT")
        db.execSQL("ALTER TABLE products ADD COLUMN storageLocation TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN supplierName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN specs TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN note TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN photoPaths TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE products ADD COLUMN lastSupplyAtEpochMs INTEGER")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_products_barcode ON products (barcode)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_products_family ON products (family)")
    }
}

/** Схема v2 → v3: документы поставок, позиции, история цен, списания, возвраты поставщику. */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `supply_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`createdAtEpochMs` INTEGER NOT NULL, `supplierName` TEXT NOT NULL, `totalKzt` INTEGER NOT NULL, " +
                "`cancelled` INTEGER NOT NULL, `comment` TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `supply_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`documentId` INTEGER NOT NULL, `productId` INTEGER NOT NULL, `packs` INTEGER NOT NULL, " +
                "`pieces` INTEGER NOT NULL, `priceKzt` INTEGER NOT NULL, `lineTotalKzt` INTEGER NOT NULL, " +
                "`movementId` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `price_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`productId` INTEGER NOT NULL, `oldPriceKzt` INTEGER NOT NULL, `priceKzt` INTEGER NOT NULL, `changedAtEpochMs` INTEGER NOT NULL, " +
                "`documentId` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `write_offs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`productId` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, `reason` TEXT NOT NULL, " +
                "`comment` TEXT NOT NULL, `photoPath` TEXT, `createdAtEpochMs` INTEGER NOT NULL, " +
                "`movementId` INTEGER NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `supplier_returns` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`productId` INTEGER NOT NULL, `quantity` INTEGER NOT NULL, `supplierName` TEXT NOT NULL, " +
                "`reason` TEXT NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, `movementId` INTEGER NOT NULL, " +
                "`amountKzt` INTEGER NOT NULL)"
        )
    }
}
