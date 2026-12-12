package com.example.rpgoverlay.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "market_prices",
    indices = [
        Index(value = ["itemId"]),
        Index(value = ["dataHora"])
    ]
)
data class MarketPriceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val itemId: Long,
    val quantidadeLote: Int, // 1, 10, 100 ou 1000
    val precoKamas: Long,
    val dataHora: Long = System.currentTimeMillis()
)