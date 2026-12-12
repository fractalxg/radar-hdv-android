package com.example.rpgoverlay.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.rpgoverlay.data.local.entity.MarketItemEntity
import com.example.rpgoverlay.data.local.entity.MarketListingEntity
import com.example.rpgoverlay.data.local.entity.MarketPriceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MarketDao {
    @Query("SELECT DISTINCT itemId FROM market_listings")
    fun listedItems(): Flow<List<Long>>

    @Query("SELECT * FROM market_listings WHERE itemId = :id ORDER BY precoKamas")
    fun listings(id: Long): Flow<List<MarketListingEntity>>

    @Query("SELECT * FROM market_prices WHERE itemId = :id ORDER BY dataHora DESC LIMIT 30")
    fun prices(id: Long): Flow<List<MarketPriceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: MarketItemEntity)

    @Delete
    suspend fun deleteItem(item: MarketItemEntity)

    @Query("SELECT * FROM market_items ORDER BY atualizadoEm DESC")
    fun getAllItemsFlow(): Flow<List<MarketItemEntity>>

    @Query("SELECT * FROM market_items ORDER BY atualizadoEm DESC")
    suspend fun getAllItems(): List<MarketItemEntity>

    @Query("SELECT * FROM market_items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: Long): MarketItemEntity?

    @Query("SELECT * FROM market_items WHERE LOWER(nome) = LOWER(:nome) LIMIT 1")
    suspend fun getItemByExactName(nome: String): MarketItemEntity?

    @Query("SELECT COUNT(*) FROM market_items")
    suspend fun countItems(): Int

    @Insert
    suspend fun insertPrices(prices: List<MarketPriceEntity>)

    @Query("SELECT * FROM market_prices WHERE itemId = :itemId ORDER BY dataHora DESC LIMIT 30")
    suspend fun getRecentPrices(itemId: Long): List<MarketPriceEntity>

    @Query("DELETE FROM market_prices WHERE itemId = :itemId")
    suspend fun deletePricesForItem(itemId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertListing(listing: MarketListingEntity): Long

    @Query("SELECT * FROM market_listings WHERE itemId = :itemId ORDER BY precoKamas ASC, atualizadoEm DESC")
    suspend fun getListingsForItem(itemId: Long): List<MarketListingEntity>

    @Query("DELETE FROM market_listings WHERE id = :listingId")
    suspend fun deleteListingById(listingId: Long)

    @Query("DELETE FROM market_listings WHERE itemId = :itemId")
    suspend fun deleteListingsForItem(itemId: Long)
}