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
