package com.smartstore.app.ui
import com.smartstore.app.AppStrings

import android.net.Uri
import android.app.Activity
import com.smartstore.app.AppLanguage
import com.smartstore.app.R
import com.smartstore.app.data.InvoiceLine
import com.smartstore.app.data.Customer
import com.smartstore.app.data.PurchaseLine
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.CompositionLocalProvider
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartstore.app.data.Product
import com.smartstore.app.data.FinancialYear
import com.smartstore.app.data.AdminAuditLog
import com.smartstore.app.data.Supplier
import com.smartstore.app.data.CashEntry
import com.smartstore.app.data.Expense
import com.smartstore.app.data.Purchase
import com.smartstore.app.data.Sale
import com.smartstore.app.data.UserAccount
import com.smartstore.app.data.UserRole
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale


/* رقم مالي على سطر واحد: يصغّر الخط تلقائياً حتى يتسع للعرض */
@Composable
internal fun FitValueText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    minFontSize: Float = 9f
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val maxWidth = constraints.maxWidth
        var size = style.fontSize.value.takeIf { it > 0f } ?: 18f
        while (size > minFontSize &&
            measurer.measure(AnnotatedString(text), style.copy(fontSize = size.sp), maxLines = 1).size.width > maxWidth
        ) size -= 0.5f
        Text(
            text = text,
            color = color,
            style = style,
            fontSize = size.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Label that stays on one line in every language: it shrinks the font until the text fits its width. */
@Composable
internal fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    minFontSize: Float = 11f
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxWidth = constraints.maxWidth
        var size = style.fontSize.value.takeIf { it > 0f } ?: 14f
        while (size > minFontSize &&
            measurer.measure(AnnotatedString(text), style.copy(fontSize = size.sp), maxLines = 1).size.width > maxWidth
        ) size -= 0.5f
        Text(
            text = text,
            color = color,
            style = style,
            fontSize = size.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun SummaryLine(label: String, value: String, color: Color) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FitText(label, modifier = Modifier.weight(1f))
        FitValueText(
            text = value,
            color = color,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f)
        )
    }
}

/* ================= نقطة البيع (Seamless POS + Camera Barcode) ================= */
