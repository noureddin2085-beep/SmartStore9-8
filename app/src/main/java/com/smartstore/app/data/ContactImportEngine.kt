package com.smartstore.app.data

/**
 * Column mapping + dry-run + commit for customers and suppliers.
 */
object ContactImportEngine {

    enum class Kind { CUSTOMER, SUPPLIER }

    enum class Field(val labelAr: String, val required: Boolean = false) {
        SKIP("— تجاهل —"),
        NAME("الاسم", required = true),
        PHONE("الهاتف"),
        ADDRESS("العنوان"),
        TAX_ID("الرقم الضريبي"),
        NOTES("ملاحظات"),
        DEBT("الرصيد / الدين")
    }

    data class Mapping(val headerToField: Map<Int, Field>)

    data class RowIssue(val rowIndex: Int, val message: String)

    data class PreviewRow(
        val rowIndex: Int,
        val name: String,
        val phone: String,
        val address: String,
        val taxId: String,
        val notes: String,
        val debt: Double,
        val action: String
    )

    data class DryRunResult(
        val totalRows: Int,
        val valid: Int,
        val toInsert: Int,
        val toUpdate: Int,
        val skipped: Int,
        val issues: List<RowIssue>,
        val sample: List<PreviewRow>
    )

    data class CommitResult(
        val inserted: Int,
        val updated: Int,
        val skipped: Int,
        val issues: List<RowIssue>
    )

    fun autoMap(headers: List<String>): Mapping {
        val map = mutableMapOf<Int, Field>()
        headers.forEachIndexed { idx, raw ->
            val h = raw.trim().lowercase()
            map[idx] = when {
                h.isBlank() -> Field.SKIP
                h in listOf("name", "customer", "supplier", "اسم", "الاسم", "الزبون", "المورد", "client") -> Field.NAME
                h in listOf("phone", "mobile", "tel", "هاتف", "الهاتف", "جوال", "موبايل") -> Field.PHONE
                h in listOf("address", "addr", "عنوان", "العنوان") -> Field.ADDRESS
                h in listOf("tax", "tax id", "vat", "nif", "ضريبي", "الرقم الضريبي", "رقم ضريبي") -> Field.TAX_ID
                h in listOf("notes", "note", "ملاحظات", "ملاحظة") -> Field.NOTES
                h in listOf("debt", "balance", "due", "دين", "الرصيد", "مستحق") -> Field.DEBT
                else -> Field.SKIP
            }
        }
        if (map.values.none { it == Field.NAME }) {
            val first = headers.indexOfFirst { it.isNotBlank() }
            if (first >= 0) map[first] = Field.NAME
        }
        return Mapping(map)
    }

    fun dryRun(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: Mapping,
        existingByName: Map<String, Pair<Long, Double>>, // name -> id, debt
        onDuplicate: String = "update"
    ): DryRunResult {
        require(mapping.headerToField.values.any { it == Field.NAME }) { "يجب ربط عمود بالاسم" }
        val issues = mutableListOf<RowIssue>()
        val sample = mutableListOf<PreviewRow>()
        var valid = 0
        var toInsert = 0
        var toUpdate = 0
        var skipped = 0

        dataRows.forEachIndexed { i, row ->
            val parsed = parseRow(row, mapping, i + 2) ?: run {
                skipped++
                return@forEachIndexed
            }
            val (name, phone, address, taxId, notes, debt, rowIssues) = parsed
            if (rowIssues.isNotEmpty()) {
                issues.addAll(rowIssues)
                skipped++
                return@forEachIndexed
            }
            val key = name.lowercase()
            val existing = existingByName[key]
            val action = when {
                existing == null -> { toInsert++; "NEW" }
                onDuplicate == "skip" -> { skipped++; "SKIP" }
                else -> { toUpdate++; "UPDATE" }
            }
            valid++
            if (sample.size < 12) {
                sample.add(PreviewRow(i + 2, name, phone, address, taxId, notes, debt, action))
            }
        }
        return DryRunResult(dataRows.size, valid, toInsert, toUpdate, skipped, issues.take(40), sample)
    }

    suspend fun commit(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: Mapping,
        existingByName: Map<String, Pair<Long, Double>>,
        onDuplicate: String = "update",
        writer: suspend (id: Long, name: String, phone: String, address: String, taxId: String, notes: String, debt: Double) -> Unit
    ): CommitResult {
        require(mapping.headerToField.values.any { it == Field.NAME }) { "يجب ربط عمود بالاسم" }
        var inserted = 0
        var updated = 0
        var skipped = 0
        val issues = mutableListOf<RowIssue>()
        val byName = existingByName.toMutableMap()

        dataRows.forEachIndexed { i, row ->
            val parsed = parseRow(row, mapping, i + 2) ?: run {
                skipped++
                return@forEachIndexed
            }
            val (name, phone, address, taxId, notes, debt, rowIssues) = parsed
            if (rowIssues.isNotEmpty()) {
                issues.addAll(rowIssues)
                skipped++
                return@forEachIndexed
            }
            val key = name.lowercase()
            val existing = byName[key]
            when {
                existing == null -> {
                    writer(0L, name, phone, address, taxId, notes, debt)
                    byName[key] = 0L to debt
                    inserted++
                }
                onDuplicate == "skip" -> skipped++
                else -> {
                    writer(existing.first, name, phone, address, taxId, notes, debt)
                    byName[key] = existing.first to debt
                    updated++
                }
            }
        }
        return CommitResult(inserted, updated, skipped, issues.take(40))
    }

    private data class Parsed(
        val name: String,
        val phone: String,
        val address: String,
        val taxId: String,
        val notes: String,
        val debt: Double,
        val issues: List<RowIssue>
    )

    private fun parseRow(row: List<String>, mapping: Mapping, rowIndex: Int): Parsed? {
        fun cell(field: Field): String {
            val col = mapping.headerToField.entries.firstOrNull { it.value == field }?.key ?: return ""
            return row.getOrNull(col)?.trim().orEmpty()
        }
        val name = cell(Field.NAME)
        if (name.isBlank()) return null
        val issues = mutableListOf<RowIssue>()
        val debtRaw = cell(Field.DEBT)
        val debt = if (debtRaw.isBlank()) 0.0 else parseNumber(debtRaw) ?: run {
            issues.add(RowIssue(rowIndex, "دين غير صالح: $name"))
            0.0
        }
        return Parsed(name, cell(Field.PHONE), cell(Field.ADDRESS), cell(Field.TAX_ID), cell(Field.NOTES), debt, issues)
    }

    private fun parseNumber(s: String): Double? {
        val cleaned = s.replace(" ", "").replace(",", "").replace("٫", ".").replace("،", ".")
            .replace(Regex("[^0-9.\\-]"), "")
        return cleaned.toDoubleOrNull()
    }
}
