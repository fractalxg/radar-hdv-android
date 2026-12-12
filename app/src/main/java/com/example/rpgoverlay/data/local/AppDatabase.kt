package com.example.rpgoverlay.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.rpgoverlay.data.local.dao.MarketDao
import com.example.rpgoverlay.data.local.entity.MarketItemEntity
import com.example.rpgoverlay.data.local.entity.MarketListingEntity
import com.example.rpgoverlay.data.local.entity.MarketPriceEntity

@Database(
    entities = [
        MarketItemEntity::class,
        MarketPriceEntity::class,
        MarketListingEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun marketDao(): MarketDao

    companion object {
        private const val DATABASE_NAME = "rpg_overlay_dofus.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}