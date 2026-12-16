package kz.autostock

import android.app.Application
import androidx.room.Room
import kz.autostock.data.AutoStockDatabase

class AutoStockApp : Application() {
    val db: AutoStockDatabase by lazy {
        Room.databaseBuilder(this, AutoStockDatabase::class.java, AutoStockDatabase.NAME)
            .build()
    }
}
