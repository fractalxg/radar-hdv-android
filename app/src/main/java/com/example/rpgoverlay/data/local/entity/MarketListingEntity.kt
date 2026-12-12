package com.example.rpgoverlay.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "market_listings",
    indices = [
        Index(value = ["itemId"]),
        Index(value = ["precoKamas"])
    ]
)
data class MarketListingEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val itemId: Long,
    val nomeItem: String,
    val precoKamas: Long,
    val statsJson: String,
    val qualidadePercentual: Float = 0f,
    val atualizadoEm: Long = System.currentTimeMillis()
)