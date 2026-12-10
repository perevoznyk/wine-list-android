package com.example.winelist

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.TextPaint
import android.text.TextUtils
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.cos
import kotlin.math.sin

/** PDF generation (also used for printing). Photos are included in the PDF. */
object PdfExporter {
    private const val W = 595   // A4 in points
    private const val H = 842
    private const val M = 40
    private const val ROW = 80

    private fun paint(size: Float, bold: Boolean = false, italic: Boolean = false, color: Int = 0xFF000000.toInt()) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(
                Typeface.DEFAULT,
                when {
                    bold -> Typeface.BOLD
                    italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
            )
        }

    fun write(wines: List<Wine>, out: OutputStream) {
        val doc = PdfDocument()
        val title = paint(22f, bold = true)
        val namePaint = paint(15f, bold = true)
        val typePaint = paint(11f, italic = true, color = 0xFF555555.toInt())
        val red = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB71C1C.toInt() }
        val grey = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD0D0D0.toInt() }
        val line = Paint().apply { color = 0xFFDDDDDD.toInt(); strokeWidth = 1f }

        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
        var c = page.canvas
        var y = M.toFloat()
        c.drawText("Wine list", M.toFloat(), y + 18, title)
        y += 44

        for (w in wines) {
            if (y + ROW > H - M) {
                doc.finishPage(page)
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
                c = page.canvas
                y = M.toFloat()
            }
            val cx = M + 32f
            val cy = y + ROW / 2f
            val thumb = w.photo?.let { Images.thumb(it, 128) }
            if (thumb != null) {
                c.save()
                c.clipPath(Path().apply { addCircle(cx, cy, 32f, Path.Direction.CW) })
                c.drawBitmap(thumb, null, RectF(cx - 32, cy - 32, cx + 32, cy + 32), null)
                c.restore()
            } else {
                c.drawCircle(cx, cy, 32f, grey)
            }
            val tx = M + 84f
            val name = TextUtils.ellipsize(w.name, namePaint, W - M - tx, TextUtils.TruncateAt.END).toString()
            c.drawText(name, tx, y + 26, namePaint)
            for (i in 0 until 5) drawStar(c, tx + 8 + i * 20f, y + 42, 8f, if (i < w.rating) red else grey)
            val info = listOf(w.type, w.country, w.shop).filter { it.isNotBlank() }.joinToString(" · ")
            c.drawText(TextUtils.ellipsize(info, typePaint, W - M - tx, TextUtils.TruncateAt.END).toString(), tx, y + 68, typePaint)
            c.drawLine(M.toFloat(), y + ROW, (W - M).toFloat(), y + ROW, line)
            y += ROW
        }
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }

    private fun drawStar(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) {
        val path = Path()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else r * 0.4f
            val a = Math.PI / 5 * i - Math.PI / 2
            val x = (cx + rad * cos(a)).toFloat()
            val y = (cy + rad * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(path, p)
    }

    /** Sends an already generated PDF file to the Android print dialog. */
    fun print(ctx: Context, file: File) {
        val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print("Wine list", object : PrintDocumentAdapter() {
            override fun onLayout(
                old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?,
                cb: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(
                    PrintDocumentInfo.Builder("wine-list.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build(),
                    true
                )
            }

            override fun onWrite(
                pages: Array<out PageRange>?, dest: ParcelFileDescriptor,
                cancel: CancellationSignal?, cb: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { i ->
                        FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) }
                    }
                    cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    cb.onWriteFailed(e.message)
                }
            }
        }, null)
    }
}

/** CSV export/import (no images). Columns: name,rating,type,country,shop (last two optional on import) */
object Csv {

    fun write(wines: List<Wine>): String {
        val sb = StringBuilder("\uFEFF")   // BOM so Excel shows accents (ã, é...) correctly
        sb.append("name,rating,type,country,shop\r\n")
        for (w in wines) {
            sb.append(esc(w.name)).append(',').append(w.rating).append(',').append(esc(w.type))
                .append(',').append(esc(w.country)).append(',').append(esc(w.shop)).append("\r\n")
        }
        return sb.toString()
    }

    private fun esc(s: String): String =
        if (s.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' })
            "\"" + s.replace("\"", "\"\"") + "\""
        else s

    fun parse(raw: String): List<Wine> {
        val text = raw.removePrefix("\uFEFF")
        val first = text.lineSequence().firstOrNull().orEmpty()
        val delim = if (first.count { it == ';' } > first.count { it == ',' }) ';' else ','

        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { sb.append('"'); i++ } else inQuotes = false
                } else sb.append(ch)
            } else when (ch) {
                '"' -> inQuotes = true
                delim -> { row.add(sb.toString()); sb.clear() }
                '\r' -> {}
                '\n' -> { row.add(sb.toString()); sb.clear(); rows.add(row); row = mutableListOf() }
                else -> sb.append(ch)
            }
            i++
        }
        if (sb.isNotEmpty() || row.isNotEmpty()) { row.add(sb.toString()); rows.add(row) }

        return rows.withIndex().mapNotNull { (idx, r) ->
            val name = r.getOrNull(0)?.trim().orEmpty()
            if (name.isBlank() || (idx == 0 && name.equals("name", true))) return@mapNotNull null
            val rating = r.getOrNull(1)?.trim()?.toDoubleOrNull()?.toInt()?.coerceIn(0, 5) ?: 0
            val type = r.getOrNull(2)?.trim().orEmpty()
            val country = r.getOrNull(3)?.trim().orEmpty()
            val shop = r.getOrNull(4)?.trim().orEmpty()
            Wine(name = name, rating = rating, type = type, photo = null, country = country, shop = shop)
        }
    }
}

/** ZIP of all wine photos, each file named after its wine. */
object PhotoZip {

    private fun safeName(s: String): String =
        s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimEnd('.').take(100).ifBlank { "wine" }

    /** Returns the number of photos written. */
    fun write(wines: List<Wine>, out: OutputStream): Int {
        val used = mutableSetOf<String>()
        var count = 0
        java.util.zip.ZipOutputStream(out).use { zip ->
            for (w in wines) {
                val file = w.photo?.let { File(it) }?.takeIf { it.exists() } ?: continue
                val base = safeName(w.name)
                var name = "$base.jpg"
                var n = 2
                while (!used.add(name.lowercase())) name = "$base ($n).jpg".also { n++ }
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                FileInputStream(file).use { it.copyTo(zip) }
                zip.closeEntry()
                count++
            }
        }
        return count
    }
}
