package com.smartstore.app.data
import com.smartstore.app.R
import com.smartstore.app.AppStrings

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Minimal Office Open XML workbook with three sheets; no third-party spreadsheet runtime needed. */
object ExcelExporter {
    private data class Cell(val value: Any?)

    fun write(output: OutputStream, snapshot: Snapshot) {
        val sheets = listOf(
            AppStrings.s(R.string.xl_sheet_stock) to buildList {
                add(listOf("ID", AppStrings.s(R.string.xl_prod_name), AppStrings.s(R.string.common_category), AppStrings.s(R.string.xl_barcode), AppStrings.s(R.string.xl_cost_price), AppStrings.s(R.string.xl_sell_price), AppStrings.s(R.string.common_qty), AppStrings.s(R.string.xl_min_alert)).map(::Cell))
                snapshot.products.forEach { p -> add(listOf(p.id, p.name, p.category, p.sku, p.cost, p.price, p.qty, p.minQty).map(::Cell)) }
            },
            AppStrings.s(R.string.xl_sheet_sales) to buildList {
                add(listOf("ID", AppStrings.s(R.string.xl_product), AppStrings.s(R.string.common_qty), AppStrings.s(R.string.xl_unit_price), AppStrings.s(R.string.xl_cost), AppStrings.s(R.string.xl_amount), AppStrings.s(R.string.xl_note), AppStrings.s(R.string.xl_date)).map(::Cell))
                snapshot.sales.forEach { s -> add(listOf(s.id, s.productName, s.qty, s.unitPrice, s.unitCost, s.amount, s.note, dateText(s.date)).map(::Cell)) }
            },
            AppStrings.s(R.string.xl_sheet_purch) to buildList {
                add(listOf("ID", AppStrings.s(R.string.xl_product), AppStrings.s(R.string.common_qty), AppStrings.s(R.string.xl_unit_cost), AppStrings.s(R.string.xl_amount), AppStrings.s(R.string.xl_supplier), AppStrings.s(R.string.xl_date)).map(::Cell))
                snapshot.purchases.forEach { p -> add(listOf(p.id, p.productName, p.qty, p.unitCost, p.amount, p.supplier, dateText(p.date)).map(::Cell)) }
            },
            AppStrings.s(R.string.xl_sheet_exp) to buildList {
                add(listOf("ID", AppStrings.s(R.string.xl_desc), AppStrings.s(R.string.common_category), AppStrings.s(R.string.xl_amount), AppStrings.s(R.string.xl_note), AppStrings.s(R.string.xl_date)).map(::Cell))
                snapshot.expenses.forEach { e -> add(listOf(e.id, e.title, e.category, e.amount, e.note, dateText(e.date)).map(::Cell)) }
            }
        )
        ZipOutputStream(output).use { zip ->
            zip.putText("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }}</Types>""")
            zip.putText("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            zip.putText("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>${sheets.mapIndexed { i, pair -> "<sheet name=\"${xml(pair.first)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("")}</sheets></workbook>""")
            zip.putText("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" }}</Relationships>""")
            sheets.forEachIndexed { index, sheet ->
                val rows = sheet.second.mapIndexed { r, cells ->
                    "<row r=\"${r + 1}\">${cells.mapIndexed { c, cell -> cellXml(c + 1, r + 1, cell) }.joinToString("")}</row>"
                }.joinToString("")
                zip.putText("xl/worksheets/sheet${index + 1}.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$rows</sheetData></worksheet>""")
            }
        }
    }

    private fun cellXml(column: Int, row: Int, cell: Cell): String {
        val ref = columnName(column) + row
        val value = cell.value
        return if (value is Number) "<c r=\"$ref\"><v>$value</v></c>"
        else "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xml(sanitizeFormula(value?.toString().orEmpty()))}</t></is></c>"
    }

    private fun columnName(number: Int): String {
        var n = number
        val out = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            out.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return out.toString()
    }

    private fun dateText(timestamp: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))

    private fun sanitizeFormula(v: String): String =
        if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$v" else v

    private fun xml(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    private fun ZipOutputStream.putText(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }
}
