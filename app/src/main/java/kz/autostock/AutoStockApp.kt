package kz.autostock

import android.app.Application
import androidx.room.Room
import kz.autostock.data.AutoStockDatabase
import kz.autostock.data.MIGRATION_1_2
import kz.autostock.data.MIGRATION_2_3
import kz.autostock.data.MIGRATION_3_4

class AutoStockApp : Application() {
    val db: AutoStockDatabase by lazy {
        Room.databaseBuilder(this, AutoStockDatabase::class.java, AutoStockDatabase.NAME)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }
}
