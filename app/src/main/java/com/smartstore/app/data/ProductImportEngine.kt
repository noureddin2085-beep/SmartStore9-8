package com.smartstore.app.data

/**
 * Column mapping + dry-run + transactional product import.
 * Designed for Import Center phase 2. Does not touch closed years.
 */
object ProductImportEngine {

    enum class Field(val labelAr: String, val required: Boolean = false) {
        SKIP("— تجاهل —"),
        NAME("اسم المنتج", required = true),
        SKU("الباركود / SKU"),
        CATEGORY("التصنيف"),
        COST("سعر التكلفة"),
        PRICE("سعر البيع"),
        QTY("الكمية"),
        MIN_QTY("حد التنبيه"),
        BRAND("العلامة"),
        LOCATION("الموقع"),
        SHOP_CODE("رمز المحل")
    }

    data class Mapping(val headerToField: Map<Int, Field>)

    data class RowIssue(val rowIndex: Int, val message: String)

    data class PreviewRow(
        val rowIndex: Int,
        val name: String,
        val sku: String,
        val category: String,
        val cost: Double,
        val price: Double,
        val qty: Int,
        val minQty: Int,
        val brand: String,
        val location: String,
        val shopCode: String,
        val action: String // NEW / UPDATE / SKIP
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

    /** Auto-guess mapping from header labels (Arabic + English common names). */
    fun autoMap(headers: List<String>): Mapping {
        val map = mutableMapOf<Int, Field>()
        headers.forEachIndexed { idx, raw ->
            val h = raw.trim().lowercase()
            val field = when {
                h.isBlank() -> Field.SKIP
                h in listOf("name", "product", "product name", "اسم", "اسم المنتج", "المنتج", "تسمية") -> Field.NAME
                h in listOf("sku", "barcode", "bar code", "ean", "upc", "باركود", "الباركود", "رمز", "كود") -> Field.SKU
                h in listOf("category", "cat", "تصنيف", "الصنف", "فئة", "الفئة") -> Field.CATEGORY
                h in listOf("cost", "cost price", "buy", "purchase price", "تكلفة", "سعر التكلفة", "سعر الشراء", "الشراء") -> Field.COST
                h in listOf("price", "sell", "sale price", "selling", "سعر", "سعر البيع", "البيع") -> Field.PRICE
                h in listOf("qty", "quantity", "stock", "كمية", "الكمية", "المخزون", "رصيد") -> Field.QTY
                h in listOf("min", "min qty", "minqty", "alert", "حد", "حد التنبيه", "الحد الأدنى") -> Field.MIN_QTY
                h in listOf("brand", "marque", "علامة", "العلامة", "ماركة") -> Field.BRAND
                h in listOf("location", "loc", "موقع", "الموقع", "رف") -> Field.LOCATION
                h in listOf("shop", "shop code", "store code", "رمز المحل", "كود المحل") -> Field.SHOP_CODE
                else -> Field.SKIP
            }
            map[idx] = field
        }
        // Ensure exactly one NAME if possible
        if (map.values.none { it == Field.NAME } && headers.isNotEmpty()) {
            // fallback: first non-empty header → NAME
            val first = headers.indexOfFirst { it.isNotBlank() }
            if (first >= 0) map[first] = Field.NAME
        }
        return Mapping(map)
    }

    fun dryRun(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: Mapping,
        existingByName: Map<String, Product>,
        existingBySku: Map<String, Product>,
        onDuplicate: String = "update" // update | skip | error
    ): DryRunResult {
        require(mapping.headerToField.values.any { it == Field.NAME }) {
            "يجب ربط عمود باسم المنتج"
        }
        val issues = mutableListOf<RowIssue>()
        val sample = mutableListOf<PreviewRow>()
        var valid = 0
        var toInsert = 0
        var toUpdate = 0
        var skipped = 0

        dataRows.forEachIndexed { i, row ->
            val parsed = parseRow(headers, row, mapping, i + 2) // +2: 1-based + header
            if (parsed == null) {
                skipped++
                return@forEachIndexed
            }
            val (product, rowIssues) = parsed
            if (rowIssues.isNotEmpty()) {
                issues.addAll(rowIssues)
                skipped++
                return@forEachIndexed
            }
            val nameKey = product.name.lowercase()
            val skuKey = product.sku.trim().lowercase()
            val existing = when {
                skuKey.isNotEmpty() -> existingBySku[skuKey]
                else -> existingByName[nameKey]
            } ?: existingByName[nameKey]

            val action = when {
                existing == null -> {
                    toInsert++
                    "NEW"
                }
                onDuplicate == "skip" -> {
                    skipped++
                    "SKIP"
                }
                onDuplicate == "error" -> {
                    issues.add(RowIssue(i + 2, "منتج موجود مسبقاً: ${product.name}"))
                    skipped++
                    "SKIP"
                }
                else -> {
                    toUpdate++
                    "UPDATE"
                }
            }
            valid++
            if (sample.size < 12) {
                sample.add(
                    PreviewRow(
                        rowIndex = i + 2,
                        name = product.name,
                        sku = product.sku,
                        category = product.category,
                        cost = product.cost,
                        price = product.price,
                        qty = product.qty,
                        minQty = product.minQty,
                        brand = product.brand,
                        location = product.location,
                        shopCode = product.shopCode,
                        action = action
                    )
                )
            }
        }
        return DryRunResult(
            totalRows = dataRows.size,
            valid = valid,
            toInsert = toInsert,
            toUpdate = toUpdate,
            skipped = skipped,
            issues = issues.take(40),
            sample = sample
        )
    }

    /**
     * Commit inside a single year session write transaction via [writer].
     * [writer] receives the cleaned Product (id=0 for insert, or existing id for update)
     * and must persist it. Returns counts.
     */
    suspend fun commit(
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: Mapping,
        existingByName: Map<String, Product>,
        existingBySku: Map<String, Product>,
        onDuplicate: String = "update",
        writer: suspend (Product) -> Unit
    ): CommitResult {
        require(mapping.headerToField.values.any { it == Field.NAME }) {
            "يجب ربط عمود باسم المنتج"
        }
        var inserted = 0
        var updated = 0
        var skipped = 0
        val issues = mutableListOf<RowIssue>()

        // Work on mutable copies so later rows see earlier inserts in the same batch
        val byName = existingByName.toMutableMap()
        val bySku = existingBySku.toMutableMap()

        dataRows.forEachIndexed { i, row ->
            val parsed = parseRow(headers, row, mapping, i + 2) ?: run {
                skipped++
                return@forEachIndexed
            }
            val (product, rowIssues) = parsed
            if (rowIssues.isNotEmpty()) {
                issues.addAll(rowIssues)
                skipped++
                return@forEachIndexed
            }
            val nameKey = product.name.lowercase()
            val skuKey = product.sku.trim().lowercase()
            val existing = when {
                skuKey.isNotEmpty() -> bySku[skuKey]
                else -> byName[nameKey]
            } ?: byName[nameKey]

            when {
                existing == null -> {
                    writer(product.copy(id = 0L))
                    byName[nameKey] = product
                    if (skuKey.isNotEmpty()) bySku[skuKey] = product
                    inserted++
                }
                onDuplicate == "skip" -> skipped++
                onDuplicate == "error" -> {
                    issues.add(RowIssue(i + 2, "منتج موجود مسبقاً: ${product.name}"))
                    skipped++
                }
                else -> {
                    writer(
                        product.copy(
                            id = existing.id,
                            // keep qty from file only if provided > 0 or explicitly mapped; here we take file qty
                            financialYearId = existing.financialYearId
                        )
                    )
                    byName[nameKey] = product.copy(id = existing.id)
                    if (skuKey.isNotEmpty()) bySku[skuKey] = product.copy(id = existing.id)
                    updated++
                }
            }
        }
        return CommitResult(inserted, updated, skipped, issues.take(40))
    }

    private fun parseRow(
        headers: List<String>,
        row: List<String>,
        mapping: Mapping,
        rowIndex: Int
    ): Pair<Product, List<RowIssue>>? {
        fun cell(field: Field): String {
            val col = mapping.headerToField.entries.firstOrNull { it.value == field }?.key ?: return ""
            return row.getOrNull(col)?.trim().orEmpty()
        }

        val name = cell(Field.NAME)
        if (name.isBlank()) return null // empty row

        val issues = mutableListOf<RowIssue>()
        val cost = parseNumber(cell(Field.COST)) ?: 0.0
        val price = parseNumber(cell(Field.PRICE)) ?: 0.0
        val qty = parseInt(cell(Field.QTY)) ?: 0
        val minQty = parseInt(cell(Field.MIN_QTY)) ?: 5

        if (price < 0 || cost < 0) issues.add(RowIssue(rowIndex, "سعر سالب غير مسموح: $name"))
        if (qty < 0) issues.add(RowIssue(rowIndex, "كمية سالبة غير مسموحة: $name"))

        val product = Product(
            id = 0L,
            name = name,
            category = cell(Field.CATEGORY).ifBlank { "عام" },
            sku = cell(Field.SKU),
            cost = cost,
            price = price,
            qty = qty,
            minQty = minQty.coerceAtLeast(0),
            brand = cell(Field.BRAND),
            location = cell(Field.LOCATION),
            shopCode = cell(Field.SHOP_CODE)
        )
        return product to issues
    }

    private fun parseNumber(s: String): Double? {
        if (s.isBlank()) return null
        val cleaned = s
            .replace(" ", "")
            .replace(",", "")
            .replace("٫", ".")
            .replace("،", ".")
            .replace(Regex("[^0-9.\\-]"), "")
        return cleaned.toDoubleOrNull()
    }

    private fun parseInt(s: String): Int? {
        if (s.isBlank()) return null
        val cleaned = s.replace(" ", "").replace(",", "").replace(Regex("[^0-9\\-]"), "")
        return cleaned.toIntOrNull()
    }
}
