package com.example.rpgoverlay.service.overlay

import android.content.Context
import com.example.rpgoverlay.domain.*
import com.google.gson.Gson
import java.util.UUID

internal class TrainingStore(context: Context) {
    private val prefs = context.getSharedPreferences("radar_training",Context.MODE_PRIVATE)
    private val gson = Gson()
    val rules = gson.fromJson(prefs.getString("rules","[]"),Array<TextRule>::class.java).toMutableList()
    private var engine = Extraction(rules)

    fun remove(id: String) {
        rules.removeAll { it.id == id }
        engine = Extraction(rules)
        val editor = prefs.edit().putString("rules",gson.toJson(rules))
        prefs.all.keys.filter { it.contains(":$id:") }.forEach { editor.remove(it) }
        editor.apply()
    }

    fun add(name: String, code: String): TextRule {
        val title = name.trim()
        require(title.isNotEmpty()) { "Informe o nome da regex." }
        require(rules.none { it.name.equals(title,true) }) { "Escolha outro nome para a regex." }
        val rule = TextRule(UUID.randomUUID().toString(),title,code)
        val updated = Extraction(rules + rule)
        rules.add(rule)
        engine = updated
        prefs.edit().putString("rules",gson.toJson(rules)).apply()
        return rule
    }

    fun evaluate(area: Area, raw: String): FieldValue = FieldValue(
        engine.extract(area,raw), prefs.getString(engine.key(area,raw),null)
    )

    fun applyCorrections(changes: List<Triple<Area,String,String?>>) {
        val editor = prefs.edit()
        for ((area,raw,value) in changes) {
            val key = engine.key(area,raw)
            if (value == null) editor.remove(key) else editor.putString(key,value)
        }
        editor.apply()
    }
}
