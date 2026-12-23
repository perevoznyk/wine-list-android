package com.example.winelist

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Wine(
    val id: Long = 0,
    val name: String,
    val rating: Int,      // 0..5 stars
    val type: String,     // e.g. "Red Wine"
    val photo: String?,   // absolute path of the photo file, or null
    val country: String = "",
    val shop: String = ""
)

class WineDb(ctx: Context) : SQLiteOpenHelper(ctx, "wines.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE wines(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "rating INTEGER NOT NULL DEFAULT 0, " +
                "type TEXT NOT NULL DEFAULT '', " +
                "photo TEXT, " +
                "country TEXT NOT NULL DEFAULT '', " +
                "shop TEXT NOT NULL DEFAULT '')"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE wines ADD COLUMN country TEXT NOT NULL DEFAULT ''")
        if (oldVersion < 3) db.execSQL("ALTER TABLE wines ADD COLUMN shop TEXT NOT NULL DEFAULT ''")
    }

    fun all(): List<Wine> {
        val list = mutableListOf<Wine>()
        readableDatabase.rawQuery("SELECT id,name,rating,type,photo,country,shop FROM wines", null).use { c ->
            while (c.moveToNext()) {
                list += Wine(
                    c.getLong(0), c.getString(1), c.getInt(2), c.getString(3), c.getString(4),
                    c.getString(5) ?: "", c.getString(6) ?: ""
                )
            }
        }
        return list
    }

    private fun values(w: Wine) = ContentValues().apply {
        put("name", w.name)
        put("rating", w.rating)
        put("type", w.type)
        put("photo", w.photo)
        put("country", w.country)
        put("shop", w.shop)
    }

    fun insert(w: Wine): Long = writableDatabase.insert("wines", null, values(w))

    fun update(w: Wine) {
        writableDatabase.update("wines", values(w), "id=?", arrayOf(w.id.toString()))
    }

    /** Replaces the whole table with the given wines (used by restore). */
    fun replaceAll(list: List<Wine>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("wines", null, null)
            for (w in list) db.insert("wines", null, values(w.copy(id = 0)))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun delete(id: Long) {
        writableDatabase.delete("wines", "id=?", arrayOf(id.toString()))
    }
}
