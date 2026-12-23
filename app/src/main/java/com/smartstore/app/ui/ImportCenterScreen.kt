package com.smartstore.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartstore.app.R
import com.smartstore.app.data.ImportSourceAnalyzer
import com.smartstore.app.data.Product
import com.smartstore.app.data.Customer
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.ContactImportEngine
import com.smartstore.app.data.ProductImportEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ImportStep { PICK, MAP, PREVIEW, DONE }

private data class UiDryRun(
    val totalRows: Int,
    val valid: Int,
    val toInsert: Int,
    val toUpdate: Int,
    val skipped: Int,
    val issues: List<String>,
    val sample: List<Triple<String, String, String>> // action, title, subtitle
)

/**
 * Import Center — phase 2
 * Pick → Analyze → Map columns → Dry-run preview → Commit (products).
 */
@Composable
fun ImportCenterScreen(
    canImport: Boolean,
    products: List<Product> = emptyList(),
    customers: List<Customer> = emptyList(),
    suppliers: List<Supplier> = emptyList(),
    onCommitProducts: (
        headers: List<String>,
        rows: List<List<String>>,
        mapping: ProductImportEngine.Mapping,
        onDuplicate: String
    ) -> Unit = { _, _, _, _ -> },
    onCommitCustomers: (
        headers: List<String>,
        rows: List<List<String>>,
        mapping: ContactImportEngine.Mapping,
        onDuplicate: String
    ) -> Unit = { _, _, _, _ -> },
    onCommitSuppliers: (
        headers: List<String>,
        rows: List<List<String>>,
        mapping: ContactImportEngine.Mapping,
        onDuplicate: String
    ) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme

    var step by remember { mutableStateOf(ImportStep.PICK) }
    var selectedName by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<ImportSourceAnalyzer.Report?>(null) }
    var selectedSheet by remember { mutableStateOf<ImportSourceAnalyzer.SheetPreview?>(null) }
    var fullRows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var mapping by remember { mutableStateOf<ProductImportEngine.Mapping?>(null) }
    var onDuplicate by remember { mutableStateOf("update") }
    var entityKind by remember { mutableStateOf("products") } // products | customers | suppliers
    var contactMapping by remember { mutableStateOf<ContactImportEngine.Mapping?>(null) }

    var dryRun by remember { mutableStateOf<UiDryRun?>(null) }
    var commitMessage by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        selectedName = null
        report = null
        selectedSheet = null
        fullRows = emptyList()
        mapping = null
        dryRun = null
        commitMessage = null
        error = null
        loading = true
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    ImportSourceAnalyzer.analyze(context, uri)
                }
                report = r
                selectedName = r.fileName
                val sheet = r.sheets.firstOrNull()
                selectedSheet = sheet
                // Use sample as working rows when full sheet body is not retained by analyzer
                fullRows = sheet?.sample.orEmpty()
                sheet?.let {
                    mapping = ProductImportEngine.autoMap(it.headers)
                    contactMapping = ContactImportEngine.autoMap(it.headers)
                }
                step = if (r.sheets.isNotEmpty()) ImportStep.MAP else ImportStep.PICK
            } catch (t: Throwable) {
                error = t.message ?: context.getString(R.string.import_error)
                report = null
            } finally {
                loading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(cs.primaryContainer.copy(alpha = 0.55f), cs.background)
                    )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.CloudUpload, null, tint = cs.primary)
                    }
                    Column {
                        Text(
                            stringResource(R.string.import_center_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr("استيراد آمن للمنتجات من Excel / CSV / SQLite"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                StepIndicator(step = step)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!canImport) {
                WarningCard(tr("صلاحية الاستيراد غير متاحة لهذا الحساب. يلزم صلاحية النسخ الاحتياطي أو المدير."))
            }
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = cs.primary)
                Text(tr("جاري التحليل…"), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            error?.let { WarningCard(it, danger = true) }

            // Entity type
            Text(tr("نوع البيانات"), fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "products" to tr("منتجات"),
                    "customers" to tr("زبائن"),
                    "suppliers" to tr("موردون")
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = entityKind == key,
                        onClick = { entityKind = key; dryRun = null },
                        label = { Text(label) }
                    )
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "import-step"
            ) { current ->
                when (current) {
                    ImportStep.PICK -> PickStep(
                        canImport = canImport,
                        loading = loading,
                        onPick = {
                            picker.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "text/csv",
                                    "text/plain",
                                    "text/tab-separated-values",
                                    "application/octet-stream",
                                    "application/x-sqlite3",
                                    "*/*"
                                )
                            )
                        }
                    )
                    ImportStep.MAP -> MapStep(
                        report = report,
                        selectedSheet = selectedSheet,
                        entityKind = entityKind,
                        productMapping = mapping,
                        contactMapping = contactMapping,
                        onSelectSheet = { sheet ->
                            selectedSheet = sheet
                            fullRows = sheet.sample
                            mapping = ProductImportEngine.autoMap(sheet.headers)
                            contactMapping = ContactImportEngine.autoMap(sheet.headers)
                            dryRun = null
                        },
                        onProductMappingChange = { col, field ->
                            val base = mapping?.headerToField?.toMutableMap() ?: mutableMapOf()
                            base[col] = field
                            mapping = ProductImportEngine.Mapping(base)
                            dryRun = null
                        },
                        onContactMappingChange = { col, field ->
                            val base = contactMapping?.headerToField?.toMutableMap() ?: mutableMapOf()
                            base[col] = field
                            contactMapping = ContactImportEngine.Mapping(base)
                            dryRun = null
                        },
                        onDuplicate = onDuplicate,
                        onDuplicateChange = { onDuplicate = it; dryRun = null },
                        onBack = {
                            step = ImportStep.PICK
                            report = null
                            selectedSheet = null
                        },
                        onNext = {
                            val sheet = selectedSheet ?: return@MapStep
                            error = null
                            when (entityKind) {
                                "products" -> {
                                    val map = mapping ?: return@MapStep
                                    if (map.headerToField.values.none { it == ProductImportEngine.Field.NAME }) {
                                        error = tr("يجب ربط عمود باسم المنتج")
                                        return@MapStep
                                    }
                                    val byName = products.associateBy { it.name.trim().lowercase() }
                                    val bySku = products.filter { it.sku.isNotBlank() }
                                        .associateBy { it.sku.trim().lowercase() }
                                    val r = ProductImportEngine.dryRun(sheet.headers, fullRows, map, byName, bySku, onDuplicate)
                                    dryRun = UiDryRun(
                                        r.totalRows, r.valid, r.toInsert, r.toUpdate, r.skipped,
                                        r.issues.map { "صف ${it.rowIndex}: ${it.message}" },
                                        r.sample.map { Triple(it.action, it.name, "تكلفة ${money(it.cost)} · بيع ${money(it.price)} · كمية ${it.qty}") }
                                    )
                                }
                                else -> {
                                    val map = contactMapping ?: return@MapStep
                                    if (map.headerToField.values.none { it == ContactImportEngine.Field.NAME }) {
                                        error = tr("يجب ربط عمود بالاسم")
                                        return@MapStep
                                    }
                                    val existing = if (entityKind == "customers") {
                                        customers.associate { it.name.trim().lowercase() to (it.id to it.debt) }
                                    } else {
                                        suppliers.associate { it.name.trim().lowercase() to (it.id to it.debt) }
                                    }
                                    val r = ContactImportEngine.dryRun(sheet.headers, fullRows, map, existing, onDuplicate)
                                    dryRun = UiDryRun(
                                        r.totalRows, r.valid, r.toInsert, r.toUpdate, r.skipped,
                                        r.issues.map { "صف ${it.rowIndex}: ${it.message}" },
                                        r.sample.map { Triple(it.action, it.name, listOf(it.phone, it.address).filter { s -> s.isNotBlank() }.joinToString(" · ").ifBlank { "—" }) }
                                    )
                                }
                            }
                            step = ImportStep.PREVIEW
                        }
                    )
                    ImportStep.PREVIEW -> PreviewStep(
                        dryRun = dryRun,
                        fileName = selectedName,
                        onBack = { step = ImportStep.MAP },
                        onCommit = {
                            val sheet = selectedSheet ?: return@PreviewStep
                            when (entityKind) {
                                "products" -> {
                                    val map = mapping ?: return@PreviewStep
                                    onCommitProducts(sheet.headers, fullRows, map, onDuplicate)
                                }
                                "customers" -> {
                                    val map = contactMapping ?: return@PreviewStep
                                    onCommitCustomers(sheet.headers, fullRows, map, onDuplicate)
                                }
                                else -> {
                                    val map = contactMapping ?: return@PreviewStep
                                    onCommitSuppliers(sheet.headers, fullRows, map, onDuplicate)
                                }
                            }
                            commitMessage = tr("تم إرسال أمر الاستيراد — راقب رسالة النجاح في الشريط")
                            step = ImportStep.DONE
                        }
                    )
                    ImportStep.DONE -> DoneStep(
                        message = commitMessage,
                        onAgain = {
                            step = ImportStep.PICK
                            report = null
                            selectedSheet = null
                            mapping = null
                            dryRun = null
                            commitMessage = null
                            error = null
                            fullRows = emptyList()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StepIndicator(step: ImportStep) {
    val steps = listOf(
        ImportStep.PICK to tr("اختيار"),
        ImportStep.MAP to tr("ربط"),
        ImportStep.PREVIEW to tr("معاينة"),
        ImportStep.DONE to tr("تم")
    )
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { index, (s, label) ->
            val active = s.ordinal <= step.ordinal
            val current = s == step
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(if (current) 28.dp else 22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                current -> cs.primary
                                active -> cs.primary.copy(alpha = 0.35f)
                                else -> sc.cardBorder
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (active && !current) {
                        Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    } else {
                        Text(
                            "${index + 1}",
                            color = if (current) Color.White else cs.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (current) cs.primary else cs.onSurfaceVariant,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal
                )
            }
            if (index < steps.lastIndex) {
                Box(
                    Modifier
                        .weight(0.35f)
                        .height(2.dp)
                        .background(if (s.ordinal < step.ordinal) cs.primary.copy(alpha = 0.5f) else sc.cardBorder)
                )
            }
        }
    }
}

@Composable
private fun PickStep(canImport: Boolean, loading: Boolean, onPick: () -> Unit) {
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Filled.UploadFile, null, modifier = Modifier.size(48.dp), tint = cs.primary)
            Text(
                stringResource(R.string.import_pick_file),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.import_read_only_note),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onPick,
                enabled = canImport && !loading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.FolderOpen, null)
                Spacer(Modifier.width(8.dp))
                Text(tr("اختيار ملف"), fontWeight = FontWeight.Bold)
            }
            Text(
                tr("الصيغ المدعومة: XLSX · CSV · TSV · SQLite"),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MapStep(
    report: ImportSourceAnalyzer.Report?,
    selectedSheet: ImportSourceAnalyzer.SheetPreview?,
    entityKind: String,
    productMapping: ProductImportEngine.Mapping?,
    contactMapping: ContactImportEngine.Mapping?,
    onSelectSheet: (ImportSourceAnalyzer.SheetPreview) -> Unit,
    onProductMappingChange: (Int, ProductImportEngine.Field) -> Unit,
    onContactMappingChange: (Int, ContactImportEngine.Field) -> Unit,
    onDuplicate: String,
    onDuplicateChange: (String) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    if (report == null) {
        Text(tr("لا يوجد تقرير تحليل"))
        return
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(report.fileName, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${stringResource(R.string.import_format)}: ${report.format}", style = MaterialTheme.typography.bodySmall)
            report.warnings.forEach {
                Text("• $it", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }

    if (report.sheets.size > 1) {
        Text(tr("اختر الورقة / الجدول"), fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            report.sheets.forEach { sheet ->
                FilterChip(
                    selected = selectedSheet?.name == sheet.name,
                    onClick = { onSelectSheet(sheet) },
                    label = { Text("${sheet.name} (${sheet.rows})") }
                )
            }
        }
    }

    val sheet = selectedSheet
    val hasMap = if (entityKind == "products") productMapping != null else contactMapping != null
    if (sheet != null && hasMap) {
        Text(
            if (entityKind == "products") tr("ربط الأعمدة بحقول المنتج") else tr("ربط الأعمدة بحقول جهة الاتصال"),
            fontWeight = FontWeight.SemiBold
        )
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cs.surface),
            border = BorderStroke(1.dp, sc.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sheet.headers.forEachIndexed { idx, header ->
                    if (header.isBlank()) return@forEachIndexed
                    var expanded by remember { mutableStateOf(false) }
                    val label = if (entityKind == "products") {
                        (productMapping?.headerToField?.get(idx) ?: ProductImportEngine.Field.SKIP).labelAr
                    } else {
                        (contactMapping?.headerToField?.get(idx) ?: ContactImportEngine.Field.SKIP).labelAr
                    }
                    val isName = if (entityKind == "products") {
                        productMapping?.headerToField?.get(idx) == ProductImportEngine.Field.NAME
                    } else {
                        contactMapping?.headerToField?.get(idx) == ContactImportEngine.Field.NAME
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(header, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.weight(1.1f)) {
                            OutlinedButton(
                                onClick = { expanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, color = if (isName) cs.primary else cs.onSurface)
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                if (entityKind == "products") {
                                    ProductImportEngine.Field.entries.forEach { field ->
                                        DropdownMenuItem(
                                            text = { Text(field.labelAr + if (field.required) " *" else "") },
                                            onClick = { onProductMappingChange(idx, field); expanded = false }
                                        )
                                    }
                                } else {
                                    ContactImportEngine.Field.entries.forEach { field ->
                                        DropdownMenuItem(
                                            text = { Text(field.labelAr + if (field.required) " *" else "") },
                                            onClick = { onContactMappingChange(idx, field); expanded = false }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Text(tr("عند وجود سجل بنفس الاسم"), fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = onDuplicate == "update", onClick = { onDuplicateChange("update") }, label = { Text(tr("تحديث")) })
            FilterChip(selected = onDuplicate == "skip", onClick = { onDuplicateChange("skip") }, label = { Text(tr("تجاهل")) })
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr("رجوع"))
        }
        Button(onClick = onNext, enabled = sheet != null && hasMap, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
            Text(tr("معاينة"))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PreviewStep(
    dryRun: UiDryRun?,
    fileName: String?,
    onBack: () -> Unit,
    onCommit: () -> Unit
) {
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    if (dryRun == null) {
        Text(tr("لا توجد معاينة"))
        return
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(fileName ?: "", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatPill(tr("صفوف"), "${dryRun.totalRows}", cs.primary)
                StatPill(tr("جديد"), "${dryRun.toInsert}", Color(0xFF059669))
                StatPill(tr("تحديث"), "${dryRun.toUpdate}", Color(0xFF2563EB))
                StatPill(tr("تجاهل"), "${dryRun.skipped}", cs.onSurfaceVariant)
            }
        }
    }

    if (dryRun.issues.isNotEmpty()) {
        WarningCard(dryRun.issues.take(8).joinToString("\n"))
    }

    if (dryRun.sample.isNotEmpty()) {
        Text(tr("عينة النتائج"), fontWeight = FontWeight.SemiBold)
        dryRun.sample.forEach { (action, title, sub) ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surface),
                border = BorderStroke(1.dp, sc.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val color = when (action) {
                        "NEW" -> Color(0xFF059669)
                        "UPDATE" -> Color(0xFF2563EB)
                        else -> cs.onSurfaceVariant
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.12f)) {
                        Text(
                            action,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = color,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    Text(
        tr("ملاحظة: الاستيراد يضبط المخزون مباشرة دون قيود شراء/صندوق تلقائية."),
        style = MaterialTheme.typography.bodySmall,
        color = cs.onSurfaceVariant
    )

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr("رجوع"))
        }
        Button(
            onClick = onCommit,
            enabled = dryRun.valid > 0,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
        ) {
            Icon(Icons.Filled.DoneAll, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr("تنفيذ الاستيراد"), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DoneStep(message: String?, onAgain: () -> Unit) {
    val sc = LocalSmartStoreColors.current
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = sc.subtleSurface),
        border = BorderStroke(1.dp, sc.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF059669), modifier = Modifier.size(56.dp))
            Text(tr("اكتملت العملية"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                message ?: tr("تم إرسال أمر الاستيراد"),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onAgain, shape = RoundedCornerShape(14.dp)) {
                Text(tr("استيراد ملف آخر"))
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, color = color, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WarningCard(text: String, danger: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (danger) cs.errorContainer else cs.tertiaryContainer.copy(alpha = 0.4f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                if (danger) Icons.Filled.Error else Icons.Filled.Info,
                null,
                tint = if (danger) cs.error else cs.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}
