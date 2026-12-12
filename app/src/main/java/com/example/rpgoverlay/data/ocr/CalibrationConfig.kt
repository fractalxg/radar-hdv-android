package com.example.rpgoverlay.data.ocr

import android.content.Context

enum class CalibrationTarget(val label: String) {
    ICON("Ícone"),
    HDV("HDV"),
    STATS("Efeitos"),
    LIST("Lista"),
    PRICES("Preços")
}

data class CalibrationConfig(
    val hdvLeftOffset: Int = 0,
    val hdvTopOffset: Int = 0,
    val hdvRightOffset: Int = 0,
    val hdvBottomOffset: Int = 0,
    val iconOffsetX: Int = 0,
    val iconOffsetY: Int = 0,
    val iconWidthOffset: Int = 0,
    val iconHeightOffset: Int = 0,
    val statsLeftOffset: Int = 0,
    val statsTopOffset: Int = 0,
    val statsRightOffset: Int = 0,
    val statsBottomOffset: Int = 0,
    val listIconOffsetX: Int = 0,
    val listIconOffsetY: Int = 0,
    val listIconSizeOffset: Int = 0,
    val listBottomOffset: Int = 0,
    val pricesTopOffset: Int = 0,
    val pricesBottomOffset: Int = 0,
    val pricesKamasMinXOffset: Int = 0
) {
    companion object {
        private const val PREFS = "calibration_config"

        fun load(context: Context): CalibrationConfig {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return CalibrationConfig(
                hdvLeftOffset = p.getInt("hdv_l", 0),
                hdvTopOffset = p.getInt("hdv_t", 0),
                hdvRightOffset = p.getInt("hdv_r", 0),
                hdvBottomOffset = p.getInt("hdv_b", 0),
                iconOffsetX = p.getInt("icon_x", 0),
                iconOffsetY = p.getInt("icon_y", 0),
                iconWidthOffset = p.getInt("icon_w", 0),
                iconHeightOffset = p.getInt("icon_h", 0),
                statsLeftOffset = p.getInt("stats_l", 0),
                statsTopOffset = p.getInt("stats_t", 0),
                statsRightOffset = p.getInt("stats_r", 0),
                statsBottomOffset = p.getInt("stats_b", 0),
                listIconOffsetX = p.getInt("list_ix", 0),
                listIconOffsetY = p.getInt("list_iy", 0),
                listIconSizeOffset = p.getInt("list_isize", 0),
                listBottomOffset = p.getInt("list_b", 0),
                pricesTopOffset = p.getInt("prices_t", 0),
                pricesBottomOffset = p.getInt("prices_b", 0),
                pricesKamasMinXOffset = p.getInt("prices_kx", 0)
            )
        }

        fun save(context: Context, cfg: CalibrationConfig) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("hdv_l", cfg.hdvLeftOffset)
                .putInt("hdv_t", cfg.hdvTopOffset)
                .putInt("hdv_r", cfg.hdvRightOffset)
                .putInt("hdv_b", cfg.hdvBottomOffset)
                .putInt("icon_x", cfg.iconOffsetX)
                .putInt("icon_y", cfg.iconOffsetY)
                .putInt("icon_w", cfg.iconWidthOffset)
                .putInt("icon_h", cfg.iconHeightOffset)
                .putInt("stats_l", cfg.statsLeftOffset)
                .putInt("stats_t", cfg.statsTopOffset)
                .putInt("stats_r", cfg.statsRightOffset)
                .putInt("stats_b", cfg.statsBottomOffset)
                .putInt("list_ix", cfg.listIconOffsetX)
                .putInt("list_iy", cfg.listIconOffsetY)
                .putInt("list_isize", cfg.listIconSizeOffset)
                .putInt("list_b", cfg.listBottomOffset)
                .putInt("prices_t", cfg.pricesTopOffset)
                .putInt("prices_b", cfg.pricesBottomOffset)
                .putInt("prices_kx", cfg.pricesKamasMinXOffset)
                .apply()
        }

        fun reset(context: Context): CalibrationConfig {
            val empty = CalibrationConfig()
            save(context, empty)
            return empty
        }
    }
}