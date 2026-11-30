package com.example.mobilepos.util

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Tiny receipt-style PDF: a narrow single page whose height fits its rows.
 * Uses Android's own PdfDocument, so no library is needed.
 */
class Receipt {
    private sealed interface Row
    private data class Text(val left: String, val right: String, val bold: Boolean, val size: Float, val center: Boolean) : Row
    private data object Line : Row

    private val rows = mutableListOf<Row>()

    fun title(s: String) = apply { rows += Text(s, "", true, 15f, true) }
    fun center(s: String) = apply { if (s.isNotBlank()) rows += Text(s, "", false, 9f, true) }
    fun row(left: String, right: String = "", bold: Boolean = false) = apply { rows += Text(left, right, bold, 10f, false) }
    fun line() = apply { rows += Line }

    /** Writes the PDF to the cache and returns a shareable content:// Uri. */
    fun save(context: Context, fileName: String): Uri {
        val width = 300
        val margin = 14f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Wrap left text that would run into the right column.
        val laidOut = rows.flatMap { r ->
            if (r !is Text) return@flatMap listOf(r)
            paint.textSize = r.size
            paint.typeface = if (r.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val avail = width - 2 * margin - (if (r.right.isEmpty()) 0f else paint.measureText(r.right) + 8)
            val parts = mutableListOf<String>()
            var rest = r.left
            while (rest.isNotEmpty()) {
                val n = paint.breakText(rest, true, avail, null).coerceAtLeast(1)
                parts += rest.take(n); rest = rest.drop(n)
            }
            if (parts.isEmpty()) parts += ""
            parts.mapIndexed { i, p -> r.copy(left = p, right = if (i == parts.lastIndex) r.right else "") }
        }

        val height = (margin * 2 + laidOut.sumOf { if (it is Text) (it.size * 1.6f).toDouble() else 10.0 }).toInt()
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, 1).create())
        val c = page.canvas
        var y = margin
        for (r in laidOut) {
            when (r) {
                is Line -> {
                    paint.strokeWidth = 0.6f
                    c.drawLine(margin, y + 4, width - margin, y + 4, paint)
                    y += 10
                }
                is Text -> {
                    paint.textSize = r.size
                    paint.typeface = if (r.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    y += r.size * 1.6f
                    if (r.center) {
                        c.drawText(r.left, (width - paint.measureText(r.left)) / 2, y - r.size * 0.4f, paint)
                    } else {
                        c.drawText(r.left, margin, y - r.size * 0.4f, paint)
                        if (r.right.isNotEmpty()) c.drawText(r.right, width - margin - paint.measureText(r.right), y - r.size * 0.4f, paint)
                    }
                }
            }
        }
        doc.finishPage(page)
        val dir = File(context.cacheDir, "pdf").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }
}

fun shareFile(context: Context, uri: Uri, mime: String = "application/pdf") {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/** Opens WhatsApp (or the browser) with a pre-filled message to [phone]. */
fun whatsApp(context: Context, phone: String, text: String) {
    // Pakistani numbers: 03xx... -> 923xx...
    val digits = phone.filter { it.isDigit() }.let { if (it.startsWith("0")) "92" + it.drop(1) else it }
    val uri = Uri.parse("https://wa.me/$digits?text=" + Uri.encode(text))
    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
}
