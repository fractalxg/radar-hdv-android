package com.example.rpgoverlay.service.overlay

import android.content.Context
import android.content.SharedPreferences
import com.example.rpgoverlay.domain.Area
import com.google.gson.Gson
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

internal class AreaStore(context: Context) {
    private val prefs = context.getSharedPreferences("radar_areas", Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load() = gson.fromJson(prefs.getString("areas","[]"), Array<Area>::class.java).toList()

    fun save(areas: List<Area>) = prefs.edit().putString("areas",gson.toJson(areas)).apply()

    val changes = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "areas") trySend(load())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(load())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
