package com.local.monthlyexpense.Data

import com.local.monthlyexpense.Domain.YearReport
import com.local.monthlyexpense.Domain.dueDate
import com.local.monthlyexpense.Domain.label
import com.local.monthlyexpense.Domain.shortText
import com.local.monthlyexpense.Domain.monthsOf
import com.local.monthlyexpense.Domain.shortName
import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Writes the year report as a real .xlsx: one sheet of paid totals per item, one of every entry. */
object ExcelWriter {
    private const val HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACK = "http://schemas.openxmlformats.org/package/2006"
    private const val TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    private const val INDIAN = """[&gt;=10000000]##\,##\,##\,##0;[&gt;=100000]##\,##\,##0;##,##0"""

    private class Formula(val text: String, val value: Long)
    private class Amount(val paise: Long)

    fun write(report: YearReport, out: OutputStream) {
        val lastRow = report.rows.size + 1
        val paid = listOf(listOf<Any>("Category", "Item") + monthsOf(report.year).map { it.shortName() } + "Paid in ${report.year}") +
            report.rows.mapIndexed { i, row -> listOf<Any>(row.category.name, row.name) + row.paid.map(::Amount) + Formula("SUM(C${i + 2}:N${i + 2})", row.total) } +
            listOf(listOf<Any>("Total", "") + (0..12).map { i -> Formula("SUM(${column(i + 2)}2:${column(i + 2)}$lastRow)", if (i < 12) report.paidIn(i) else report.paid) })
        val entries = listOf(listOf<Any>("Month", "Category", "Item", "Amount", "Paid to", "Due date", "Status")) + report.entries.map { (month, cat, entry) ->
            listOf(month.label(), cat.name, entry.name, Amount(entry.amt), entry.paidTo, if (entry.dueDay > 0) "${dueDate(entry, month).shortText()} ${dueDate(entry, month).year}" else "",
                if (entry.paid) "Paid" else if (entry.isDue) "Unpaid" else "No bill")
        }
        ZipOutputStream(out).use { zip ->
            fun add(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write((HEAD + text).toByteArray()); zip.closeEntry() }
            add("[Content_Types].xml", """<Types xmlns="$PACK/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$TYPE.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="$TYPE.styles+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="$TYPE.worksheet+xml"/><Override PartName="/xl/worksheets/sheet2.xml" ContentType="$TYPE.worksheet+xml"/></Types>""")
            add("_rels/.rels", """<Relationships xmlns="$PACK/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            add("xl/workbook.xml", """<workbook xmlns="$MAIN" xmlns:r="$REL"><sheets><sheet name="Paid ${report.year}" sheetId="1" r:id="rId1"/><sheet name="All entries" sheetId="2" r:id="rId2"/></sheets></workbook>""")
            add("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$PACK/relationships"><Relationship Id="rId1" Type="$REL/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="$REL/worksheet" Target="worksheets/sheet2.xml"/><Relationship Id="rId3" Type="$REL/styles" Target="styles.xml"/></Relationships>""")
            add("xl/styles.xml", """<styleSheet xmlns="$MAIN"><numFmts count="1"><numFmt numFmtId="164" formatCode="$INDIAN"/></numFmts><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="4">${listOf(0 to 0, 164 to 0, 0 to 1, 164 to 1).joinToString("") { (format, font) -> """<xf numFmtId="$format" fontId="$font" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>""" }}</cellXfs></styleSheet>""")
            add("xl/worksheets/sheet1.xml", sheet(paid, listOf(24, 26) + List(12) { 11 } + 14, boldLast = true))
            add("xl/worksheets/sheet2.xml", sheet(entries, listOf(18, 24, 26, 12, 20, 9, 10), boldLast = false))
        }
    }

    private fun sheet(table: List<List<Any>>, widths: List<Int>, boldLast: Boolean) = buildString {
        append("""<worksheet xmlns="$MAIN"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols>""")
        widths.forEachIndexed { i, width -> append("""<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>""") }
        append("</cols><sheetData>")
        table.forEachIndexed { r, line ->
            val isBold = r == 0 || boldLast && r == table.lastIndex
            append("""<row r="${r + 1}">""")
            line.forEachIndexed { c, value -> append(cell(value, "${column(c)}${r + 1}", isBold)) }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun cell(value: Any, ref: String, isBold: Boolean) = when (value) {
        is Formula -> """<c r="$ref" s="3"><f>${value.text}</f><v>${rupees(value.value)}</v></c>"""
        is Amount -> """<c r="$ref" s="${if (isBold) 3 else 1}"><v>${rupees(value.paise)}</v></c>"""
        // Always text, so a name that starts with "=" is never run as a formula.
        else -> """<c r="$ref" t="inlineStr" s="${if (isBold) 2 else 0}"><is><t xml:space="preserve">${escape(value.toString())}</t></is></c>"""
    }

    private fun column(index: Int) = ('A' + index).toString()
    private fun rupees(paise: Long): String = BigDecimal(paise).movePointLeft(2).toPlainString()
    private fun escape(text: String) = text.map { if (it < ' ') ' ' else it }.joinToString("").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
