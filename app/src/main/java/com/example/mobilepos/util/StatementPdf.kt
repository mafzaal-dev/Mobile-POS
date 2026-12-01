package com.example.mobilepos.util

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * A4 account statement: header lines, then a table that wraps long details and continues
 * on new pages (repeating the column headings). Uses Android's built-in PdfDocument.
 */
class StatementPdf(private val headings: List<String>, private val showBalance: Boolean) {
    /** debit/credit/balance are already-formatted money strings ("" for none). */
    data class Line(val date: String, val details: String, val debit: String, val credit: String, val balance: String, val bold: Boolean = false)

    private val header = mutableListOf<Pair<String, Boolean>>() // text, isTitle
    private val lines = mutableListOf<Line>()
    private val footer = mutableListOf<Pair<String, String>>()

    fun title(s: String) = apply { header += s to true }
    fun info(s: String) = apply { if (s.isNotBlank()) header += s to false }
    fun line(l: Line) = apply { lines += l }
    fun total(label: String, value: String) = apply { footer += label to value }

    fun save(context: Context, fileName: String): Uri {
        val pageW = 595; val pageH = 842; val m = 36f
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val rule = Paint().apply { color = Color.LTGRAY; strokeWidth = 0.6f }
        val shade = Paint().apply { color = Color.rgb(232, 245, 240) }

        // Columns: date | details | debit | credit | balance (right-aligned money).
        val moneyW = 78f
        val dateW = 70f
        val moneyCols = if (showBalance) 3 else 2
        val detailsW = pageW - 2 * m - dateW - moneyCols * moneyW
        val xDate = m; val xDetails = m + dateW
        val rightEdges = (1..moneyCols).map { xDetails + detailsW + it * moneyW }

        val doc = PdfDocument()
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        var y = 0f

        fun wrap(s: String, p: Paint, width: Float): List<String> {
            val out = mutableListOf<String>()
            s.split("\n").forEach { para ->
                var rest = para
                while (rest.isNotEmpty()) {
                    var n = p.breakText(rest, true, width, null).coerceAtLeast(1)
                    if (n < rest.length) rest.lastIndexOf(' ', n).takeIf { it > 0 }?.let { n = it + 1 } // break at a space
                    out += rest.take(n).trimEnd(); rest = rest.drop(n)
                }
                if (para.isEmpty()) out += ""
            }
            return out
        }

        fun tableHeader() {
            val c = page.canvas
            c.drawRect(m, y - 11, pageW - m, y + 5, shade)
            c.drawText(headings[0], xDate + 2, y, bold)
            c.drawText(headings[1], xDetails + 2, y, bold)
            for (i in 0 until moneyCols) {
                val h = headings[2 + i]
                c.drawText(h, rightEdges[i] - 2 - bold.measureText(h), y, bold)
            }
            y += 16
        }

        fun newPage(withTableHeader: Boolean) {
            if (pageNo > 0) doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            y = m + 10
            page.canvas.drawText("$pageNo", pageW - m - text.measureText("$pageNo"), pageH - 20f, text)
            if (withTableHeader) tableHeader()
        }

        newPage(false)
        header.forEachIndexed { i, (s, isTitle) ->
            if (isTitle && i > 0) y += 10 // breathing room above a heading
            val p = if (isTitle) Paint(bold).apply { textSize = 15f } else text
            for (part in wrap(s, p, pageW - 2 * m)) { page.canvas.drawText(part, m, y, p); y += p.textSize * 1.5f }
        }
        y += 8
        tableHeader()

        for (l in lines) {
            val p = if (l.bold) bold else text
            val detailLines = wrap(l.details, p, detailsW - 6)
            val h = detailLines.size * 13f + 5
            if (y + h > pageH - m - 20) newPage(true)
            val c = page.canvas
            c.drawText(l.date, xDate + 2, y, p)
            detailLines.forEachIndexed { i, d -> c.drawText(d, xDetails + 2, y + i * 13f, p) }
            val money = listOf(l.debit, l.credit, l.balance).take(moneyCols)
            money.forEachIndexed { i, v -> if (v.isNotEmpty()) c.drawText(v, rightEdges[i] - 2 - p.measureText(v), y, p) }
            y += h
            c.drawLine(m, y - 9, pageW - m, y - 9, rule)
        }

        y += 6
        for ((label, value) in footer) {
            if (y + 16 > pageH - m - 20) newPage(false)
            page.canvas.drawText(label, m, y, bold)
            page.canvas.drawText(value, pageW - m - bold.measureText(value), y, bold)
            y += 16
        }
        doc.finishPage(page)

        val dir = File(context.cacheDir, "pdf").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }
}
