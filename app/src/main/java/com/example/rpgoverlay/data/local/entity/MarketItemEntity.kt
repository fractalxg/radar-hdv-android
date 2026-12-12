package com.example.rpgoverlay.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

data class BaseStatRange(
    val nome: String,
    val min: Int,
    val max: Int
)

data class UniqueStatValue(
    val nome: String,
    val valor: Int
)

@Entity(
    tableName = "market_items",
    indices = [Index(value = ["nome"]), Index(value = ["categoria"])]
)
data class MarketItemEntity(
    @PrimaryKey
    val id: Long,
    val nome: String,
    val categoria: String = "",
    val nivel: Int = 1,
    val imagePath: String = "",
    val baseStatsJson: String = "",
    val ultimoPrecoMinimo: Long = 0L,
    val ultimoPrecoMedio: Long = 0L,
    val atualizadoEm: Long = System.currentTimeMillis()
)