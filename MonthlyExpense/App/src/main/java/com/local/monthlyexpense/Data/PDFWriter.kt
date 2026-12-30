package com.local.monthlyexpense.Data

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.local.monthlyexpense.Domain.YearReport
import com.local.monthlyexpense.Domain.money
import com.local.monthlyexpense.Domain.monthName
import com.local.monthlyexpense.Domain.monthsOf
import java.io.OutputStream

/** Draws the year report on A4 pages. */
class PDFWriter(private val report: YearReport) {
    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var pageNumber = 0
    private var top = 0f
    private val plain = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = Color.BLACK }
    private val bold = TextPaint(plain).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val title = TextPaint(bold).apply { textSize = 17f }
    private val rule = Paint().apply { color = Color.LTGRAY; strokeWidth = .7f }

    fun write(out: OutputStream) {
        newPage()
        canvas().drawText("Yearly expense report ${report.year}", MARGIN, top + 16, title)
        canvas().drawText("Paid in ${report.year}: ${money(report.paid)}. Only entries ticked as paid are counted.", MARGIN, top + 34, plain)
        top += 46
        val monthly = monthsOf(report.year).mapIndexed { i, month -> month.monthName() to report.paidIn(i) }.filter { it.second > 0 }
        table("Month", "Paid", monthly)
        report.rows.groupBy { it.category }.forEach { (cat, rows) -> table(cat.name, money(rows.sumOf { it.total }), rows.map { it.name to it.total }) }
        document.finishPage(page)
        document.writeTo(out)
        document.close()
    }

    private fun table(name: String, amount: String, rows: List<Pair<String, Long>>) {
        // Keep a heading together with its first rows.
        if (top + ROW * minOf(rows.size + 1, 4) + GAP > HEIGHT - MARGIN) newPage()
        top += GAP
        line(name, amount, bold)
        rows.forEach { line(it.first, money(it.second), plain) }
    }

    private fun line(name: String, amount: String, paint: TextPaint) {
        if (top + ROW > HEIGHT - MARGIN) newPage()
        val amountWidth = paint.measureText(amount)
        val shown = TextUtils.ellipsize(name, paint, WIDTH - 2 * MARGIN - amountWidth - 12, TextUtils.TruncateAt.END).toString()
        canvas().drawText(shown, MARGIN, top + 13, paint)
        canvas().drawText(amount, WIDTH - MARGIN - amountWidth, top + 13, paint)
        canvas().drawLine(MARGIN, top + ROW, WIDTH - MARGIN, top + ROW, rule)
        top += ROW
    }

    private fun newPage() {
        page?.let(document::finishPage)
        page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH.toInt(), HEIGHT.toInt(), ++pageNumber).create())
        top = MARGIN
    }

    private fun canvas() = checkNotNull(page).canvas

    private companion object {
        const val WIDTH = 595f
        const val HEIGHT = 842f
        const val MARGIN = 40f
        const val ROW = 19f
        const val GAP = 14f
    }
}
