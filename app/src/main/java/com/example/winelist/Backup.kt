package com.example.winelist

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Full backup: a ZIP with "wines.json" (all fields) and "photos/<file>.jpg" (all photos).
 * Restoring replaces everything currently in the app.
 */
object Backup {

    /** Writes the backup, returns the number of photos included. */
    fun write(wines: List<Wine>, out: OutputStream): Int {
        val photoFiles = linkedMapOf<String, File>()
        val arr = JSONArray()
        for (w in wines) {
            val o = JSONObject()
                .put("name", w.name)
                .put("rating", w.rating)
                .put("type", w.type)
                .put("country", w.country)
                .put("shop", w.shop)
            val f = w.photo?.let { File(it) }?.takeIf { it.exists() }
            if (f != null) {
                photoFiles[f.name] = f
                o.put("photo", f.name)
            } else {
                o.put("photo", JSONObject.NULL)
            }
            arr.put(o)
        }
        val root = JSONObject().put("app", "WineList").put("version", 1).put("wines", arr)

        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("wines.json"))
            zip.write(root.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for ((name, file) in photoFiles) {
                zip.putNextEntry(ZipEntry("photos/$name"))
                FileInputStream(file).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return photoFiles.size
    }

    /**
     * Reads a backup and stores its photos in the app's photo folder.
     * Returns the wines (not yet in the database). Throws if the file is not a valid backup.
     */
    fun read(ctx: Context, input: InputStream): List<Wine> {
        val dir = File(ctx.filesDir, "photos").apply { mkdirs() }
        val extracted = mutableMapOf<String, String>()   // name in zip -> new file path
        var json: String? = null
        try {
            ZipInputStream(input).use { zip ->
                var e = zip.nextEntry
                while (e != null) {
                    val n = e.name
                    if (!e.isDirectory) {
                        if (n == "wines.json") {
                            json = zip.readBytes().toString(Charsets.UTF_8)
                        } else if (n.startsWith("photos/")) {
                            val dest = File(dir, "${UUID.randomUUID()}.jpg")
                            FileOutputStream(dest).use { zip.copyTo(it) }
                            extracted[File(n).name] = dest.absolutePath
                        }
                    }
                    zip.closeEntry()
                    e = zip.nextEntry
                }
            }
            val text = json ?: throw IllegalArgumentException("wines.json not found")
            val arr = JSONObject(text).getJSONArray("wines")
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Wine(
                    name = o.getString("name"),
                    rating = o.optInt("rating", 0).coerceIn(0, 5),
                    type = o.optString("type", ""),
                    photo = if (o.isNull("photo")) null else extracted[o.getString("photo")],
                    country = o.optString("country", ""),
                    shop = o.optString("shop", "")
                )
            }
        } catch (e: Exception) {
            extracted.values.forEach { File(it).delete() }   // don't leave half-restored photos behind
            throw e
        }
    }
}
