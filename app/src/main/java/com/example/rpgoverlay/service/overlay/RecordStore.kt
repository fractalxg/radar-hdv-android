package com.example.rpgoverlay.service.overlay

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.rpgoverlay.domain.*
import java.text.DateFormat
import java.util.Date

internal data class SavedRecord(val body: String, val item: ByteArray?, val ingredients: ByteArray?)

internal class RecordStore(context: Context) : SQLiteOpenHelper(context,"radar_records.db",null,2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE records (
            id INTEGER PRIMARY KEY, area TEXT NOT NULL, signature TEXT NOT NULL,
            saved INTEGER NOT NULL, body TEXT NOT NULL, searchable TEXT NOT NULL,
            item BLOB, ingredients BLOB, UNIQUE(area,signature))""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE records ADD COLUMN item BLOB")
            db.execSQL("ALTER TABLE records ADD COLUMN ingredients BLOB")
        }
    }

    fun save(root: Area, fields: List<RecordedField>, item: ByteArray?, ingredients: ByteArray?): Boolean {
        val body = root.name + "\n" + fields.joinToString("\n") { it.label + " · " + it.value }
        val values = ContentValues().apply {
            put("item",item)
            put("ingredients",ingredients)
            put("area",root.id)
            put("signature",fingerprint(fields))
            put("saved",System.currentTimeMillis())
            put("body",body)
            put("searchable",body.lowercase())
        }
        return writableDatabase.insertWithOnConflict("records",null,values,SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun search(query: String, offset: Int): List<SavedRecord> {
        val date = DateFormat.getDateTimeInstance()
        return readableDatabase.rawQuery(
            "SELECT saved,body,item,ingredients FROM records WHERE instr(searchable,?)>0 ORDER BY id DESC LIMIT 6 OFFSET ?",
            arrayOf(query.trim().lowercase(),offset.toString())
        ).use { rows ->
            buildList {
                while (rows.moveToNext()) add(SavedRecord(
                    date.format(Date(rows.getLong(0))) + "\n" + rows.getString(1),
                    if (rows.isNull(2)) null else rows.getBlob(2),
                    if (rows.isNull(3)) null else rows.getBlob(3)))
            }
        }
    }
}
