package com.smartstore.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import org.w3c.dom.Element
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Read-only analyzer for common spreadsheet exports and SQLite database files.
 * Never writes to the app database. Safe for preview inside Import Center.
 */
object ImportSourceAnalyzer {

    data class SheetPreview(
        val name: String,
        val headers: List<String>,
        val rows: Int,
        val sample: List<List<String>>
    )

    data class Report(
        val fileName: String,
        val format: String,
        val sheets: List<SheetPreview>,
        val tables: List<String>,
        val warnings: List<String>
    )

    fun analyze(context: Context, uri: Uri): Report {
        val name = resolveDisplayName(context, uri)
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "xlsx" -> try {
                Report(
                    name,
                    "Excel (.xlsx)",
                    readXlsx(context, uri),
                    emptyList(),
                    listOf("تم تحليل الملف للمعاينة فقط. لم يتم تعديل قاعدة البيانات.")
                )
            } catch (e: Exception) {
                error("تعذر قراءة ملف Excel. تأكد أنه بصيغة .xlsx صالحة. (${e.message?.take(80) ?: "خطأ غير معروف"})")
            }
            "csv", "txt", "tsv" -> Report(
                name,
                "CSV / Text",
                listOf(readCsv(context, uri, name)),
                emptyList(),
                listOf("تأكد من ترميز الملف (يفضل UTF-8) والفاصل المستخدم قبل اعتماد الاستيراد.")
            )
            "db", "sqlite", "sqlite3" -> analyzeSqlite(context, uri, name)
            else -> error("صيغة الملف غير مدعومة حالياً. الصيغ المدعومة: XLSX وCSV وSQLite.")
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        } ?: "import-file"
    }

    private fun analyzeSqlite(context: Context, uri: Uri, name: String): Report {
        val temp = File.createTempFile("smartstore-import-", ".db", context.cacheDir)
        return try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "تعذر فتح الملف" }
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            val db = SQLiteDatabase.openDatabase(
                temp.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            try {
                val tables = db.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name",
                    null
                ).use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(0)) }
                }
                val previews = tables.take(12).map { table ->
                    previewSqliteTable(db, table)
                }
                val warnings = buildList {
                    add("تم فتح قاعدة البيانات بوضع القراءة فقط. يلزم ربط الجداول والحقول قبل نقل البيانات.")
                    if (tables.size > 12) add("تم عرض أول 12 جدولاً فقط في المعاينة.")
                }
                Report(name, "SQLite", previews, tables, warnings)
            } finally {
                db.close()
            }
        } finally {
            temp.delete()
        }
    }

    private fun previewSqliteTable(db: SQLiteDatabase, table: String): SheetPreview {
        val safeName = table.replace("\"", "\"\"")
        val headers = db.rawQuery("PRAGMA table_info(\"$safeName\")", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(1) ?: "") }
        }
        val count = db.rawQuery("SELECT COUNT(*) FROM \"$safeName\"", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val sample = mutableListOf<List<String>>()
        if (headers.isNotEmpty() && count > 0) {
            db.rawQuery("SELECT * FROM \"$safeName\" LIMIT 5000", null).use { c ->
                while (c.moveToNext()) {
                    sample.add((0 until c.columnCount).map { idx -> c.getString(idx) ?: "" })
                }
            }
        }
        return SheetPreview(table, headers, count, sample)
    }

    private fun readXlsx(context: Context, uri: Uri): List<SheetPreview> {
        val entries = linkedMapOf<String, ByteArray>()
        context.contentResolver.openInputStream(uri).use { stream ->
            requireNotNull(stream) { "تعذر فتح ملف Excel" }
            ZipInputStream(stream).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (!e.isDirectory && (
                            e.name == "xl/sharedStrings.xml" ||
                            e.name == "xl/workbook.xml" ||
                            e.name.matches(Regex("xl/worksheets/sheet\\d+\\.xml"))
                        )
                    ) {
                        entries[e.name] = zip.readBytes()
                    }
                }
            }
        }

        val shared = entries["xl/sharedStrings.xml"]?.let { bytes ->
            val doc = parseXml(bytes)
            val nodes = doc.getElementsByTagNameNS("*", "si")
            (0 until nodes.length).map { idx ->
                val si = nodes.item(idx) as Element
                val ts = si.getElementsByTagNameNS("*", "t")
                (0 until ts.length).joinToString("") { ts.item(it).textContent ?: "" }
            }
        }.orEmpty()

        val workbook = entries["xl/workbook.xml"]?.let { parseXml(it) }
        val names = workbook?.getElementsByTagNameNS("*", "sheet")
        val sheetFiles = entries.keys
            .filter { it.matches(Regex("xl/worksheets/sheet\\d+\\.xml")) }
            .sortedBy { it.substringAfter("sheet").substringBefore(".").toIntOrNull() ?: 0 }

        return sheetFiles.mapIndexed { index, path ->
            val sheetName = if (names != null && index < names.length) {
                (names.item(index) as Element).getAttribute("name").ifBlank { "Sheet ${index + 1}" }
            } else {
                "Sheet ${index + 1}"
            }
            val doc = parseXml(entries.getValue(path))
            val rowNodes = doc.getElementsByTagNameNS("*", "row")
            val rows = (0 until rowNodes.length).map { r ->
                val row = rowNodes.item(r) as Element
                val cells = row.getElementsByTagNameNS("*", "c")
                val values = mutableMapOf<Int, String>()
                for (j in 0 until cells.length) {
                    val cell = cells.item(j) as Element
                    val ref = cell.getAttribute("r")
                    val col = ref.takeWhile { it.isLetter() }
                        .fold(0) { a, ch -> a * 26 + (ch.uppercaseChar() - 'A' + 1) } - 1
                    if (col < 0) continue
                    val type = cell.getAttribute("t")
                    val v = cell.getElementsByTagNameNS("*", "v")
                    val inline = cell.getElementsByTagNameNS("*", "t")
                    val raw = when {
                        type == "s" && v.length > 0 -> {
                            val idx = v.item(0).textContent?.toIntOrNull() ?: -1
                            shared.getOrNull(idx).orEmpty()
                        }
                        inline.length > 0 -> (0 until inline.length).joinToString("") {
                            inline.item(it).textContent ?: ""
                        }
                        v.length > 0 -> v.item(0).textContent ?: ""
                        else -> ""
                    }
                    values[col] = raw
                }
                if (values.isEmpty()) emptyList()
                else (0..(values.keys.maxOrNull() ?: -1)).map { values[it].orEmpty() }
            }.filter { it.any(String::isNotBlank) }

            // Limit preview size for safety
            val limited = rows.take(5001)
            SheetPreview(
                sheetName,
                limited.firstOrNull().orEmpty(),
                (limited.size - 1).coerceAtLeast(0),
                limited.drop(1).take(5000)
            )
        }
    }

    private fun readCsv(context: Context, uri: Uri, name: String): SheetPreview {
        val content = context.contentResolver.openInputStream(uri).use {
            requireNotNull(it).bufferedReader(Charsets.UTF_8).readText()
        }
        val rows = parseCsv(content).filter { it.any(String::isNotBlank) }.take(5001)
        return SheetPreview(
            name,
            rows.firstOrNull().orEmpty(),
            (rows.size - 1).coerceAtLeast(0),
            rows.drop(1).take(5000)
        )
    }

    private fun parseCsv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '"' && quoted && i + 1 < input.length && input[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                ch == '"' -> quoted = !quoted
                (ch == ',' || ch == ';' || ch == '\t') && !quoted -> {
                    row.add(cell.toString())
                    cell.setLength(0)
                }
                (ch == '\n' || ch == '\r') && !quoted -> {
                    row.add(cell.toString())
                    cell.setLength(0)
                    rows.add(row.toList())
                    row.clear()
                    if (ch == '\r' && i + 1 < input.length && input[i + 1] == '\n') i++
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(row.toList())
        }
        return rows
    }

    /**
     * Secure-ish XML parse for XLSX parts.
     * Some Android DocumentBuilderFactory implementations throw when setting
     * "disallow-doctype-decl" — that was surfacing as the raw feature URL in the UI.
     * Features are applied best-effort; parse still runs if unsupported.
     */
    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Exception) { /* not supported on this device */ }
            try {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            } catch (_: Exception) { }
            try {
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            } catch (_: Exception) { }
            try {
                setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "")
            } catch (_: Exception) { }
            try {
                setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "")
            } catch (_: Exception) { }
        }
        return factory.newDocumentBuilder().parse(bytes.inputStream())
    }
}

