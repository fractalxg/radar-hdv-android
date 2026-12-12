package com.example.rpgoverlay.service.overlay

import android.content.Context
import com.example.rpgoverlay.domain.VisualReference
import com.google.gson.Gson

internal class ReferenceStore(context: Context) {
    private val prefs = context.getSharedPreferences("radar_references",Context.MODE_PRIVATE)
    private val gson = Gson()
    private val cache = mutableMapOf<String,VisualReference>()

    operator fun get(id: String): VisualReference? {
        cache[id]?.let { return it }
        val json = prefs.getString(id,null) ?: return null
        return gson.fromJson(json,VisualReference::class.java).also { cache[id] = it }
    }

    fun put(id: String, reference: VisualReference?) {
        if (reference == null) {
            cache.remove(id)
            prefs.edit().remove(id).apply()
        } else {
            cache[id] = reference
            prefs.edit().putString(id,gson.toJson(reference)).apply()
        }
    }
}
