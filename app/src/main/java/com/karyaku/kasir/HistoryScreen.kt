package com.karyaku.kasir

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Money
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Warning
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karyaku.kasir.data.local.TransactionEntity
import com.karyaku.kasir.data.local.UserEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    transactions: List<TransactionEntity>,
    viewModel: PosViewModel,
    settingsManager: SettingsManager,
    currentUser: UserEntity
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val featureConfig by FeatureVisibilityManager.configFlow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        FeatureVisibilityManager.ensureLoaded(context)
    }
    val isCashierRole = currentUser.role == "CASHIER"
    val showFullReportCards = !isCashierRole
    val showOmzetAndDetailCard = !isCashierRole || featureConfig.cashierCanViewOmzet
    val showChartsAndAlerts = !isCashierRole || featureConfig.cashierCanViewChartsAndAlerts
    val showTxHistoryAndDp = !isCashierRole || featureConfig.cashierCanViewTxHistory
    val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    val lang = settingsManager.language

    val bestSellers by viewModel.bestSellers.collectAsStateWithLifecycle()
    val inventoryValue by viewModel.inventoryValue.collectAsStateWithLifecycle()
    val netProfit by viewModel.netProfit.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val rawMaterials by viewModel.rawMaterials.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val shifts by viewModel.shifts.collectAsStateWithLifecycle()

    val lowStockProducts = remember(products) {
        products.filter { !it.isService && it.stock <= 5 && it.stock >= 0 }
    }

    val expiringProducts = remember(products) {
        val thirtyDaysFromNow = System.currentTimeMillis() + (30L * 24 * 60 * 60 * 1000)
        products.filter { it.expiryDate > 0 && it.expiryDate <= thirtyDaysFromNow }
    }

    var selectedTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
    var dateFilter by remember { mutableStateOf("TODAY") }
    val initialRangeEnd = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }
    val initialRangeStart = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -7)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    var rangeStartMillis by remember { mutableStateOf(initialRangeStart) }
    var rangeEndMillis by remember { mutableStateOf(initialRangeEnd) }
    var showRangeDialog by remember { mutableStateOf(false) }
    var pickingRangeTarget by remember { mutableStateOf("START") } // "START" | "END"
    var showCustomDatePicker by remember { mutableStateOf(false) }
    var showFinanceReport by remember { mutableStateOf(false) }
    var showResetOmzetAuth by remember { mutableStateOf(false) }

    val resetPrefs = remember { context.getSharedPreferences("zokas_finance_reset", Context.MODE_PRIVATE) }
    var revenueResetTimestamp by remember {
        mutableStateOf(resetPrefs.getLong("revenue_reset_timestamp", 0L))
    }

    var transactionsToExport by remember { mutableStateOf<List<TransactionEntity>>(emptyList()) }

    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val startOfWeek = Calendar.getInstance().apply {
        firstDayOfWeek = Calendar.MONDAY
        set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        if (timeInMillis > System.currentTimeMillis()) {
            add(Calendar.DAY_OF_YEAR, -7)
        }
    }.timeInMillis

    val startOfMonth = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val normalizedRangeStart = remember(rangeStartMillis, rangeEndMillis) {
        val minMillis = minOf(rangeStartMillis, rangeEndMillis)
        Calendar.getInstance().apply {
            timeInMillis = minMillis
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val normalizedRangeEnd = remember(rangeStartMillis, rangeEndMillis) {
        val maxMillis = maxOf(rangeStartMillis, rangeEndMillis)
        Calendar.getInstance().apply {
            timeInMillis = maxMillis
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun matchesSelectedPeriod(ts: Long): Boolean {
        if (ts < revenueResetTimestamp) return false
        return when (dateFilter) {
            "TODAY" -> ts >= startOfToday
            "THIS_WEEK" -> ts >= startOfWeek
            "THIS_MONTH" -> ts >= startOfMonth
            "DATE_RANGE", "CUSTOM_DATE" -> ts in normalizedRangeStart..normalizedRangeEnd
            else -> true
        }
    }

    val filteredTransactions = transactions.filter { matchesSelectedPeriod(it.timestamp) }
    val filteredCashFlows = cashFlows.filter { matchesSelectedPeriod(it.timestamp) }
    val filteredExpenses = expenses.filter { matchesSelectedPeriod(it.timestamp) }
    val filteredShifts = shifts.filter { matchesSelectedPeriod(it.startTime) }
    val filteredPurchases = purchases.filter { matchesSelectedPeriod(it.timestamp) }
    val filteredAuditLogs = auditLogs.filter { matchesSelectedPeriod(it.timestamp) }

    val shortDateFmt = remember { SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")) }
    val periodDisplayLabel = remember(dateFilter, normalizedRangeStart, normalizedRangeEnd) {
        when (dateFilter) {
            "TODAY" -> "Hari Ini (${shortDateFmt.format(Date())})"
            "THIS_WEEK" -> "Minggu Ini"
            "THIS_MONTH" -> "Bulan Ini (${SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(Date())})"
            "DATE_RANGE", "CUSTOM_DATE" -> "${shortDateFmt.format(Date(normalizedRangeStart))} s/d ${shortDateFmt.format(Date(normalizedRangeEnd))}"
            else -> "Semua Periode"
        }
    }

    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val success = ExcelExporter.exportTransactionsToExcel(context, uri, transactionsToExport)
                if (success) {
                    Toast.makeText(context, "Excel Transaksi berhasil diekspor!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Gagal ekspor Excel.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val createShiftExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val success = ExcelExporter.exportShiftsToExcel(context, uri, shifts)
                if (success) {
                    Toast.makeText(context, "Laporan Shift berhasil diekspor!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Gagal ekspor Laporan Shift.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                exportTransactionsToPdfDetailed(context, uri, transactionsToExport, dateFormat, viewModel, settingsManager)
            }
        }
    }

    val createUniversalExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = UniversalBookkeepingExporter.exportUniversalBookkeepingExcel(
                    context = context,
                    uri = uri,
                    viewModel = viewModel,
                    settingsManager = settingsManager,
                    transactions = filteredTransactions,
                    shifts = filteredShifts,
                    cashFlows = filteredCashFlows,
                    expenses = filteredExpenses,
                    products = products,
                    rawMaterials = rawMaterials,
                    purchases = filteredPurchases,
                    auditLogs = filteredAuditLogs,
                    periodLabel = periodDisplayLabel
                )
                if (ok) {
                    Toast.makeText(context, "Buku Pembukuan Lengkap (Excel) berhasil diekspor!", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "Gagal mengekspor Buku Pembukuan Excel.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val createUniversalPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                UniversalBookkeepingExporter.exportUniversalBookkeepingPdf(
                    context = context,
                    uri = uri,
                    viewModel = viewModel,
                    settingsManager = settingsManager,
                    transactions = filteredTransactions,
                    shifts = filteredShifts,
                    cashFlows = filteredCashFlows,
                    expenses = filteredExpenses,
                    products = products,
                    rawMaterials = rawMaterials,
                    purchases = filteredPurchases,
                    auditLogs = filteredAuditLogs,
                    periodLabel = periodDisplayLabel
                )
            }
        }
    }

    val taxPrefs = remember { context.getSharedPreferences("zokas_tax_ext", Context.MODE_PRIVATE) }
    val isTaxInclusive = remember { taxPrefs.getBoolean("is_tax_inclusive", false) }
    val currentTaxRate = settingsManager.taxPercent

    val validTransactions = filteredTransactions.filter { it.status == "SUCCESS" }
    val totalOmzet = validTransactions.sumOf { it.totalPrice }
    val totalHpp = validTransactions.sumOf { it.totalCost }

    val totalPajakTerkumpul = remember(validTransactions) {
        validTransactions.sumOf { tx -> tx.taxAmount.coerceAtLeast(0L) }
    }
    val omzetBersihTanpaPajak = (totalOmzet - totalPajakTerkumpul).coerceAtLeast(0L)
    val labaKotor = omzetBersihTanpaPajak - totalHpp

    val totalCashIn = filteredCashFlows.filter { it.type == "IN" }.sumOf { it.amount }
    val totalCashOut = filteredCashFlows.filter { it.type == "OUT" }.sumOf { it.amount }
    val totalOperationalExpenses = filteredExpenses.sumOf { it.amount }
    val penjualanTunai = validTransactions.filter { it.paymentMethod == "CASH" }.sumOf { it.totalPrice }
    val penjualanNonTunai = validTransactions.filter { it.paymentMethod != "CASH" }.sumOf { it.totalPrice }
    val saldoLaciTunai = (penjualanTunai + totalCashIn - totalCashOut).coerceAtLeast(0L)
    val labaBersih = labaKotor - totalCashOut - totalOperationalExpenses

    val chartBarColor = MaterialTheme.colorScheme.primary
    val chartAxisColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    val chartTextColorArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    if (showRangeDialog) {
        AlertDialog(
            onDismissRequest = { showRangeDialog = false },
            title = { Text("Pilih Range Tanggal", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Tentukan tanggal awal dan akhir (misal 10 Nov s/d 20 Nov) untuk menyaring seluruh data pembukuan:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            pickingRangeTarget = "START"
                            showCustomDatePicker = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Dari Tanggal: ${shortDateFmt.format(Date(normalizedRangeStart))}", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            pickingRangeTarget = "END"
                            showCustomDatePicker = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Sampai Tanggal: ${shortDateFmt.format(Date(normalizedRangeEnd))}", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        dateFilter = "DATE_RANGE"
                        showRangeDialog = false
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Terapkan Range", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRangeDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showCustomDatePicker) {
        val initMillis = if (pickingRangeTarget == "START") normalizedRangeStart else normalizedRangeEnd
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initMillis)
        DatePickerDialog(
            onDismissRequest = { showCustomDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val picked = datePickerState.selectedDateMillis ?: initMillis
                    if (pickingRangeTarget == "START") {
                        rangeStartMillis = picked
                        if (picked > rangeEndMillis) rangeEndMillis = picked
                    } else {
                        rangeEndMillis = picked
                        if (picked < rangeStartMillis) rangeStartMillis = picked
                    }
                    dateFilter = "DATE_RANGE"
                    showCustomDatePicker = false
                }) {
                    Text("Pilih", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDatePicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showResetOmzetAuth) {
        OwnerSecurityAuthDialog(
            title = "Reset Total Omzet ke Rp 0",
            subtitle = "Semua ringkasan omzet, laba kotor, dan laba bersih akan dimulai ulang dari Rp 0. Verifikasi PIN Owner atau Sidik Jari:",
            users = users,
            activity = LocalActivity.current as? FragmentActivity,
            onSuccess = {
                val nowMillis = System.currentTimeMillis()
                revenueResetTimestamp = nowMillis
                resetPrefs.edit().putLong("revenue_reset_timestamp", nowMillis).apply()
                viewModel.addCashFlow("IN", 0L, "RESET LAPORAN OMZET KE RP 0 oleh ${currentUser.name}", currentUser)
                showResetOmzetAuth = false
                Toast.makeText(context, "Total Omzet & Laporan Keuangan berhasil direset ke Rp 0!", Toast.LENGTH_LONG).show()
            },
            onDismiss = { showResetOmzetAuth = false }
        )
    }

    if (selectedTransaction != null) {
        TransactionDetailDialog(
            transaction = selectedTransaction!!,
            viewModel = viewModel,
            settingsManager = settingsManager,
            currentUser = currentUser,
            lang = lang,
            onDismiss = { selectedTransaction = null }
        )
    }

    if (showFinanceReport) {
        AlertDialog(
            onDismissRequest = { showFinanceReport = false },
            icon = {
                Icon(
                    Icons.Default.Money,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    LanguageManager.tr("financial_report", lang),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "${LanguageManager.tr("period", lang)}: ${dateFilter.replace("_", " ")}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text(
                        LanguageManager.tr("revenue", lang),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(LanguageManager.tr("cash_sales", lang), color = MaterialTheme.colorScheme.onSurface)
                        Text(formatRupiah(penjualanTunai), color = MaterialTheme.colorScheme.onSurface)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(LanguageManager.tr("non_cash_sales", lang), color = MaterialTheme.colorScheme.onSurface)
                        Text(formatRupiah(penjualanNonTunai), color = MaterialTheme.colorScheme.onSurface)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            LanguageManager.tr("cash_in_add", lang),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatRupiah(totalCashIn),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text(
                        LanguageManager.tr("expenses", lang),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(LanguageManager.tr("total_cogs_cost", lang), color = MaterialTheme.colorScheme.onSurface)
                        Text(formatRupiah(totalHpp), color = MaterialTheme.colorScheme.onSurface)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            LanguageManager.tr("cash_out_op", lang),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatRupiah(totalCashOut),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            zokasText("Biaya Operasional (Listrik/Gaji/dll)", "Operational Expenses (Utilities/Payroll/etc.)", lang),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatRupiah(totalOperationalExpenses),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (totalPajakTerkumpul > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                zokasText("Titipan Pajak (PB1/PPN)", "Collected Tax (PB1/VAT)", lang),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                formatRupiah(totalPajakTerkumpul),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            zokasText("Estimasi Saldo Laci Tunai", "Estimated Cash Drawer Balance", lang),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            formatRupiah(saldoLaciTunai),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            LanguageManager.tr("net_profit", lang),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            formatRupiah(labaBersih),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showFinanceReport = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(LanguageManager.tr("close", lang)) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (showOmzetAndDetailCard) {
        item {
            val rangeChipLabel = remember(normalizedRangeStart, normalizedRangeEnd, dateFilter) {
                if (dateFilter == "DATE_RANGE" || dateFilter == "CUSTOM_DATE") {
                    val d1 = SimpleDateFormat("dd MMM", Locale("id", "ID")).format(Date(normalizedRangeStart))
                    val d2 = SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date(normalizedRangeEnd))
                    "$d1 - $d2"
                } else {
                    "Range Tanggal"
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf(
                    "TODAY" to zokasText("Hari Ini", "Today", lang),
                    "THIS_WEEK" to zokasText("Minggu Ini", "This Week", lang),
                    "THIS_MONTH" to zokasText("Bulan Ini", "This Month", lang),
                    "DATE_RANGE" to if (dateFilter == "DATE_RANGE" || dateFilter == "CUSTOM_DATE") rangeChipLabel else zokasText("Range Tanggal", "Date Range", lang)
                )
                items(filters.size) { index ->
                    val (key, label) = filters[index]
                    FilterChip(
                        selected = dateFilter == key || (key == "DATE_RANGE" && dateFilter == "CUSTOM_DATE"),
                        onClick = {
                            if (key == "DATE_RANGE") {
                                showRangeDialog = true
                            } else {
                                dateFilter = key
                            }
                        },
                        label = {
                            Text(
                                label,
                                fontSize = 12.sp,
                                fontWeight = if (dateFilter == key) FontWeight.Bold else FontWeight.Normal,
                                color = if (dateFilter == key)
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurface
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth().shadow(4.dp, RoundedCornerShape(16.dp)),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        LanguageManager.tr("total_revenue", lang),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatRupiah(totalOmzet),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${validTransactions.size} ${LanguageManager.tr("success_trx", lang)}",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${LanguageManager.tr("cash_payment", lang)}:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Text(
                            formatRupiah(penjualanTunai),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${LanguageManager.tr("non_cash_payment", lang)}:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Text(
                            formatRupiah(penjualanNonTunai),
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${LanguageManager.tr("gross_profit", lang)}:",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp
                        )
                        Text(
                            formatRupiah(labaKotor),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${LanguageManager.tr("net_profit", lang)}:",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Text(
                            formatRupiah(labaBersih),
                            color = if (labaBersih >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    if (totalPajakTerkumpul > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                zokasText("Titipan Pajak (PB1/PPN):", "Collected Tax (PB1/VAT):", lang),
                                color = MaterialTheme.colorScheme.tertiary,
                                fontSize = 12.sp
                            )
                            Text(
                                formatRupiah(totalPajakTerkumpul),
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    if (totalOperationalExpenses > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                zokasText("Biaya Operasional:", "Operational Expenses:", lang),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                            Text(
                                "- ${formatRupiah(totalOperationalExpenses)}",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "${LanguageManager.tr("total_cogs", lang)}:",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Text(
                            formatRupiah(totalHpp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showFinanceReport = true },
                            modifier = Modifier.weight(1.35f).defaultMinSize(minHeight = 44.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = zokasText("Detail Laporan", "Report Details", lang),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (currentUser.role == "OWNER") {
                            OutlinedButton(
                                onClick = { showResetOmzetAuth = true },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = zokasText("Reset Rp 0", "Reset to 0", lang),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        }
        if (showFullReportCards) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            LanguageManager.tr("inventory_value", lang),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            LanguageManager.tr("inventory_desc", lang),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        formatRupiah(inventoryValue),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            var showYieldDialog by remember { mutableStateOf(false) }
            var selectedProductId by remember { mutableStateOf<Long?>(null) }
            var productMenuExpanded by remember { mutableStateOf(false) }

            var rawKgStr by remember { mutableStateOf("") }
            var rawPriceStr by remember { mutableStateOf("") }
            var processCostStr by remember { mutableStateOf("") }
            var carcassKgStr by remember { mutableStateOf("") }
            var byproductKgStr by remember { mutableStateOf("") }
            var wasteKgStr by remember { mutableStateOf("") }

            var restockAddQtyStr by remember { mutableStateOf("") }
            var restockUnitCostStr by remember { mutableStateOf("") }

            var shrinkMode by remember { mutableStateOf("ACTUAL_REMAINING") } // "ACTUAL_REMAINING", "LOST_WEIGHT", "PERCENT"
            var shrinkInputStr by remember { mutableStateOf("") }
            var profileVersion by remember { mutableIntStateOf(0) }

            fun formatCleanNum(v: Double): String {
                if (v <= 0.0) return ""
                return String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
            }

            LaunchedEffect(products) {
                if (selectedProductId == null && products.isNotEmpty()) {
                    selectedProductId = products.first().id
                }
                products.forEach { p ->
                    DecimalStockTracker.loadPersistedStock(context, p.id, p.name, p.stock)
                }
            }

            val selectedTargetProduct = remember(products, selectedProductId) {
                products.find { it.id == selectedProductId } ?: products.firstOrNull()
            }

            LaunchedEffect(selectedTargetProduct?.id, profileVersion) {
                val target = selectedTargetProduct ?: return@LaunchedEffect
                val prof = YieldAndLossEngine.loadProductProfile(context, target.id, target.costPrice)
                rawKgStr = formatCleanNum(prof.rawKg)
                rawPriceStr = if (prof.rawCostPerKg > 0L) prof.rawCostPerKg.toString() else ""
                processCostStr = if (prof.extraProcessCost > 0L) prof.extraProcessCost.toString() else ""
                carcassKgStr = formatCleanNum(prof.carcassKg)
                byproductKgStr = formatCleanNum(prof.byproductKg)
                wasteKgStr = formatCleanNum(prof.wasteKg)
                restockAddQtyStr = ""
                restockUnitCostStr = if (target.costPrice > 0L) target.costPrice.toString() else ""
                shrinkInputStr = if (shrinkMode == "PERCENT" && prof.freezerShrinkPct > 0.0) formatCleanNum(prof.freezerShrinkPct) else ""
            }

            val (freezerLossTotal, belowHppLossTotal, wasteLossTotal) = remember(
                context, transactions, products, profileVersion
            ) {
                YieldAndLossEngine.persistAndReadTotals(context)
            }
            val latestProductBatch = remember(context, selectedTargetProduct?.id, profileVersion) {
                val pid = selectedTargetProduct?.id ?: 0L
                YieldAndLossEngine.getBatchesForProduct(context, pid).firstOrNull()
            }

            if (showYieldDialog) {
                val rKg = rawKgStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                val rCost = rawPriceStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val procCost = processCostStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val cKgRaw = carcassKgStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                val bKgRaw = byproductKgStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                val wKgExplicit = wasteKgStr.replace(',', '.').toDoubleOrNull()
                val exceedsRawInput = rKg > 0.0 && (cKgRaw + bKgRaw + (wKgExplicit ?: 0.0)) > (rKg + 1e-6)
                val cKg = if (rKg > 0.0) cKgRaw.coerceAtMost(rKg) else cKgRaw
                val bKg = if (rKg > 0.0) bKgRaw.coerceAtMost((rKg - cKg).coerceAtLeast(0.0)) else bKgRaw
                val autoRemainderLoss = if (rKg > 0.0) (rKg - cKg - bKg).coerceAtLeast(0.0) else 0.0
                val wKg = wKgExplicit?.coerceAtLeast(0.0) ?: autoRemainderLoss
                val targetId = selectedTargetProduct?.id ?: 0L
                val targetName = selectedTargetProduct?.name ?: ""
                val previewBatch = YieldAndLossEngine.calculateBatch(targetId, targetName, rKg, rCost, procCost, cKg, bKg, wKg)
                val totalModalPreview = Math.round(rKg * rCost) + procCost
                val batchLossRp = if (rCost > 0L && wKg > 0.0) Math.round(wKg * rCost) else 0L

                val curProdStock = selectedTargetProduct?.let {
                    DecimalStockTracker.loadPersistedStock(context, it.id, it.name, it.stock)
                } ?: 0.0
                val curProdUnit = selectedTargetProduct?.let { extractProductBaseUnit(it) } ?: "kg"
                val curProdHpp = selectedTargetProduct?.let {
                    if (it.costPrice > 0L) it.costPrice else YieldAndLossEngine.getProductCarcassHpp(it.id, 0L)
                } ?: 0L

                val addQtyVal = restockAddQtyStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                val addCostVal = restockUnitCostStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
                val previewAvgHpp = YieldAndLossEngine.computeWeightedAverageHpp(
                    oldStock = curProdStock,
                    oldHpp = curProdHpp,
                    addedStock = addQtyVal,
                    addedUnitCost = addCostVal
                )

                val shrinkValRaw = shrinkInputStr.replace(',', '.').toDoubleOrNull() ?: 0.0
                val computedLostQty = when (shrinkMode) {
                    "ACTUAL_REMAINING" -> if (shrinkInputStr.isNotBlank() && shrinkValRaw < curProdStock) (curProdStock - shrinkValRaw).coerceAtLeast(0.0) else 0.0
                    "LOST_WEIGHT" -> shrinkValRaw.coerceIn(0.0, curProdStock)
                    else -> (curProdStock * (shrinkValRaw / 100.0)).coerceIn(0.0, curProdStock)
                }
                val computedNextStock = (curProdStock - computedLostQty).coerceAtLeast(0.0)
                val computedShrinkPct = if (curProdStock > 1e-6) (computedLostQty / curProdStock) * 100.0 else 0.0
                val computedShrinkLossRp = Math.round(computedLostQty * curProdHpp)

                AlertDialog(
                    onDismissRequest = { showYieldDialog = false },
                    title = {
                        Text(
                            text = zokasText("Rendemen, Stok & Susut", "Yield, Stock & Shrinkage", lang),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (products.isNotEmpty()) {
                                Text(
                                    text = zokasText("Produk Target", "Target Product", lang),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { productMenuExpanded = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = if (selectedTargetProduct != null)
                                                "${selectedTargetProduct.name} (${String.format(Locale("id", "ID"), "%.2f", curProdStock)} $curProdUnit)"
                                            else
                                                zokasText("Pilih Produk", "Select Product", lang),
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        Icon(Icons.Default.List, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = productMenuExpanded,
                                        onDismissRequest = { productMenuExpanded = false }
                                    ) {
                                        products.forEach { prod ->
                                            val pStk = DecimalStockTracker.loadPersistedStock(context, prod.id, prod.name, prod.stock)
                                            val pUnit = extractProductBaseUnit(prod)
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "${prod.name} (${String.format(Locale("id", "ID"), "%.2f", pStk)} $pUnit)",
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                },
                                                onClick = {
                                                    selectedProductId = prod.id
                                                    productMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // 1. TAMBAH STOK & HPP RATA-RATA (UMUM UNTUK SEMUA USAHA)
                            Text(
                                text = zokasText("1. Tambah Stok & HPP Rata-Rata", "1. Add Stock & Average COGS", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2
                            )
                            if (selectedTargetProduct != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = restockAddQtyStr,
                                        onValueChange = { restockAddQtyStr = it },
                                        label = { Text(zokasText("Tambah ($curProdUnit)", "Add ($curProdUnit)", lang), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                        placeholder = { Text("0", fontSize = 11.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = restockUnitCostStr,
                                        onValueChange = { restockUnitCostStr = it.filter { c -> c.isDigit() } },
                                        label = { Text(zokasText("Modal/$curProdUnit", "Cost/$curProdUnit", lang), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                        placeholder = { Text("0", fontSize = 11.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (addQtyVal > 0.0) {
                                    Text(
                                        text = zokasText(
                                            "Stok Baru: ${String.format(Locale("id", "ID"), "%.2f", curProdStock + addQtyVal)} $curProdUnit • HPP Rata-Rata: ${formatRupiah(previewAvgHpp)}",
                                            "New Stock: ${String.format(Locale.US, "%.2f", curProdStock + addQtyVal)} $curProdUnit • Avg COGS: ${formatRupiah(previewAvgHpp)}",
                                            lang
                                        ),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (addQtyVal > 0.0) {
                                            val updatedDecStock = curProdStock + addQtyVal
                                            DecimalStockTracker.persistStock(context, selectedTargetProduct.id, selectedTargetProduct.name, updatedDecStock)
                                            val nextInt = Math.floor(updatedDecStock + 1e-6).toInt().coerceAtLeast(0)
                                            viewModel.updateProduct(
                                                selectedTargetProduct.copy(stock = nextInt, costPrice = previewAvgHpp),
                                                currentUser.id,
                                                currentUser.name
                                            )
                                            YieldAndLossEngine.saveProductProfile(
                                                context,
                                                ProductYieldProfile(
                                                    productId = selectedTargetProduct.id,
                                                    rawKg = rKg,
                                                    rawCostPerKg = rCost,
                                                    extraProcessCost = procCost,
                                                    carcassKg = cKg,
                                                    byproductKg = bKg,
                                                    wasteKg = wKg,
                                                    freezerShrinkPct = 0.0,
                                                    carcassHppPerKg = previewAvgHpp
                                                )
                                            )
                                            restockAddQtyStr = ""
                                            profileVersion++
                                            Toast.makeText(
                                                context,
                                                "Stok +${String.format(Locale("id", "ID"), "%.2f", addQtyVal)} $curProdUnit, HPP rata-rata ${formatRupiah(previewAvgHpp)}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = zokasText("Tambah Stok & HPP Rata-Rata", "Add Stock & Avg COGS", lang),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // 2. HITUNG HPP RENDEMEN / OLAHAN
                            Text(
                                text = zokasText("2. Hitung HPP Rendemen / Olahan", "2. Yield & Processing COGS", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = rawKgStr,
                                    onValueChange = { rawKgStr = it },
                                    label = { Text(zokasText("Bahan Baku", "Raw Input", lang), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text("0", fontSize = 11.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = rawPriceStr,
                                    onValueChange = { rawPriceStr = it.filter { c -> c.isDigit() } },
                                    label = { Text(zokasText("Harga/Satuan", "Cost/Unit", lang), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text("0", fontSize = 11.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = processCostStr,
                                onValueChange = { processCostStr = it.filter { c -> c.isDigit() } },
                                label = { Text(zokasText("Biaya Proses & Jasa (Rp)", "Process & Fee (Rp)", lang), fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                placeholder = { Text("0", fontSize = 11.sp) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = carcassKgStr,
                                    onValueChange = { carcassKgStr = it },
                                    label = { Text(zokasText("Hasil ($curProdUnit)", "Main ($curProdUnit)", lang), fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text("0", fontSize = 11.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = byproductKgStr,
                                    onValueChange = { byproductKgStr = it },
                                    label = { Text(zokasText("Sisa ($curProdUnit)", "Side ($curProdUnit)", lang), fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text("0", fontSize = 11.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = wasteKgStr,
                                    onValueChange = { wasteKgStr = it },
                                    label = { Text(zokasText("Susut ($curProdUnit)", "Loss ($curProdUnit)", lang), fontSize = 10.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text(String.format(Locale.US, "%.2f", autoRemainderLoss), fontSize = 10.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (exceedsRawInput) {
                                Text(
                                    text = zokasText(
                                        "Total output melebihi bahan baku (${String.format(Locale("id", "ID"), "%.2f", rKg)} $curProdUnit); nilai dibatasi otomatis.",
                                        "Total output exceeds raw input (${String.format(Locale.US, "%.2f", rKg)} $curProdUnit); clamped automatically.",
                                        lang
                                    ),
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(zokasText("Total Modal Batch: ${formatRupiah(totalModalPreview)}", "Total Batch Cost: ${formatRupiah(totalModalPreview)}", lang), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                    Text(zokasText("HPP Hasil Utama: ${formatRupiah(previewBatch.carcassHppPerKg)} / $curProdUnit", "Main Output COGS: ${formatRupiah(previewBatch.carcassHppPerKg)} / $curProdUnit", lang), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                                    Text(
                                        text = zokasText(
                                            "Susut Batch: ${String.format(Locale("id", "ID"), "%.2f", wKg)} $curProdUnit (${formatRupiah(batchLossRp)}) • Sampingan: HPP Rp 0",
                                            "Batch Loss: ${String.format(Locale.US, "%.2f", wKg)} $curProdUnit (${formatRupiah(batchLossRp)}) • Side: COGS Rp 0",
                                            lang
                                        ),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // 3. PENYESUAIAN SUSUT TIMBANGAN / PENYIMPANAN (OPSIONAL)
                            Text(
                                text = zokasText("3. Catat Susut Timbangan / Penyimpanan (Opsional)", "3. Record Scale / Storage Shrinkage (Optional)", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 2
                            )
                            if (selectedTargetProduct != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        "ACTUAL_REMAINING" to zokasText("Sisa Aktual", "Actual Left", lang),
                                        "LOST_WEIGHT" to zokasText("Selisih Susut", "Shrink Qty", lang),
                                        "PERCENT" to zokasText("Persen", "Percent", lang)
                                    ).forEach { (mKey, mLbl) ->
                                        FilterChip(
                                            selected = shrinkMode == mKey,
                                            onClick = {
                                                shrinkMode = mKey
                                                shrinkInputStr = ""
                                            },
                                            label = {
                                                Text(mLbl, fontSize = 10.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            }
                                        )
                                    }
                                }
                                val shrinkFieldLabel = when (shrinkMode) {
                                    "ACTUAL_REMAINING" -> zokasText("Sisa Aktual di Timbangan ($curProdUnit)", "Actual Remaining ($curProdUnit)", lang)
                                    "LOST_WEIGHT" -> zokasText("Jumlah Menyusut ($curProdUnit)", "Shrinkage Qty ($curProdUnit)", lang)
                                    else -> zokasText("Persen Susut (%)", "Shrinkage (%)", lang)
                                }
                                OutlinedTextField(
                                    value = shrinkInputStr,
                                    onValueChange = { shrinkInputStr = it },
                                    label = { Text(shrinkFieldLabel, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    placeholder = { Text("0", fontSize = 11.sp) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (computedLostQty > 0.0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = zokasText(
                                                    "Susut: ${String.format(Locale("id", "ID"), "%.2f", computedLostQty)} $curProdUnit (${String.format(Locale("id", "ID"), "%.1f", computedShrinkPct)}%) -> Sisa ${String.format(Locale("id", "ID"), "%.2f", computedNextStock)} $curProdUnit",
                                                    "Shrink: ${String.format(Locale.US, "%.2f", computedLostQty)} $curProdUnit (${String.format(Locale.US, "%.1f", computedShrinkPct)}%) -> Left ${String.format(Locale.US, "%.2f", computedNextStock)} $curProdUnit",
                                                    lang
                                                ),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2
                                            )
                                            Text(
                                                text = zokasText("Nilai Rugi Susut: ${formatRupiah(computedShrinkLossRp)}", "Shrinkage Loss: ${formatRupiah(computedShrinkLossRp)}", lang),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.error,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (computedLostQty > 0.0) {
                                            DecimalStockTracker.persistStock(context, selectedTargetProduct.id, selectedTargetProduct.name, computedNextStock)
                                            val nextInt = Math.floor(computedNextStock + 1e-6).toInt().coerceAtLeast(0)
                                            viewModel.updateProduct(
                                                selectedTargetProduct.copy(stock = nextInt),
                                                currentUser.id,
                                                currentUser.name
                                            )
                                            YieldAndLossEngine.addFreezerShrinkageLoss(computedShrinkLossRp)
                                            YieldAndLossEngine.persistAndReadTotals(context)
                                            YieldAndLossEngine.saveProductProfile(
                                                context,
                                                ProductYieldProfile(
                                                    productId = selectedTargetProduct.id,
                                                    rawKg = rKg,
                                                    rawCostPerKg = rCost,
                                                    extraProcessCost = procCost,
                                                    carcassKg = cKg,
                                                    byproductKg = bKg,
                                                    wasteKg = wKg,
                                                    freezerShrinkPct = computedShrinkPct,
                                                    carcassHppPerKg = curProdHpp
                                                )
                                            )
                                            shrinkInputStr = ""
                                            profileVersion++
                                            Toast.makeText(
                                                context,
                                                "Susut ${String.format(Locale("id", "ID"), "%.2f", computedLostQty)} $curProdUnit dicatat",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = zokasText("Terapkan Susut ke Stok", "Apply Shrinkage to Stock", lang),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    val target = selectedTargetProduct ?: return@Button
                                    YieldAndLossEngine.saveProductProfile(
                                        context,
                                        ProductYieldProfile(
                                            productId = target.id,
                                            rawKg = rKg,
                                            rawCostPerKg = rCost,
                                            extraProcessCost = procCost,
                                            carcassKg = cKg,
                                            byproductKg = bKg,
                                            wasteKg = wKg,
                                            freezerShrinkPct = 0.0,
                                            carcassHppPerKg = previewBatch.carcassHppPerKg
                                        )
                                    )
                                    if (batchLossRp > 0L) {
                                        YieldAndLossEngine.recordWasteLoss(batchLossRp)
                                        YieldAndLossEngine.persistAndReadTotals(context)
                                    }
                                    YieldAndLossEngine.saveBatchRecord(context, previewBatch)
                                    if (previewBatch.carcassHppPerKg > 0L) {
                                        viewModel.updateProduct(
                                            target.copy(costPrice = previewBatch.carcassHppPerKg),
                                            currentUser.id,
                                            currentUser.name
                                        )
                                    }
                                    profileVersion++
                                    Toast.makeText(
                                        context,
                                        "HPP ${target.name} tersimpan: ${formatRupiah(previewBatch.carcassHppPerKg)}",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(zokasText("Simpan HPP Rendemen Produk", "Save Product Yield COGS", lang), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showYieldDialog = false }) {
                            Text(zokasText("Tutup", "Close", lang), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = zokasText("Rendemen, Susut & Rugi", "Yield, Shrink & Loss", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (selectedTargetProduct != null && latestProductBatch != null && latestProductBatch.carcassHppPerKg > 0L)
                                    zokasText("HPP ${selectedTargetProduct.name}: ${formatRupiah(latestProductBatch.carcassHppPerKg)}/satuan", "${selectedTargetProduct.name} COGS: ${formatRupiah(latestProductBatch.carcassHppPerKg)}/unit", lang)
                                else
                                    zokasText("Atur stok, HPP & rendemen produk", "Manage stock, COGS & product yield", lang),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { showYieldDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(zokasText("Atur Yield", "Yield Setup", lang), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(zokasText("Susut Penyimpanan:", "Storage Shrinkage:", lang), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(formatRupiah(freezerLossTotal), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary, maxLines = 1)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(zokasText("Rugi di Bawah HPP:", "Below-COGS Loss:", lang), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(formatRupiah(belowHppLossTotal), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error, maxLines = 1)
                    }
                    if (wasteLossTotal > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(zokasText("Kerugian Waste / Rusak:", "Waste Loss:", lang), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                            Text(formatRupiah(wasteLossTotal), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        }
        if (showChartsAndAlerts) {
        item {
            val chartPrefs = remember { context.getSharedPreferences("zokas_report_chart_prefs", Context.MODE_PRIVATE) }
            var chartPeriod by remember { mutableStateOf(chartPrefs.getString("chart_period", "1W") ?: "1W") } // "1D", "1W", "1M", "6M", "CUSTOM"
            var chartType by remember { mutableStateOf(chartPrefs.getString("chart_type", "BAR") ?: "BAR") } // "BAR", "LINE", "WATERFALL", "COMBO", "SCATTER", "BULLET"
            var chartMetric by remember { mutableStateOf(chartPrefs.getString("chart_metric", "REVENUE") ?: "REVENUE") } // "REVENUE", "COGS", "GROSS_PROFIT", "NET_PROFIT"
            LaunchedEffect(chartPeriod, chartType, chartMetric) {
                chartPrefs.edit()
                    .putString("chart_period", chartPeriod)
                    .putString("chart_type", chartType)
                    .putString("chart_metric", chartMetric)
                    .apply()
            }
            var showChartSettingsWindow by remember { mutableStateOf(false) }

            val periodChoices = listOf(
                "1D" to zokasText("1 Hari", "1 Day", lang),
                "1W" to zokasText("1 Minggu", "1 Week", lang),
                "1M" to zokasText("1 Bulan", "1 Month", lang),
                "6M" to zokasText("6 Bulan", "6 Months", lang),
                "CUSTOM" to zokasText("Custom", "Custom", lang)
            )
            val chartTypeChoices = listOf(
                "BAR" to zokasText("Batang", "Bar", lang),
                "LINE" to zokasText("Garis", "Line", lang),
                "WATERFALL" to zokasText("Air Terjun", "Waterfall", lang),
                "COMBO" to zokasText("Kombinasi", "Combo", lang),
                "SCATTER" to zokasText("Sebar", "Scatter", lang),
                "BULLET" to zokasText("Bullet Chart", "Bullet Chart", lang)
            )
            val metricChoices = listOf(
                "REVENUE" to zokasText("Omzet", "Revenue", lang),
                "COGS" to zokasText("Modal (HPP)", "Cost (COGS)", lang),
                "GROSS_PROFIT" to zokasText("Laba Kotor", "Gross Profit", lang),
                "NET_PROFIT" to zokasText("Laba Bersih", "Net Profit", lang)
            )

            val activePeriodLabel = periodChoices.find { it.first == chartPeriod }?.second ?: chartPeriod
            val activeTypeLabel = chartTypeChoices.find { it.first == chartType }?.second ?: chartType
            val activeMetricLabel = metricChoices.find { it.first == chartMetric }?.second ?: chartMetric

            if (showChartSettingsWindow) {
                AlertDialog(
                    onDismissRequest = { showChartSettingsWindow = false },
                    title = {
                        Text(
                            text = zokasText("Pengaturan Grafik Laporan", "Report Chart Settings", lang),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = zokasText("Periode Waktu", "Time Period", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(periodChoices.size) { pIdx ->
                                    val (pKey, pLabel) = periodChoices[pIdx]
                                    val sel = chartPeriod == pKey
                                    FilterChip(
                                        selected = sel,
                                        onClick = {
                                            chartPeriod = pKey
                                            if (pKey == "CUSTOM") {
                                                showRangeDialog = true
                                            }
                                        },
                                        label = { Text(pLabel, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Text(
                                text = zokasText("Bentuk Grafik", "Chart Type", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(chartTypeChoices.size) { tIdx ->
                                    val (tKey, tLabel) = chartTypeChoices[tIdx]
                                    val sel = chartType == tKey
                                    FilterChip(
                                        selected = sel,
                                        onClick = { chartType = tKey },
                                        label = { Text(tLabel, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Text(
                                text = zokasText("Data yang Ditampilkan", "Displayed Metric", lang),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(metricChoices.size) { mIdx ->
                                    val (mKey, mLabel) = metricChoices[mIdx]
                                    val sel = chartMetric == mKey
                                    FilterChip(
                                        selected = sel,
                                        onClick = { chartMetric = mKey },
                                        label = { Text(mLabel, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { showChartSettingsWindow = false },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(zokasText("Terapkan", "Apply", lang), fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }

            data class ChartBucket(val label: String, val value: Long)

            fun txMetricValue(txList: List<com.karyaku.kasir.data.local.TransactionEntity>, startMs: Long, endMs: Long): Long {
                val subTxs = txList.filter { it.status == "SUCCESS" && it.timestamp in startMs..endMs }
                val omzet = subTxs.sumOf { it.totalPrice }
                val hpp = subTxs.sumOf { it.totalCost }
                val pajak = subTxs.sumOf { it.taxAmount.coerceAtLeast(0L) }
                val labaKotor = (omzet - pajak - hpp).coerceAtLeast(0L)
                val opExp = expenses.filter { it.timestamp in startMs..endMs }.sumOf { it.amount }
                val cashOut = cashFlows.filter { it.type == "OUT" && it.timestamp in startMs..endMs }.sumOf { it.amount }
                return when (chartMetric) {
                    "COGS" -> hpp
                    "GROSS_PROFIT" -> labaKotor
                    "NET_PROFIT" -> labaKotor - opExp - cashOut
                    else -> omzet
                }
            }

            val chartBuckets: List<ChartBucket> = remember(
                transactions, expenses, cashFlows, chartPeriod, chartMetric, normalizedRangeStart, normalizedRangeEnd
            ) {
                when (chartPeriod) {
                    "1D" -> {
                        val baseDay = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                        (0 until 6).map { idx ->
                            val s = baseDay + idx * 4L * 3600000L
                            val e = s + 4L * 3600000L - 1L
                            ChartBucket(String.format(Locale.US, "%02d:00", idx * 4), txMetricValue(transactions, s, e))
                        }
                    }
                    "1W" -> {
                        val fmt = SimpleDateFormat("dd/MM", Locale.getDefault())
                        (0 until 7).map { i ->
                            val offsetDays = 6 - i
                            val s = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, -offsetDays)
                                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            val e = s + 86399999L
                            ChartBucket(fmt.format(Date(s)), txMetricValue(transactions, s, e))
                        }
                    }
                    "1M" -> {
                        val fmt = SimpleDateFormat("dd/MM", Locale.getDefault())
                        (0 until 10).map { idx ->
                            val backDays = (9 - idx) * 3
                            val s = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, -backDays - 2)
                                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            val e = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, -backDays)
                                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
                            }.timeInMillis
                            ChartBucket(fmt.format(Date(e)), txMetricValue(transactions, s, e))
                        }
                    }
                    "6M" -> {
                        val fmt = SimpleDateFormat("MMM", Locale("id", "ID"))
                        (0 until 6).map { idx ->
                            val backMonths = 5 - idx
                            val calStart = Calendar.getInstance().apply {
                                add(Calendar.MONTH, -backMonths)
                                set(Calendar.DAY_OF_MONTH, 1)
                                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }
                            val calEnd = (calStart.clone() as Calendar).apply {
                                set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
                            }
                            ChartBucket(fmt.format(calStart.time), txMetricValue(transactions, calStart.timeInMillis, calEnd.timeInMillis))
                        }
                    }
                    else -> {
                        val totalSpan = (normalizedRangeEnd - normalizedRangeStart).coerceAtLeast(86400000L)
                        val segments = 7
                        val step = totalSpan / segments
                        val fmt = SimpleDateFormat("dd/MM", Locale.getDefault())
                        (0 until segments).map { idx ->
                            val s = normalizedRangeStart + idx * step
                            val e = if (idx == segments - 1) normalizedRangeEnd else (normalizedRangeStart + (idx + 1) * step - 1L)
                            ChartBucket(fmt.format(Date(s)), txMetricValue(transactions, s, e))
                        }
                    }
                }
            }

            val scatterColor = MaterialTheme.colorScheme.tertiary
            val lineColor = MaterialTheme.colorScheme.primary
            val waterfallPosColor = MaterialTheme.colorScheme.primary
            val waterfallNegColor = MaterialTheme.colorScheme.error
            val bulletTargetColor = MaterialTheme.colorScheme.error

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = zokasText("Grafik Laporan", "Report Chart", lang),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$activeMetricLabel • $activePeriodLabel • $activeTypeLabel",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { showChartSettingsWindow = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Default.Tune,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = zokasText("Pengaturan", "Settings", lang),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Canvas(modifier = Modifier.fillMaxWidth().height(215.dp)) {
                        val count = chartBuckets.size.coerceAtLeast(1)
                        val paddingLeft = 80f
                        val paddingBottom = 42f
                        val chartWidth = (size.width - paddingLeft).coerceAtLeast(1f)
                        val chartHeight = (size.height - paddingBottom).coerceAtLeast(1f)

                        val slotWidth = chartWidth / count
                        val barWidth = (slotWidth * 0.56f).coerceAtLeast(8f)

                        val values = chartBuckets.map { it.value }
                        val avgVal = if (values.isNotEmpty()) values.average().toLong() else 0L
                        val cumulativeVals = mutableListOf<Long>()
                        var runningSum = 0L
                        values.forEach { v ->
                            runningSum += v
                            cumulativeVals.add(runningSum)
                        }

                        val maxDataVal = when (chartType) {
                            "COMBO" -> maxOf(values.maxOrNull() ?: 0L, cumulativeVals.maxOrNull() ?: 0L)
                            "BULLET" -> maxOf(values.maxOrNull() ?: 0L, avgVal)
                            else -> values.maxOrNull() ?: 0L
                        }
                        val yAxisMax = if (maxDataVal <= 0L) 100000L else ((maxDataVal / 100000L) + 1L) * 100000L

                        val textPaint = android.graphics.Paint().apply {
                            color = chartTextColorArgb
                            textSize = 24f
                            textAlign = android.graphics.Paint.Align.RIGHT
                        }
                        val datePaint = android.graphics.Paint().apply {
                            color = chartTextColorArgb
                            textSize = 22f
                            textAlign = android.graphics.Paint.Align.CENTER
                        }

                        val ySteps = 4
                        for (i in 0..ySteps) {
                            val yValue = (yAxisMax / ySteps) * i
                            val yPos = chartHeight - ((yValue.toFloat() / yAxisMax.toFloat()) * chartHeight)

                            drawLine(
                                color = chartAxisColor,
                                start = Offset(paddingLeft, yPos),
                                end = Offset(size.width, yPos),
                                strokeWidth = 1f
                            )

                            val labelText = if (yValue == 0L) "0"
                            else if (yValue >= 1000000L) "${yValue / 1000000L}Jt"
                            else "${yValue / 1000L}rb"
                            drawContext.canvas.nativeCanvas.drawText(
                                labelText,
                                paddingLeft - 8f,
                                yPos + 8f,
                                textPaint
                            )
                        }

                        drawLine(
                            color = chartAxisColor,
                            start = Offset(paddingLeft, 0f),
                            end = Offset(paddingLeft, chartHeight),
                            strokeWidth = 2f
                        )
                        drawLine(
                            color = chartAxisColor,
                            start = Offset(paddingLeft, chartHeight),
                            end = Offset(size.width, chartHeight),
                            strokeWidth = 2f
                        )

                        if (chartType == "BULLET" && avgVal > 0L) {
                            val targetY = chartHeight - ((avgVal.toFloat() / yAxisMax.toFloat()) * chartHeight)
                            drawLine(
                                color = bulletTargetColor,
                                start = Offset(paddingLeft, targetY),
                                end = Offset(size.width, targetY),
                                strokeWidth = 2.5f
                            )
                        }

                        val linePath = androidx.compose.ui.graphics.Path()
                        val comboPath = androidx.compose.ui.graphics.Path()

                        chartBuckets.forEachIndexed { index, bucket ->
                            val centerX = paddingLeft + index * slotWidth + slotWidth / 2f
                            val leftX = centerX - barWidth / 2f
                            val valHeight = (bucket.value.toFloat() / yAxisMax.toFloat()) * chartHeight
                            val topY = chartHeight - valHeight

                            when (chartType) {
                                "BAR" -> {
                                    drawRect(
                                        color = chartBarColor,
                                        topLeft = Offset(leftX, topY),
                                        size = Size(barWidth, valHeight)
                                    )
                                }
                                "LINE" -> {
                                    if (index == 0) linePath.moveTo(centerX, topY) else linePath.lineTo(centerX, topY)
                                    drawCircle(
                                        color = lineColor,
                                        radius = 6f,
                                        center = Offset(centerX, topY)
                                    )
                                }
                                "WATERFALL" -> {
                                    val prevCum = if (index == 0) 0L else cumulativeVals[index - 1]
                                    val currCum = cumulativeVals[index]
                                    val yStart = chartHeight - ((prevCum.toFloat() / yAxisMax.toFloat()) * chartHeight)
                                    val yEnd = chartHeight - ((currCum.toFloat() / yAxisMax.toFloat()) * chartHeight)
                                    val rectTop = minOf(yStart, yEnd)
                                    val rectH = Math.abs(yStart - yEnd).coerceAtLeast(3f)
                                    val wfColor = if (currCum >= prevCum) waterfallPosColor else waterfallNegColor
                                    drawRect(
                                        color = wfColor,
                                        topLeft = Offset(leftX, rectTop),
                                        size = Size(barWidth, rectH)
                                    )
                                    if (index > 0) {
                                        drawLine(
                                            color = chartAxisColor,
                                            start = Offset(paddingLeft + (index - 1) * slotWidth + slotWidth / 2f, yStart),
                                            end = Offset(centerX, yStart),
                                            strokeWidth = 1.5f
                                        )
                                    }
                                }
                                "COMBO" -> {
                                    drawRect(
                                        color = chartBarColor.copy(alpha = 0.75f),
                                        topLeft = Offset(leftX, topY),
                                        size = Size(barWidth, valHeight)
                                    )
                                    val cumVal = cumulativeVals[index]
                                    val cumY = chartHeight - ((cumVal.toFloat() / yAxisMax.toFloat()) * chartHeight)
                                    if (index == 0) comboPath.moveTo(centerX, cumY) else comboPath.lineTo(centerX, cumY)
                                    drawCircle(
                                        color = scatterColor,
                                        radius = 5.5f,
                                        center = Offset(centerX, cumY)
                                    )
                                }
                                "SCATTER" -> {
                                    drawCircle(
                                        color = scatterColor,
                                        radius = 8f,
                                        center = Offset(centerX, topY)
                                    )
                                    drawCircle(
                                        color = chartBarColor,
                                        radius = 3.5f,
                                        center = Offset(centerX, topY)
                                    )
                                }
                                "BULLET" -> {
                                    drawRect(
                                        color = chartAxisColor.copy(alpha = 0.22f),
                                        topLeft = Offset(leftX, 0f),
                                        size = Size(barWidth, chartHeight)
                                    )
                                    drawRect(
                                        color = chartBarColor,
                                        topLeft = Offset(leftX, topY),
                                        size = Size(barWidth, valHeight)
                                    )
                                    if (avgVal > 0L) {
                                        val targetY = chartHeight - ((avgVal.toFloat() / yAxisMax.toFloat()) * chartHeight)
                                        drawLine(
                                            color = bulletTargetColor,
                                            start = Offset(leftX - 4f, targetY),
                                            end = Offset(leftX + barWidth + 4f, targetY),
                                            strokeWidth = 4f
                                        )
                                    }
                                }
                            }

                            drawContext.canvas.nativeCanvas.drawText(
                                bucket.label,
                                centerX,
                                size.height - 10f,
                                datePaint
                            )
                        }

                        if (chartType == "LINE") {
                            drawPath(
                                path = linePath,
                                color = lineColor,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                            )
                        } else if (chartType == "COMBO") {
                            drawPath(
                                path = comboPath,
                                color = scatterColor,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.5f)
                            )
                        }
                    }
                }
            }
        }

        if (expiringProducts.isNotEmpty()) {
            item {
                Text(
                    "⚠️ ${LanguageManager.tr("expiring_items", lang)}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        expiringProducts.forEachIndexed { index, product ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    product.name,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(product.expiryDate)),
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (index < expiringProducts.size - 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.error.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            }
        }

        }
        if (showFullReportCards) {
        item {
            Text(
                LanguageManager.tr("staff_performance", lang),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val validUsers = users.filter { it.role != "OWNER" }
                    if (validUsers.isEmpty()) {
                        Text(
                            LanguageManager.tr("no_cashier_data", lang),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        validUsers.forEachIndexed { index, user ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        user.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val userTxCount = validTransactions.count { it.cashierName == user.name }
                                    Text(
                                        "$userTxCount ${LanguageManager.tr("trx_period", lang)}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        LanguageManager.tr("total_commission", lang),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        formatRupiah(user.totalCommission),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (index < validUsers.size - 1) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }

        // AKSES CEPAT DP & KAS BON (PIUTANG) LANGSUNG DI TAB LAPORAN
        }
        if (showTxHistoryAndDp) {
        item {
            val dpAndBonList = remember(transactions) {
                transactions.filter { tx ->
                    tx.status == "UNPAID" ||
                        tx.paymentMethod.contains("DP", ignoreCase = true) ||
                        tx.paymentMethod.contains("BON", ignoreCase = true)
                }
            }
            var showDpBonDialog by remember { mutableStateOf(false) }
            var txToSettle by remember { mutableStateOf<com.karyaku.kasir.data.local.TransactionEntity?>(null) }
            var settleCashInput by remember { mutableStateOf("") }

            if (txToSettle != null) {
                val target = txToSettle!!
                val alreadyPaid = target.cashReceived.coerceAtLeast(0L)
                val sisaHarusBayar = (target.totalPrice - alreadyPaid).coerceAtLeast(0L)
                AlertDialog(
                    onDismissRequest = { txToSettle = null; settleCashInput = "" },
                    title = { Text(zokasText("Pelunasan DP / Kas Bon #${target.id}", "Settle DP / Kas Bon #${target.id}", lang), fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(zokasText("Pelanggan: ${target.customerName}", "Customer: ${target.customerName}", lang), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(zokasText("Waktu Transaksi/DP: ${dateFormat.format(Date(target.timestamp))}", "Order/DP Time: ${dateFormat.format(Date(target.timestamp))}", lang), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(zokasText("Total Tagihan: ${formatRupiah(target.totalPrice)}", "Total Bill: ${formatRupiah(target.totalPrice)}", lang), fontSize = 12.sp)
                            Text(zokasText("Sudah Dibayar (DP): ${formatRupiah(alreadyPaid)}", "Already Paid (DP): ${formatRupiah(alreadyPaid)}", lang), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            Text(zokasText("Sisa Pelunasan: ${formatRupiah(sisaHarusBayar)}", "Remaining Due: ${formatRupiah(sisaHarusBayar)}", lang), fontSize = 13.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = settleCashInput,
                                onValueChange = { settleCashInput = it.filter { ch -> ch.isDigit() } },
                                label = { Text(zokasText("Nominal Pelunasan (Rp)", "Settlement Amount (Rp)", lang)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val paidNow = settleCashInput.toLongOrNull() ?: 0L
                                if (paidNow >= sisaHarusBayar) {
                                    viewModel.payUnpaidTransaction(target, paidNow, "CASH", currentUser) {
                                        Toast.makeText(context, "Pelunasan #${target.id} berhasil & waktu lunas tercatat!", Toast.LENGTH_SHORT).show()
                                        txToSettle = null
                                        settleCashInput = ""
                                    }
                                } else {
                                    Toast.makeText(context, "Nominal kurang dari sisa tagihan (${formatRupiah(sisaHarusBayar)})", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text(zokasText("LUNASI", "SETTLE", lang), fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { txToSettle = null; settleCashInput = "" }) {
                            Text(zokasText("Batal", "Cancel", lang))
                        }
                    }
                )
            }

            if (showDpBonDialog) {
                AlertDialog(
                    onDismissRequest = { showDpBonDialog = false },
                    title = { Text(zokasText("Riwayat & Daftar DP / Kas Bon", "DP & Kas Bon History", lang), fontWeight = FontWeight.Bold) },
                    text = {
                        if (dpAndBonList.isEmpty()) {
                            Text(zokasText("Belum ada transaksi DP maupun Kas Bon.", "No DP or Kas Bon transactions yet."), fontSize = 12.sp)
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(dpAndBonList, key = { it.id }) { itemTx ->
                                    val paidAmt = itemTx.cashReceived.coerceAtLeast(0L)
                                    val remAmt = (itemTx.totalPrice - paidAmt).coerceAtLeast(0L)
                                    val isSettled = itemTx.status == "SUCCESS" && remAmt == 0L
                                    val ledgerEntries = remember(itemTx.id, transactions) {
                                        DpLedgerTracker.getEntries(context, itemTx.id)
                                    }
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("Struk #${itemTx.id} • ${itemTx.customerName}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text(
                                                    if (isSettled) "LUNAS" else "BELUM LUNAS",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isSettled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                                )
                                            }
                                            Text("Waktu DP/Order: ${dateFormat.format(Date(itemTx.timestamp))}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (ledgerEntries.isNotEmpty()) {
                                                ledgerEntries.forEach { le ->
                                                    val qPart = if (le.qtySummary.isNotBlank()) " • Qty: ${le.qtySummary}" else ""
                                                    Text(
                                                        "• [${dateFormat.format(Date(le.timestamp))}] ${le.method}: ${formatRupiah(le.amount)}$qPart",
                                                        fontSize = 10.5.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                            Text("Total Tagihan: ${formatRupiah(itemTx.totalPrice)} | Dibayar: ${formatRupiah(paidAmt)} | Sisa: ${formatRupiah(remAmt)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            if (!isSettled && remAmt > 0L) {
                                                Button(
                                                    onClick = {
                                                        settleCashInput = remAmt.toString()
                                                        txToSettle = itemTx
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(34.dp),
                                                    contentPadding = PaddingValues(vertical = 2.dp),
                                                    shape = RoundedCornerShape(8.dp)
                                                ) {
                                                    Text("Lunasi Sisa ${formatRupiah(remAmt)}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showDpBonDialog = false }) { Text(zokasText("Tutup", "Close", lang)) }
                    }
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = zokasText("DP & Kas Bon (Piutang)", "DP & Kas Bon (Receivables)", lang),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        val activeUnpaidCount = dpAndBonList.count { it.status == "UNPAID" }
                        val totalRemBon = dpAndBonList.filter { it.status == "UNPAID" }.sumOf {
                            (it.totalPrice - it.cashReceived.coerceAtLeast(0L)).coerceAtLeast(0L)
                        }
                        Text(
                            text = zokasText("$activeUnpaidCount belum lunas • Sisa: ${formatRupiah(totalRemBon)}", "$activeUnpaidCount unpaid • Remaining: ${formatRupiah(totalRemBon)}", lang),
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showDpBonDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(zokasText("Lihat (${dpAndBonList.size})", "View (${dpAndBonList.size})", lang), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        }
        if (showFullReportCards) {
        // KARTU BUKU PEMBUKUAN UNIVERSAL (E-BOOK PDF & EXCEL MULTI-SHEET)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = zokasText("Buku Pembukuan Lengkap (Universal)", "Complete Bookkeeping Book (Universal)", lang),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = zokasText("Satukan Laba Rugi, Kas, Shift, Transaksi, Stok, Bahan Baku, PO, dan Log Audit dalam satu dokumen berlogo & identitas toko.", "Combine P&L, Cash, Shifts, Transactions, Stock, Raw Materials, PO, and Audit Logs in one branded document.", lang),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val storeSlug = (settingsManager.storeName ?: "ZoKas").replace(Regex("[^A-Za-z0-9]"), "_")
                                createUniversalExcelLauncher.launch("Buku_Pembukuan_${storeSlug}_${System.currentTimeMillis()}.xlsx")
                            },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(zokasText("EXCEL LENGKAP", "FULL EXCEL", lang), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                val storeSlug = (settingsManager.storeName ?: "ZoKas").replace(Regex("[^A-Za-z0-9]"), "_")
                                createUniversalPdfLauncher.launch("EBook_Pembukuan_${storeSlug}_${System.currentTimeMillis()}.pdf")
                            },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(zokasText("E-BOOK PDF", "PDF E-BOOK", lang), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            transactionsToExport = filteredTransactions
                            createExcelLauncher.launch("Zokas_Transaksi_${System.currentTimeMillis()}.xlsx")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) { Text(zokasText("EXCEL TRANSAKSI", "TX EXCEL", lang), fontSize = 12.sp) }

                    Button(
                        onClick = {
                            transactionsToExport = filteredTransactions
                            createPdfLauncher.launch("Zokas_Transaksi_${System.currentTimeMillis()}.pdf")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) { Text(zokasText("PDF TRANSAKSI", "TX PDF", lang), fontSize = 12.sp) }
                }

                Button(
                    onClick = {
                        if (shifts.isEmpty()) {
                            Toast.makeText(context, "Belum ada riwayat shift.", Toast.LENGTH_SHORT).show()
                        } else {
                            createShiftExcelLauncher.launch("Zokas_Laporan_Shift_${System.currentTimeMillis()}.xlsx")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(
                        Icons.Default.List,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        zokasText("EKSPOR EXCEL LAPORAN SHIFT (TUTUP KASIR)", "EXPORT SHIFT REPORT EXCEL (CLOSE SHIFT)", lang),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        }
        if (showTxHistoryAndDp) {
        item {
            Text(
                LanguageManager.tr("transaction_history", lang),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (filteredTransactions.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        LanguageManager.tr("no_trx_found", lang),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredTransactions) { tx ->
                val isVoided = tx.status == "VOIDED"
                val isUnpaid = tx.status == "UNPAID"

                val cardContainerColor = when {
                    isVoided -> MaterialTheme.colorScheme.errorContainer
                    isUnpaid -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val cardOnColor = when {
                    isVoided -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }

                Card(
                    modifier = Modifier.fillMaxWidth().clickable { selectedTransaction = tx },
                    colors = CardDefaults.cardColors(containerColor = cardContainerColor)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${LanguageManager.tr("receipt", lang)} #${tx.id}",
                                fontWeight = FontWeight.Bold,
                                textDecoration = if (isVoided) TextDecoration.LineThrough else TextDecoration.None,
                                color = cardOnColor
                            )
                            Text(dateFormat.format(Date(tx.timestamp)), color = cardOnColor)
                        }
                        Text(
                            "${LanguageManager.tr("customer", lang)}: ${tx.customerName} | ${LanguageManager.tr("kasir", lang)}: ${tx.cashierName}",
                            fontSize = 12.sp,
                            color = if (isVoided)
                                MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.75f)
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${LanguageManager.tr("total", lang)}: ${formatRupiah(tx.totalPrice)}",
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    isVoided -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                textDecoration = if (isVoided) TextDecoration.LineThrough else TextDecoration.None
                            )
                            if (isVoided) {
                                Text(
                                    LanguageManager.tr("void", lang),
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            if (isUnpaid) {
                                Text(
                                    LanguageManager.tr("bon", lang),
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
fun TransactionDetailDialog(
    transaction: TransactionEntity,
    viewModel: PosViewModel,
    settingsManager: SettingsManager,
    currentUser: UserEntity,
    lang: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    val itemsFlow = remember(transaction.id) { viewModel.getTransactionItems(transaction.id) }
    val txItems by itemsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var showReceipt by remember { mutableStateOf(false) }
    var showVoidPinDialog by remember { mutableStateOf(false) }
    var showRefundPinDialog by remember { mutableStateOf(false) }
    var showPayBonDialog by remember { mutableStateOf(false) }

    if (showReceipt) {
        ReceiptDialog(
            transaction = transaction,
            viewModel = viewModel,
            storeName = settingsManager.storeName ?: "ZoKas",
            storeAddress = settingsManager.storeAddress ?: "",
            storePhone = settingsManager.storePhone ?: "-",
            storeFooter = settingsManager.storeFooter ?: "Terima kasih!",
            settingsManager = settingsManager,
            onDismiss = { showReceipt = false }
        )
    }

    if (showVoidPinDialog) {
        VoidPinDialog(
            lang = lang,
            onDismiss = { showVoidPinDialog = false },
            onConfirm = { pin ->
                viewModel.voidTransaction(transaction, pin, currentUser) { success, message ->
                    showVoidPinDialog = false
                    if (success) {
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } else {
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }

    if (showRefundPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRefundPinDialog = false },
            title = { Text(LanguageManager.tr("refund_auth", lang)) },
            text = {
                Column {
                    Text(LanguageManager.tr("enter_pin", lang), color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it },
                        label = { Text(LanguageManager.tr("pin", lang)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.refundTransaction(transaction, pin, currentUser) { success, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            if (success) onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(LanguageManager.tr("refund", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showRefundPinDialog = false }) {
                    Text(LanguageManager.tr("batal", lang), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showPayBonDialog) {
        var cash by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPayBonDialog = false },
            title = { Text(LanguageManager.tr("bon_payment", lang)) },
            text = {
                Column {
                    Text(
                        "${LanguageManager.tr("total_bill", lang)}: ${formatRupiah(transaction.totalPrice)}",
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = cash,
                        onValueChange = { cash = it },
                        label = { Text(LanguageManager.tr("cash_received", lang)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val c = cash.toLongOrNull() ?: 0L
                        if (c >= transaction.totalPrice) {
                            viewModel.payUnpaidTransaction(transaction, c) {
                                viewModel.addCashFlow("IN", transaction.totalPrice, "Pelunasan Bon Struk #${transaction.id}", currentUser)
                                Toast.makeText(context, "BON Lunas & dicatat ke Kas Masuk", Toast.LENGTH_SHORT).show()
                                showPayBonDialog = false
                                onDismiss()
                            }
                        } else {
                            Toast.makeText(context, "Uang kurang!", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) { Text(LanguageManager.tr("pay", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showPayBonDialog = false }) {
                    Text(LanguageManager.tr("batal", lang), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (transaction.status == "SUCCESS" && currentUser.role == "OWNER") {
                    Button(
                        onClick = { showRefundPinDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) { Text(LanguageManager.tr("refund", lang)) }
                }

                if (transaction.status == "UNPAID") {
                    Button(
                        onClick = { showPayBonDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) { Text(LanguageManager.tr("pay_bon", lang)) }
                }

                Button(
                    onClick = { showReceipt = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(
                        Icons.Default.Print,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(LanguageManager.tr("print", lang))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(LanguageManager.tr("close", lang), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        title = { Text("${LanguageManager.tr("transaction_details", lang)} #${transaction.id}") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (transaction.status == "VOIDED") {
                    Text(
                        LanguageManager.tr("voided_msg", lang),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                if (transaction.status == "UNPAID") {
                    Text(
                        LanguageManager.tr("unpaid_msg", lang),
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Text(
                    "${LanguageManager.tr("date", lang)}: ${dateFormat.format(Date(transaction.timestamp))}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "${LanguageManager.tr("customer", lang)}: ${transaction.customerName}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val isCulinaryStore = settingsManager.businessType.equals("KULINER", ignoreCase = true)
                val cleanTableInfo = if (isCulinaryStore && transaction.tableName.isNotBlank()) " | ${transaction.tableName}" else ""
                Text(
                    "${LanguageManager.tr("kasir", lang)}: ${transaction.cashierName}$cleanTableInfo",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    zokasText("Metode Bayar: ${transaction.paymentMethod} | Status: ${transaction.status}", "Payment: ${transaction.paymentMethod} | Status: ${transaction.status}", lang),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (transaction.cashReceived > 0L) {
                    Text(
                        zokasText("Uang Diterima: ${formatRupiah(transaction.cashReceived)} | Kembali: ${formatRupiah(transaction.changeAmount)}", "Paid: ${formatRupiah(transaction.cashReceived)} | Change: ${formatRupiah(transaction.changeAmount)}", lang),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                if (txItems.isEmpty()) {
                    Text(
                        LanguageManager.tr("loading", lang),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 250.dp)) {
                        items(txItems) { item ->
                            val unitPrice = if (item.quantity > 0) item.subtotal / item.quantity else item.price
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.productName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "${item.quantity} x ${formatRupiah(unitPrice)}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (item.notes.isNotEmpty()) {
                                        Text(
                                            "${LanguageManager.tr("note", lang)}: ${item.notes}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.error,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    formatRupiah(item.subtotal),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "${LanguageManager.tr("total", lang)}:",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        formatRupiah(transaction.totalPrice),
                        fontWeight = FontWeight.Bold,
                        color = if (transaction.status == "VOIDED")
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else
                            MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    )
}

@Composable
fun VoidPinDialog(lang: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(LanguageManager.tr("supervisor_auth", lang)) },
        text = {
            Column {
                Text(LanguageManager.tr("enter_pin_cancel", lang), color = MaterialTheme.colorScheme.onSurface)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6) pin = it },
                    label = { Text(LanguageManager.tr("supervisor_pin", lang)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(LanguageManager.tr("cancel_trx", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(LanguageManager.tr("close", lang), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

private suspend fun exportTransactionsToPdfDetailed(
    context: Context,
    uri: Uri,
    transactions: List<TransactionEntity>,
    dateFormat: SimpleDateFormat,
    viewModel: PosViewModel,
    settingsManager: SettingsManager
) {
    try {
        val pdfDocument = PdfDocument()
        val textPaint = Paint().apply { textSize = 10f; color = android.graphics.Color.BLACK }
        val headerPaint = Paint().apply { textSize = 16f; isFakeBoldText = true; color = android.graphics.Color.BLACK; textAlign = Paint.Align.CENTER }
        val subHeaderPaint = Paint().apply { textSize = 12f; isFakeBoldText = true; color = android.graphics.Color.DKGRAY }
        val linePaint = Paint().apply { color = android.graphics.Color.BLACK; strokeWidth = 1f }

        var pageNumber = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
        var canvas = page.canvas
        var y = 40f

        val storeName = settingsManager.storeName ?: "ZoKas"
        val storeAddr = settingsManager.storeAddress ?: ""
        val storePhone = settingsManager.storePhone ?: ""
        val logoPath = settingsManager.storeLogoPath
        val logoBmp: Bitmap? = try {
            if (!logoPath.isNullOrBlank() && File(logoPath).exists()) {
                BitmapFactory.decodeFile(logoPath)
            } else {
                ContextCompat.getDrawable(context, R.drawable.logo_zokas)?.let { d ->
                    val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    d.setBounds(0, 0, 120, 120)
                    d.draw(c)
                    b
                }
            }
        } catch (_: Exception) { null }

        if (logoBmp != null) {
            canvas.drawBitmap(logoBmp, null, RectF(40f, 24f, 88f, 72f), null)
        }

        canvas.drawText(storeName.uppercase(), 297.5f, y, headerPaint); y += 20f
        if (storeAddr.isNotBlank()) { canvas.drawText(storeAddr, 297.5f, y, textPaint.apply { textAlign = Paint.Align.CENTER }); y += 14f }
        if (storePhone.isNotBlank()) { canvas.drawText("Telp: $storePhone", 297.5f, y, textPaint); y += 14f }
        textPaint.textAlign = Paint.Align.LEFT

        y += 14f
        canvas.drawLine(40f, y, 555f, y, linePaint); y += 10f
        canvas.drawLine(40f, y, 555f, y, linePaint); y += 20f

        canvas.drawText("Laporan Transaksi", 40f, y, subHeaderPaint); y += 16f
        canvas.drawText("Dicetak: ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())}", 40f, y, textPaint); y += 16f
        canvas.drawText("Jumlah: ${transactions.size} transaksi", 40f, y, textPaint); y += 20f

        canvas.drawLine(40f, y, 555f, y, linePaint); y += 16f

        for (tx in transactions) {
            if (y > 780f) {
                pdfDocument.finishPage(page)
                pageNumber++
                page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                canvas = page.canvas
                y = 40f
                canvas.drawText("${storeName.uppercase()} — Laporan Transaksi (Hal. $pageNumber)", 297.5f, y, headerPaint); y += 20f
                canvas.drawLine(40f, y, 555f, y, linePaint); y += 16f
            }

            canvas.drawText("Struk #${tx.id} | ${dateFormat.format(Date(tx.timestamp))}", 40f, y, subHeaderPaint); y += 16f
            canvas.drawText("Pelanggan: ${tx.customerName} | Kasir: ${tx.cashierName}", 40f, y, textPaint); y += 16f

            val items = viewModel.getTransactionItems(tx.id).first()

            if (items.isEmpty()) {
                canvas.drawText("- (Tidak ada rincian item) -", 50f, y, textPaint); y += 16f
            } else {
                for (item in items) {
                    if (y > 800f) {
                        pdfDocument.finishPage(page)
                        pageNumber++
                        page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNumber).create())
                        canvas = page.canvas
                        y = 40f
                    }
                    val unitPrice = if (item.quantity > 0) item.subtotal / item.quantity else item.price
                    val itemText = "  ${item.quantity}x ${item.productName} @ ${formatRupiah(unitPrice)}"
                    val subtotalText = formatRupiah(item.subtotal)
                    canvas.drawText(itemText, 40f, y, textPaint)
                    val textWidth = textPaint.measureText(subtotalText)
                    canvas.drawText(subtotalText, 555f - textWidth, y, textPaint)
                    y += 14f

                    if (item.notes.isNotEmpty()) {
                        canvas.drawText("     *Catatan: ${item.notes}", 40f, y, textPaint); y += 14f
                    }
                }
            }

            y += 4f
            canvas.drawLine(40f, y, 555f, y, linePaint); y += 16f

            val totalText = "TOTAL: ${formatRupiah(tx.totalPrice)}"
            val totalWidth = subHeaderPaint.measureText(totalText)
            canvas.drawText(totalText, 555f - totalWidth, y, subHeaderPaint); y += 24f
        }

        pdfDocument.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { pdfDocument.writeTo(it) }
        pdfDocument.close()
        Toast.makeText(context, "PDF berhasil diekspor", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Gagal ekspor PDF: ${e.message}", Toast.LENGTH_LONG).show()
    }
}
