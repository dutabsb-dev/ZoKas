package com.karyaku.kasir

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karyaku.kasir.data.local.AuditLogEntity
import com.karyaku.kasir.data.local.BranchEntity
import com.karyaku.kasir.data.local.UserEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ====================================================================
// SESI 2c, SESI 3, & SESI 5-6 — UPDATE SettingsScreen.kt:
//   1. Menambahkan SettingsTutorialCard di bagian paling atas halaman
//      Pengaturan untuk membuka TutorialCenterDialog (Sesi 5 & 6).
//   2. Konsolidasi pengaturan QRIS & Bank Transfer ke dalam
//      PaymentMethodManagementDialog (Sesi 2c).
//   3. Paksa Virtual Account / auto-detect transfer tetap nonaktif.
//   4. Sembunyikan SettingsCrmCard ketika enableCrmModule == false (Sesi 3).
//   5. Semua warna keras diubah menjadi adaptif MaterialTheme.colorScheme.*
// ====================================================================

@Composable
fun SettingsScreen(
    settingsManager: SettingsManager,
    isDarkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    isHighContrast: Boolean,
    onToggleHighContrast: () -> Unit,
    uiScale: Float,
    onChangeUiScale: (Float) -> Unit,
    language: String,
    onToggleLanguage: () -> Unit,
    onLogout: () -> Unit,
    auditLogs: List<AuditLogEntity>,
    currentUser: UserEntity,
    viewModel: PosViewModel,
    storeName: String?,
    onStoreNameChange: (String) -> Unit,
    storeLogoPath: String?,
    onLogoChange: (String) -> Unit
) {
    val context = LocalContext.current
    val lang = language

    var storeFooter by remember { mutableStateOf(settingsManager.storeFooter ?: "") }
    var storeAddress by remember { mutableStateOf(settingsManager.storeAddress ?: "") }
    var storePhone by remember { mutableStateOf(settingsManager.storePhone ?: "") }
    var taxPercent by remember { mutableStateOf(settingsManager.taxPercent.toString()) }
    var serviceChargePercent by remember { mutableStateOf(settingsManager.serviceChargePercent.toString()) }
    val taxPrefs = remember { context.getSharedPreferences("zokas_tax_ext", android.content.Context.MODE_PRIVATE) }
    var isTaxInclusive by remember { mutableStateOf(taxPrefs.getBoolean("is_tax_inclusive", false)) }
    var cashRoundingUnit by remember { mutableStateOf(taxPrefs.getInt("cash_rounding_unit", 0)) }
    var cfdThankYouMessage by remember { mutableStateOf(LocalCfdServerManager.getCustomThankYouMessage(context)) }

    var appModeState by remember { mutableStateOf(settingsManager.appMode) }
    val featureConfigState by FeatureVisibilityManager.configFlow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        FeatureVisibilityManager.ensureLoaded(context)
    }
    var businessTypeState by remember { mutableStateOf(settingsManager.businessType) }

    var currentPaymentMethods by remember { mutableStateOf(settingsManager.paymentMethods) }
    var qrisPayload by remember { mutableStateOf(settingsManager.qrisStaticPayload ?: "") }
    var enableQrisAutoDetect by remember { mutableStateOf(settingsManager.enableQrisAutoDetect) }
    var showPaymentMethodsDialog by remember { mutableStateOf(false) }

    var bankName by remember { mutableStateOf(settingsManager.bankName ?: "") }
    var bankAccountNumber by remember { mutableStateOf(settingsManager.bankAccountNumber ?: "") }
    var bankAccountName by remember { mutableStateOf(settingsManager.bankAccountName ?: "") }

    LaunchedEffect(Unit) {
        if (settingsManager.enableTransferAutoDetect) {
            settingsManager.enableTransferAutoDetect = false
        }
    }

    var hhStart by remember { mutableStateOf(settingsManager.happyHourStart) }
    var hhEnd by remember { mutableStateOf(settingsManager.happyHourEnd) }
    var hhDiscount by remember { mutableStateOf(settingsManager.happyHourDiscount.toString()) }
    var maxDiscountCap by remember { mutableStateOf(settingsManager.maxDiscountCap.toString()) }

    var enableMultiCurrency by remember { mutableStateOf(settingsManager.enableMultiCurrency) }
    var exchangeRateUsd by remember { mutableStateOf(settingsManager.exchangeRateUsd.toString()) }
    var isTableModeEnabled by remember { mutableStateOf(settingsManager.isTableModeEnabled) }
    var isBiometricEnabled by remember { mutableStateOf(settingsManager.isBiometricEnabled) }

    var enableOrderTypes by remember { mutableStateOf(settingsManager.enableOrderTypes) }
    var enableWholesale by remember { mutableStateOf(settingsManager.enableWholesale) }
    var enablePreOrder by remember { mutableStateOf(settingsManager.enablePreOrder) }
    var enableMembership by remember { mutableStateOf(settingsManager.enableMembership) }
    var enableSupplier by remember { mutableStateOf(settingsManager.enableSupplier) }
    var enableReservation by remember { mutableStateOf(settingsManager.enableReservation) }
    var enableFinance by remember { mutableStateOf(settingsManager.enableFinance) }
    var enableBomModule by rememberSaveable { mutableStateOf(isBomEnabledInContext(context)) }

    var enableHrModule by remember { mutableStateOf(settingsManager.enableHrModule) }
    var enableCrmModule by remember { mutableStateOf(settingsManager.enableCrmModule) }

    var enableBirthdayDiscount by remember { mutableStateOf(settingsManager.enableBirthdayDiscount) }
    var birthdayDiscountPercent by remember { mutableStateOf(settingsManager.birthdayDiscountPercent.toFloat()) }

    val dateFormat = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    var showChangePinDialog by remember { mutableStateOf(false) }
    var showAccountPhotoDialog by remember { mutableStateOf(false) }
    var showRestartDialog by remember { mutableStateOf(false) }
    var showUserManagementDialog by remember { mutableStateOf(false) }
    var showShiftHistory by remember { mutableStateOf(false) }
    var showRawMaterialDialog by remember { mutableStateOf(false) }
    var showMembershipDialog by remember { mutableStateOf(false) }
    var showSupplierDialog by remember { mutableStateOf(false) }
    var showPODialog by remember { mutableStateOf(false) }
    var showReservationDialog by remember { mutableStateOf(false) }
    var showExpenseDialog by remember { mutableStateOf(false) }
    var showReceivableDialog by remember { mutableStateOf(false) }
    var showPayableDialog by remember { mutableStateOf(false) }
    var showBranchManagementDialog by remember { mutableStateOf(false) }
    var showStockTransferDialog by remember { mutableStateOf(false) }
    var showCustomerManagementDialog by remember { mutableStateOf(false) }

    var showAttendanceDialog by remember { mutableStateOf(false) }
    var showPayrollDialog by remember { mutableStateOf(false) }
    var showBiometricDialog by remember { mutableStateOf(false) }
    var showTutorialDialog by remember { mutableStateOf(false) }
    var activeProactiveGuide by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (!ProactiveGuideManager.hasSeenGuide(context, ProactiveGuideManager.KEY_SETTINGS_SCREEN)) {
            activeProactiveGuide = ProactiveGuideManager.KEY_SETTINGS_SCREEN
        }
    }

    val users by viewModel.users.collectAsStateWithLifecycle()
    val shifts by viewModel.shifts.collectAsStateWithLifecycle()
    val rawMaterials by viewModel.rawMaterials.collectAsStateWithLifecycle()
    val memberships by viewModel.memberships.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val reservations by viewModel.reservations.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()

    val activeShift by viewModel.activeShift.collectAsStateWithLifecycle()
    val isBranchSwitchLocked by viewModel.isBranchSwitchLocked.collectAsStateWithLifecycle()
    val currentBranch by viewModel.currentBranch.collectAsStateWithLifecycle()
    val allBranches by viewModel.allBranches.collectAsStateWithLifecycle()

    val printerManager = remember { BluetoothPrinterManager(context) }
    var savedPrinterMac by remember { mutableStateOf(settingsManager.printerMacAddress) }
    var savedKitchenMac by remember { mutableStateOf(settingsManager.kitchenPrinterMacAddress) }
    var showPrinterDialog by remember { mutableStateOf(false) }
    var showKitchenDialog by remember { mutableStateOf(false) }
    var pairedPrinters by remember { mutableStateOf<List<BluetoothDevice>>(emptyList()) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms[Manifest.permission.BLUETOOTH_CONNECT] == true) {
            pairedPrinters = printerManager.getPairedPrinters()
            showPrinterDialog = true
        }
    }
    val kitchenPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms[Manifest.permission.BLUETOOTH_CONNECT] == true) {
            pairedPrinters = printerManager.getPairedPrinters()
            showKitchenDialog = true
        }
    }
    val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) {
            if (BackupHelper.backupDatabase(context, uri)) Toast.makeText(context, "Backup berhasil!", Toast.LENGTH_SHORT).show()
            else Toast.makeText(context, "Gagal melakukan backup.", Toast.LENGTH_SHORT).show()
        }
    }
    val restoreBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            if (BackupHelper.restoreDatabase(context, uri)) showRestartDialog = true
            else Toast.makeText(context, "Gagal restore database.", Toast.LENGTH_SHORT).show()
        }
    }

    val createExcelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportProductsToExcel(context, uri) { success ->
                if (success) Toast.makeText(context, "Data produk berhasil diekspor ke Excel!", Toast.LENGTH_SHORT).show()
                else Toast.makeText(context, "Gagal ekspor Excel.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openExcelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) { }

            viewModel.importProductsFromExcel(context, uri) { inserts, updates ->
                Toast.makeText(context, "Import Excel Selesai! $inserts Baru, $updates Diperbarui.", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (showAccountPhotoDialog) {
        AccountPhotoSettingsDialog(
            users = users,
            currentUser = currentUser,
            onDismiss = { showAccountPhotoDialog = false }
        )
    }
    if (showChangePinDialog) {
        ChangePinDialog(user = currentUser, onDismiss = { showChangePinDialog = false }, onSave = { newPin ->
            viewModel.updatePin(currentUser, newPin); showChangePinDialog = false; Toast.makeText(context, "PIN berhasil diubah!", Toast.LENGTH_SHORT).show()
        })
    }
    if (showUserManagementDialog) {
        UserManagementDialog(
            users = users, currentUser = currentUser, onDismiss = { showUserManagementDialog = false },
            onAddUser = { name, pin, role, salary -> viewModel.addUser(name, pin, role, salary, currentUser) },
            onUpdateUser = { user -> viewModel.updateUser(user, currentUser) },
            onDeleteUser = { user -> viewModel.deleteUser(user, currentUser) }
        )
    }
    if (showBranchManagementDialog) {
        BranchManagementDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showBranchManagementDialog = false })
    }
    if (showStockTransferDialog) {
        StockTransferDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showStockTransferDialog = false })
    }
    if (showCustomerManagementDialog) {
        CustomerManagementDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showCustomerManagementDialog = false })
    }
    if (showShiftHistory) {
        ShiftHistoryDialog(shifts = shifts, onDismiss = { showShiftHistory = false })
    }
    var showReminderRulesDialog by remember { mutableStateOf(false) }
    var showNotificationSettingsDialog by remember { mutableStateOf(false) }
    val reminderRulesState = remember { mutableStateOf(CustomReminderManager.loadRules(context)) }
    val notifSettingsMap by NotificationCenterManager.settingsFlow.collectAsStateWithLifecycle()
    val currentBranchIdForRules by viewModel.currentBranchId.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        NotificationCenterManager.ensureInitialized(context)
    }

    if (showReminderRulesDialog) {
        ReminderRuleManagerDialog(
            rules = reminderRulesState.value,
            products = products.filter { it.branchId == currentBranchIdForRules },
            onSaveRules = { updated ->
                CustomReminderManager.saveRules(context, updated)
                reminderRulesState.value = updated
            },
            onDismiss = { showReminderRulesDialog = false }
        )
    }
    if (showNotificationSettingsDialog) {
        NotificationPreferencesDialog(
            settingsMap = notifSettingsMap,
            onUpdateSetting = { setting ->
                NotificationCenterManager.updateCategorySetting(context, setting)
            },
            onDismiss = { showNotificationSettingsDialog = false }
        )
    }

    if (showRawMaterialDialog) {
        RawMaterialManagementDialog(rawMaterials = rawMaterials, viewModel = viewModel, onDismiss = { showRawMaterialDialog = false })
    }
    if (showMembershipDialog) {
        MembershipManagementDialog(
            memberships = memberships,
            onAddMembership = { name, price, quota, days -> viewModel.addMembership(name, price, quota, days) },
            onDismiss = { showMembershipDialog = false }
        )
    }
    if (showSupplierDialog) {
        SupplierManagementDialog(
            suppliers = suppliers,
            onAddSupplier = { name, contact, phone, address -> viewModel.addSupplier(name, contact, phone, address) },
            onDismiss = { showSupplierDialog = false }
        )
    }
    if (showPODialog) {
        PurchaseOrderDialog(
            suppliers = suppliers,
            products = products,
            onCreatePO = { supplier, invoice, items, isPaid, updateCost ->
                viewModel.createPurchaseOrder(supplier, invoice, items, isPaid, updateCost) {
                    Toast.makeText(context, "PO Berhasil Disimpan!", Toast.LENGTH_SHORT).show()
                    showPODialog = false
                }
            },
            onDismiss = { showPODialog = false }
        )
    }
    if (showReservationDialog) {
        ReservationManagementDialog(
            reservations = reservations,
            onAddReservation = { name, phone, dateTime, resource, notes -> viewModel.addReservation(name, phone, dateTime, resource, notes) },
            onUpdateStatus = { id, status -> viewModel.updateReservationStatus(id, status) },
            onDeleteReservation = { id -> viewModel.deleteReservation(id) },
            onDismiss = { showReservationDialog = false }
        )
    }
    if (showExpenseDialog) {
        ExpenseManagementDialog(
            expenses = expenses,
            onAddExpense = { category, amount, note -> viewModel.addExpense(category, amount, note, currentUser) },
            onDismiss = { showExpenseDialog = false }
        )
    }
    if (showReceivableDialog) {
        ReceivableDialog(
            transactions = transactions,
            onPay = { tx, cash -> viewModel.payUnpaidTransaction(tx, cash) { Toast.makeText(context, "Bon Lunas!", Toast.LENGTH_SHORT).show() } },
            onDismiss = { showReceivableDialog = false }
        )
    }
    if (showPayableDialog) {
        SupplierDebtDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showPayableDialog = false })
    }

    if (showPaymentMethodsDialog) {
        PaymentMethodManagementDialog(
            currentMethods = currentPaymentMethods,
            currentQrisPayload = qrisPayload,
            currentEnableQrisAutoDetect = enableQrisAutoDetect,
            currentBankName = bankName,
            currentBankAccountNumber = bankAccountNumber,
            currentBankAccountName = bankAccountName,
            onSave = { methods, qPayload, qAutoDetect, bName, bNumber, bAccName ->
                currentPaymentMethods = methods
                settingsManager.paymentMethods = methods
                qrisPayload = qPayload
                settingsManager.qrisStaticPayload = qPayload
                enableQrisAutoDetect = qAutoDetect
                settingsManager.enableQrisAutoDetect = qAutoDetect
                bankName = bName
                settingsManager.bankName = bName
                bankAccountNumber = bNumber
                settingsManager.bankAccountNumber = bNumber
                bankAccountName = bAccName
                settingsManager.bankAccountName = bAccName
                settingsManager.enableTransferAutoDetect = false
                showPaymentMethodsDialog = false
            },
            onDismiss = { showPaymentMethodsDialog = false }
        )
    }

    if (showPrinterDialog) {
        AlertDialog(
            onDismissRequest = { showPrinterDialog = false },
            title = { Text(LanguageManager.tr("pilih_printer", lang)) },
            text = {
                if (pairedPrinters.isEmpty()) Text(LanguageManager.tr("belum_printer", lang))
                else {
                    LazyColumn {
                        items(pairedPrinters) { device ->
                            TextButton(onClick = { settingsManager.printerMacAddress = device.address; savedPrinterMac = device.address; showPrinterDialog = false }) { Text("${device.name} (${device.address})") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPrinterDialog = false }) { Text(LanguageManager.tr("tutup", lang)) } }
        )
    }
    if (showKitchenDialog) {
        AlertDialog(
            onDismissRequest = { showKitchenDialog = false },
            title = { Text(LanguageManager.tr("pilih_printer_dapur", lang)) },
            text = {
                if (pairedPrinters.isEmpty()) Text(LanguageManager.tr("belum_printer_dapur", lang))
                else {
                    LazyColumn {
                        items(pairedPrinters) { device ->
                            TextButton(onClick = { settingsManager.kitchenPrinterMacAddress = device.address; savedKitchenMac = device.address; showKitchenDialog = false }) { Text("${device.name} (${device.address})") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showKitchenDialog = false }) { Text(LanguageManager.tr("tutup", lang)) } }
        )
    }
    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Restore Berhasil") },
            text = { Text("Aplikasi harus ditutup dan dibuka kembali untuk menerapkan data baru.") },
            confirmButton = {
                Button(
                    onClick = { android.os.Process.killProcess(android.os.Process.myPid()) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) { Text("TUTUP APLIKASI") }
            }
        )
    }

    if (showAttendanceDialog) {
        AttendanceDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showAttendanceDialog = false })
    }
    if (showPayrollDialog) {
        PayrollManagementDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showPayrollDialog = false })
    }
    if (showBiometricDialog) {
        BiometricRegistrationDialog(viewModel = viewModel, currentUser = currentUser, onDismiss = { showBiometricDialog = false })
    }
    if (showTutorialDialog) {
        TutorialCenterDialog(
            initialCategory = "SEMUA",
            onDismiss = { showTutorialDialog = false }
        )
    }
    if (activeProactiveGuide != null) {
        ProactiveGuideDialog(
            featureKey = activeProactiveGuide!!,
            onDismiss = { activeProactiveGuide = null }
        )
    }

    val listState = rememberLazyListState()
    var autoExpandFeaturesCard by remember { mutableStateOf(false) }
    val pendingAskosTarget by AskosNavigationBus.pendingSettingsTarget.collectAsStateWithLifecycle()

    LaunchedEffect(
        pendingAskosTarget,
        allBranches.size,
        currentUser.role,
        appModeState,
        enableHrModule,
        enableCrmModule,
        featureConfigState
    ) {
        val target = pendingAskosTarget ?: return@LaunchedEffect

        // Bangun daftar urutan item aktif di LazyColumn agar indeks scroll 100% akurat
        val orderedKeys = buildList {
            if (allBranches.size > 1) add("BRANCH_BADGE")
            add("TUTORIAL")
            if (currentUser.role == "OWNER") add("SETTINGS_FEATURES")
            add("SETTINGS_THEME")
            if (currentUser.role == "OWNER" && appModeState != "AWAM") add("BUSINESS_TYPE")
            add("SETTINGS_USERS")
            if (appModeState == "STANDAR" || appModeState == "LENGKAP") add("MODULES")
            if (currentUser.role == "OWNER" && enableHrModule && featureConfigState.hrPayrollEnabled && appModeState == "LENGKAP") add("HR")
            if (currentUser.role == "OWNER" && enableCrmModule && featureConfigState.crmEnabled && appModeState == "LENGKAP") add("CRM")
            if (appModeState == "LENGKAP" && featureConfigState.remoteSyncEnabled) {
                add("OWNER_MONITOR")
                add("MULTI_DEVICE_SYNC")
            }
            add("SETTINGS_PAYMENT")
            add("SETTINGS_PRINTER")
            add("SETTINGS_STORE")
            add("SETTINGS_BACKUP")
            if ((appModeState == "STANDAR" || appModeState == "LENGKAP") && featureConfigState.reportsAndProfitEnabled) add("AUDIT_LOG")
            add("LOGOUT")
        }

        val scrollKey = when (target) {
            "SETTINGS_TAX" -> "SETTINGS_STORE"
            else -> target
        }
        val targetIdx = orderedKeys.indexOf(scrollKey)
        if (targetIdx >= 0) {
            listState.animateScrollToItem(targetIdx)
        }

        when (target) {
            "SETTINGS_PRINTER" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                    pairedPrinters = printerManager.getPairedPrinters()
                    showPrinterDialog = true
                } else {
                    permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                }
            }
            "SETTINGS_PAYMENT" -> {
                showPaymentMethodsDialog = true
            }
            "SETTINGS_USERS" -> {
                showUserManagementDialog = true
            }
            "SETTINGS_FEATURES" -> {
                autoExpandFeaturesCard = true
            }
        }

        AskosNavigationBus.consumeSettingsSection()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 2.dp, vertical = 0.dp)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (allBranches.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 1.dp),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsHeaderBadgesRow(
                        showBranchBadge = true,
                        branchName = currentBranch?.name ?: "Cabang Utama",
                        isBranchLocked = isBranchSwitchLocked,
                        showShiftBadge = false,
                        shiftUserName = ""
                    )
                }
            }
        }

        item {
            SettingsTutorialCard(
                onOpenTutorial = { showTutorialDialog = true },
                language = language
            )
        }

        if (currentUser.role == "OWNER") {
            item {
                SettingsFeatureVisibilityCard(
                    config = featureConfigState,
                    settingsManager = settingsManager,
                    language = language,
                    forceExpand = autoExpandFeaturesCard,
                    onConfigUpdated = { updatedCfg ->
                        FeatureVisibilityManager.syncToSettingsManager(context, settingsManager, updatedCfg)
                        appModeState = settingsManager.appMode
                        enableBomModule = updatedCfg.bomAndRawMaterialEnabled
                        isTableModeEnabled = updatedCfg.kitchenAndTableEnabled && settingsManager.businessType.equals("KULINER", ignoreCase = true)
                        enableOrderTypes = updatedCfg.kitchenAndTableEnabled
                        enableWholesale = updatedCfg.variantsAndStockEnabled
                        enablePreOrder = updatedCfg.holdOrderEnabled
                        enableSupplier = updatedCfg.supplierPoEnabled
                        enableFinance = updatedCfg.cashFlowEnabled || updatedCfg.reportsAndProfitEnabled
                        enableHrModule = updatedCfg.hrPayrollEnabled
                        enableCrmModule = updatedCfg.crmEnabled
                        enableMembership = updatedCfg.crmEnabled
                    }
                )
            }
        }
        item {
            SettingsAppearanceCard(
                isDarkMode = isDarkMode, onToggleDarkMode = onToggleDarkMode,
                uiScale = uiScale, onChangeUiScale = onChangeUiScale,
                language = language, onToggleLanguage = onToggleLanguage,
                appMode = appModeState,
                onAppModeChange = { newMode ->
                    appModeState = newMode
                    settingsManager.appMode = newMode
                    Toast.makeText(
                        context,
                        zokasText("Mode tampilan diubah ke $newMode", "Display mode changed to $newMode", lang),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        if (currentUser.role == "OWNER" && appModeState != "AWAM") {
            item {
                SettingsBusinessTypeCard(
                    currentBusinessType = businessTypeState,
                    onBusinessTypeChange = { newType ->
                        businessTypeState = newType
                        settingsManager.businessType = newType
                        val autoTable = newType.equals("KULINER", ignoreCase = true)
                        isTableModeEnabled = autoTable
                        settingsManager.isTableModeEnabled = autoTable
                        Toast.makeText(context, "Tipe usaha diperbarui. Tab & menu akan menyesuaikan saat Anda pindah tab.", Toast.LENGTH_LONG).show()
                    },
                    language = lang
                )
            }
        }

        item {
            SettingsAccountCard(
                currentUser = currentUser,
                isBiometricEnabled = isBiometricEnabled,
                onBiometricToggle = { isChecked -> isBiometricEnabled = isChecked; settingsManager.isBiometricEnabled = isChecked },
                onChangePinClick = { showChangePinDialog = true },
                onPhotoSettingsClick = { showAccountPhotoDialog = true },
                onManageStaffClick = { showUserManagementDialog = true },
                onShiftHistoryClick = { showShiftHistory = true },
                onRegisterBiometricClick = {
                    if (currentUser.role == "OWNER") {
                        showBiometricDialog = true
                    } else {
                        Toast.makeText(context, "Hanya OWNER yang bisa mendaftarkan biometrik.", Toast.LENGTH_SHORT).show()
                    }
                },
                language = language,
                featureConfig = featureConfigState,
                onUpdateFeatureConfig = { updatedCfg ->
                    FeatureVisibilityManager.saveConfig(context, updatedCfg)
                }
            )
        }

        if (appModeState == "STANDAR" || appModeState == "LENGKAP") {
            item {
                SettingsModuleCard(
                    enableBomModule = enableBomModule,
                    onBomModuleToggle = { checked ->
                        enableBomModule = checked
                        setBomEnabledInContext(context, checked)
                        Toast.makeText(
                            context,
                            if (checked) "Modul Resep / BOM diaktifkan." else "Modul Resep / BOM dinonaktifkan.",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onRawMaterialClick = {
                        if (enableBomModule) {
                            showRawMaterialDialog = true
                        } else {
                            Toast.makeText(context, "Aktifkan Modul Resep / BOM terlebih dahulu.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    isTableModeEnabled = isTableModeEnabled,
                    onTableModeToggle = { isTableModeEnabled = it; settingsManager.isTableModeEnabled = it },
                    enableMultiCurrency = enableMultiCurrency,
                    onMultiCurrencyToggle = { enableMultiCurrency = it; settingsManager.enableMultiCurrency = it },
                    exchangeRateUsd = exchangeRateUsd,
                    onExchangeRateChange = { exchangeRateUsd = it; settingsManager.exchangeRateUsd = it.toDoubleOrNull() ?: 15000.0 },
                    enableOrderTypes = enableOrderTypes,
                    onOrderTypesToggle = { enableOrderTypes = it; settingsManager.enableOrderTypes = it },
                    enableWholesale = enableWholesale,
                    onWholesaleToggle = { enableWholesale = it; settingsManager.enableWholesale = it },
                    enablePreOrder = enablePreOrder,
                    onPreOrderToggle = { enablePreOrder = it; settingsManager.enablePreOrder = it },
                    enableMembership = enableMembership,
                    onMembershipToggle = { enableMembership = it; settingsManager.enableMembership = it },
                    onManageMembershipClick = { showMembershipDialog = true },
                    enableSupplier = enableSupplier,
                    onSupplierToggle = { enableSupplier = it; settingsManager.enableSupplier = it },
                    onManageSupplierClick = { showSupplierDialog = true },
                    onCreatePOClick = { showPODialog = true },
                    enableReservation = enableReservation,
                    onReservationToggle = { enableReservation = it; settingsManager.enableReservation = it },
                    onManageReservationClick = { showReservationDialog = true },
                    enableFinance = enableFinance,
                    onFinanceToggle = { enableFinance = it; settingsManager.enableFinance = it },
                    onManageReceivableClick = { showReceivableDialog = true },
                    onManagePayableClick = { showPayableDialog = true },
                    onManageExpenseClick = { showExpenseDialog = true },
                    enableHrModule = enableHrModule,
                    onHrModuleToggle = {
                        enableHrModule = it
                        settingsManager.enableHrModule = it
                        if (it && !ProactiveGuideManager.hasSeenGuide(context, ProactiveGuideManager.KEY_HR_MODULE)) {
                            activeProactiveGuide = ProactiveGuideManager.KEY_HR_MODULE
                        }
                    },
                    enableCrmModule = enableCrmModule,
                    onCrmModuleToggle = {
                        enableCrmModule = it
                        settingsManager.enableCrmModule = it
                        if (it && !ProactiveGuideManager.hasSeenGuide(context, ProactiveGuideManager.KEY_CRM_MODULE)) {
                            activeProactiveGuide = ProactiveGuideManager.KEY_CRM_MODULE
                        }
                    },
                    isOwner = currentUser.role == "OWNER",
                    currentBranchName = currentBranch?.name ?: "Cabang Utama",
                    totalBranches = allBranches.size,
                    onManageBranchesClick = { showBranchManagementDialog = true },
                    onTransferStockClick = { showStockTransferDialog = true },
                    hhStart = hhStart,
                    onHhStartChange = { hhStart = it; settingsManager.happyHourStart = it },
                    hhEnd = hhEnd,
                    onHhEndChange = { hhEnd = it; settingsManager.happyHourEnd = it },
                    hhDiscount = hhDiscount,
                    onHhDiscountChange = { hhDiscount = it; settingsManager.happyHourDiscount = it.toDoubleOrNull() ?: 0.0 },
                    maxDiscountCap = maxDiscountCap,
                    onMaxDiscountCapChange = { maxDiscountCap = it; settingsManager.maxDiscountCap = it.toLongOrNull() ?: 0L },
                    onOpenReminderRulesClick = { showReminderRulesDialog = true },
                    onOpenNotificationSettingsClick = { showNotificationSettingsDialog = true },
                    language = language
                )
            }
        }

        if (currentUser.role == "OWNER" && enableHrModule && featureConfigState.hrPayrollEnabled && appModeState == "LENGKAP") {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                        Text(
                            "Kepegawaian (HR)",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Kelola absensi harian dan slip gaji karyawan.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showAttendanceDialog = true },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Absensi", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { showPayrollDialog = true },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.MonetizationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gaji (Payroll)", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        if (currentUser.role == "OWNER" && enableCrmModule && featureConfigState.crmEnabled && appModeState == "LENGKAP") {
            item {
                SettingsCrmCard(
                    enableBirthdayDiscount = enableBirthdayDiscount,
                    onToggleBirthdayDiscount = { isOn ->
                        enableBirthdayDiscount = isOn
                        settingsManager.enableBirthdayDiscount = isOn
                    },
                    birthdayDiscountPercent = birthdayDiscountPercent,
                    onChangeBirthdayPercent = { newVal ->
                        birthdayDiscountPercent = newVal
                        settingsManager.birthdayDiscountPercent = newVal.toDouble()
                    },
                    totalCustomers = customers.size,
                    onManageClick = { showCustomerManagementDialog = true }
                )
            }
        }

        if (appModeState == "LENGKAP" && featureConfigState.remoteSyncEnabled) {
            item {
                SettingsOwnerMonitorCard()
            }

            item {
                SettingsMultiDeviceSyncCard(viewModel = viewModel)
            }
        }

        item {
            SettingsPaymentMethodCard(
                currentMethods = currentPaymentMethods,
                qrisConfigured = qrisPayload.isNotBlank(),
                bankConfigured = bankAccountNumber.isNotBlank(),
                onClick = { showPaymentMethodsDialog = true }
            )
        }

        item {
            SettingsPrinterCard(
                savedPrinterMac = savedPrinterMac,
                savedKitchenMac = savedKitchenMac,
                onPrinterClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                        pairedPrinters = printerManager.getPairedPrinters(); showPrinterDialog = true
                    } else { permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)) }
                },
                onKitchenClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                        pairedPrinters = printerManager.getPairedPrinters(); showKitchenDialog = true
                    } else { kitchenPermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)) }
                },
                language = language
            )
        }

        item {
            SettingsStoreProfileCard(
                storeName = storeName ?: "",
                onStoreNameChange = onStoreNameChange,
                storeAddress = storeAddress, onStoreAddressChange = { storeAddress = it; settingsManager.storeAddress = it },
                storePhone = storePhone, onStorePhoneChange = { storePhone = it; settingsManager.storePhone = it },
                storeFooter = storeFooter, onStoreFooterChange = { storeFooter = it; settingsManager.storeFooter = it },
                taxPercent = taxPercent, onTaxPercentChange = { taxPercent = it; val tax = it.toDoubleOrNull() ?: 0.0; settingsManager.taxPercent = tax; viewModel.setTaxPercent(tax) },
                serviceChargePercent = serviceChargePercent,
                onServiceChargeChange = {
                    serviceChargePercent = it
                    val sc = it.toDoubleOrNull() ?: 0.0
                    settingsManager.serviceChargePercent = sc
                    viewModel.setServiceChargePercent(sc)
                },
                logoPath = storeLogoPath,
                onLogoChange = onLogoChange,
                language = language,
                isTaxInclusive = isTaxInclusive,
                onTaxInclusiveChange = { inclusive ->
                    isTaxInclusive = inclusive
                    taxPrefs.edit().putBoolean("is_tax_inclusive", inclusive).apply()
                },
                cashRoundingUnit = cashRoundingUnit,
                onCashRoundingChange = { unitVal ->
                    cashRoundingUnit = unitVal
                    taxPrefs.edit().putInt("cash_rounding_unit", unitVal).apply()
                },
                cfdThankYouMessage = cfdThankYouMessage,
                onCfdThankYouMessageChange = { newMsg ->
                    cfdThankYouMessage = newMsg
                    LocalCfdServerManager.setCustomThankYouMessage(context, newMsg)
                }
            )
        }

        item {
            SettingsBackupCard(
                onBackupClick = { createBackupLauncher.launch("Zokas_Backup_${System.currentTimeMillis()}.db") },
                onRestoreClick = { restoreBackupLauncher.launch(arrayOf("*/*")) },
                onExportExcelClick = { createExcelLauncher.launch("Zokas_Produk_${System.currentTimeMillis()}.xlsx") },
                onImportExcelClick = { openExcelLauncher.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "*/*")) },
                language = language
            )
        }

        if ((appModeState == "STANDAR" || appModeState == "LENGKAP") && featureConfigState.reportsAndProfitEnabled) {
            item {
                SettingsAuditLogCard(
                    auditLogs = auditLogs,
                    dateFormat = dateFormat,
                    storeName = storeName ?: "ZoKas Store"
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(LanguageManager.tr("logout", lang), fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SettingsAuditLogCard(
    auditLogs: List<AuditLogEntity>,
    dateFormat: SimpleDateFormat,
    storeName: String = "ZoKas Store"
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(false) }
    var showFullHistoryDialog by remember { mutableStateOf(false) }
    var historySearchQuery by remember { mutableStateOf("") }

    val cappedLogs = remember(auditLogs) {
        auditLogs.sortedByDescending { it.timestamp }.take(1000)
    }
    val displayedLogs = remember(cappedLogs, isExpanded) {
        if (isExpanded) cappedLogs.take(30) else emptyList()
    }

    val pdfAuditLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            exportAuditLogsToPdf(context, uri, cappedLogs, storeName)
        }
    }

    if (showFullHistoryDialog) {
        val filteredHistory = remember(cappedLogs, historySearchQuery) {
            if (historySearchQuery.isBlank()) cappedLogs
            else cappedLogs.filter {
                it.userName.contains(historySearchQuery, ignoreCase = true) ||
                    it.action.contains(historySearchQuery, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showFullHistoryDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Riwayat Lengkap Log Audit", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            "Menampilkan ${filteredHistory.size} dari maks. 1.000 log terbaru",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            pdfAuditLauncher.launch("ZoKas_Audit_Log_${System.currentTimeMillis()}.pdf")
                        },
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Unduh PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    OutlinedTextField(
                        value = historySearchQuery,
                        onValueChange = { historySearchQuery = it },
                        placeholder = { Text("Cari nama user atau aktivitas...", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (historySearchQuery.isNotEmpty()) {
                                IconButton(onClick = { historySearchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(6.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filteredHistory) { log ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = log.userName,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = dateFormat.format(Date(log.timestamp)),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = log.action,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showFullHistoryDialog = false },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text("Tutup", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { isExpanded = !isExpanded }.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    SettingsSectionLeadingIcon(Icons.Default.HistoryEdu, MaterialTheme.colorScheme.tertiary)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Log Aktivitas (Audit)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (cappedLogs.isEmpty()) "Belum ada aktivitas."
                            else "${cappedLogs.size} aktivitas tercatat (Maks. 1.000 log)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded, enter = expandVertically(), exit = shrinkVertically()) {
                Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)

                    if (cappedLogs.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showFullHistoryDialog = true },
                                modifier = Modifier.weight(1f).height(38.dp),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (cappedLogs.size > 30) "History (31+ / ${cappedLogs.size})" else "Lihat Semua (${cappedLogs.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = {
                                    pdfAuditLauncher.launch("ZoKas_Audit_Log_${System.currentTimeMillis()}.pdf")
                                },
                                modifier = Modifier.weight(1f).height(38.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unduh PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }

                    if (displayedLogs.isEmpty()) {
                        Text(
                            "Belum ada aktivitas.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        displayedLogs.forEach { log ->
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "[${dateFormat.format(Date(log.timestamp))}] ${log.userName}: ",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        log.action,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (cappedLogs.size > 30) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Menampilkan 30 terbaru. Ketuk tombol 'History (31+)' di atas untuk melihat hingga ${cappedLogs.size} log.",
                                fontSize = 10.sp,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsHeaderBadgesRow(
    showBranchBadge: Boolean,
    branchName: String,
    isBranchLocked: Boolean,
    showShiftBadge: Boolean,
    shiftUserName: String
) {
    if (!showBranchBadge && !showShiftBadge) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showBranchBadge) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Storefront,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = branchName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isBranchLocked) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }

        if (showShiftBadge) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                    Text(
                        text = "Shift: $shiftUserName",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun exportAuditLogsToPdf(
    context: Context,
    uri: Uri,
    logs: List<AuditLogEntity>,
    storeName: String
) {
    try {
        val pdf = PdfDocument()
        val fullDateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        val titlePaint = Paint().apply {
            textSize = 16f
            isFakeBoldText = true
            color = android.graphics.Color.BLACK
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint().apply {
            textSize = 10f
            color = android.graphics.Color.DKGRAY
            textAlign = Paint.Align.CENTER
        }
        val headerPaint = Paint().apply {
            textSize = 10f
            isFakeBoldText = true
            color = android.graphics.Color.BLACK
        }
        val cellPaint = Paint().apply {
            textSize = 9.5f
            color = android.graphics.Color.BLACK
        }
        val linePaint = Paint().apply {
            color = android.graphics.Color.GRAY
            strokeWidth = 1f
        }

        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
        var canvas = page.canvas
        var y = 42f

        canvas.drawText("LAPORAN LOG AKTIVITAS (AUDIT) - ${storeName.uppercase()}", 297.5f, y, titlePaint)
        y += 16f
        canvas.drawText(
            "Dicetak pada: ${fullDateFormat.format(Date())} • Total: ${logs.size} aktivitas (Maks. 1.000 log terakhir)",
            297.5f,
            y,
            subPaint
        )
        y += 16f
        canvas.drawLine(36f, y, 559f, y, linePaint)
        y += 16f

        canvas.drawText("No", 38f, y, headerPaint)
        canvas.drawText("Waktu", 65f, y, headerPaint)
        canvas.drawText("Pengguna", 175f, y, headerPaint)
        canvas.drawText("Aktivitas / Keterangan", 265f, y, headerPaint)
        y += 8f
        canvas.drawLine(36f, y, 559f, y, linePaint)
        y += 14f

        logs.forEachIndexed { idx, log ->
            if (y > 795f) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                canvas = page.canvas
                y = 42f
                canvas.drawText("LAPORAN LOG AKTIVITAS (Lanjutan - Hal. $pageNum)", 297.5f, y, headerPaint)
                y += 12f
                canvas.drawLine(36f, y, 559f, y, linePaint)
                y += 16f
            }

            val numStr = "${idx + 1}"
            val timeStr = fullDateFormat.format(Date(log.timestamp))
            val userStr = log.userName.take(15)
            val actionLines = log.action.chunked(56)

            canvas.drawText(numStr, 38f, y, cellPaint)
            canvas.drawText(timeStr, 65f, y, cellPaint)
            canvas.drawText(userStr, 175f, y, cellPaint)
            canvas.drawText(actionLines.firstOrNull() ?: "", 265f, y, cellPaint)
            y += 13f

            for (extraLine in actionLines.drop(1)) {
                if (y > 800f) break
                canvas.drawText(extraLine, 265f, y, cellPaint)
                y += 12f
            }
            canvas.drawLine(36f, y - 4f, 559f, y - 4f, linePaint.apply { alpha = 70 })
            y += 4f
        }

        pdf.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) }
        pdf.close()
        Toast.makeText(context, "PDF Log Audit berhasil disimpan!", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Gagal membuat PDF Log Audit: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SettingsBranchManagementCard(
    currentBranch: BranchEntity?,
    totalBranches: Int,
    onManageClick: () -> Unit,
    onTransferClick: () -> Unit,
    canTransfer: Boolean
) {
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { isExpanded = !isExpanded }.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Storefront,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Cabang",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (totalBranches > 1)
                                "$totalBranches cabang terdaftar"
                            else
                                "Kelola cabang toko Anda",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded, enter = expandVertically(), exit = shrinkVertically()) {
                Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "CABANG AKTIF",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentBranch?.name ?: "-",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (currentBranch?.isMainBranch == true) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "UTAMA",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onManageClick,
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "KELOLA",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }

                        Button(
                            onClick = onTransferClick,
                            modifier = Modifier.weight(1f).height(46.dp),
                            enabled = canTransfer,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                            ),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            Icon(
                                Icons.Default.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "TRANSFER",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (!canTransfer) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Butuh minimal 2 cabang untuk transfer stok.",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsCrmCard(
    enableBirthdayDiscount: Boolean,
    onToggleBirthdayDiscount: (Boolean) -> Unit,
    birthdayDiscountPercent: Float,
    onChangeBirthdayPercent: (Float) -> Unit,
    totalCustomers: Int,
    onManageClick: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { isExpanded = !isExpanded }.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.People,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CRM & Pelanggan",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$totalCustomers pelanggan terdaftar",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded, enter = expandVertically(), exit = shrinkVertically()) {
                Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onToggleBirthdayDiscount(!enableBirthdayDiscount) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = enableBirthdayDiscount,
                            onCheckedChange = { onToggleBirthdayDiscount(it) },
                            colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Diskon Ulang Tahun",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Beri diskon otomatis di hari ulang tahun pelanggan.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (enableBirthdayDiscount) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Diskon (%):", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedTextField(
                                value = birthdayDiscountPercent.toInt().toString(),
                                onValueChange = {
                                    onChangeBirthdayPercent(it.toFloatOrNull() ?: 0f)
                                },
                                modifier = Modifier.width(80.dp),
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onManageClick,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Kelola Data Pelanggan", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsFeatureVisibilityCard(
    config: FeatureVisibilityConfig,
    settingsManager: SettingsManager,
    language: String,
    forceExpand: Boolean = false,
    onConfigUpdated: (FeatureVisibilityConfig) -> Unit
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(forceExpand) {
        if (forceExpand) isExpanded = true
    }
    var showBusinessHelperDialog by remember { mutableStateOf(false) }
    var showQuestionnairePopup by remember { mutableStateOf(false) }

    val activePreset = remember(config.presetKey) { ZokasUsagePreset.fromKey(config.presetKey) }

    if (showQuestionnairePopup) {
        AlertDialog(
            onDismissRequest = { showQuestionnairePopup = false },
            icon = { Icon(Icons.Default.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = {
                Text(
                    zokasText("Panduan Ulang Kebutuhan Aplikasi", "Re-Run App Needs Guide", language),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        zokasText(
                            "Pilih paket kebutuhan cepat sesuai alur kerja toko Anda saat ini. Semua data transaksi & produk tetap aman:",
                            "Pick a quick need preset matching your current workflow. All transaction & product data remains safe:",
                            language
                        ),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(
                        ZokasUsagePreset.NOTA_SAJA,
                        ZokasUsagePreset.KASIR_TUNAI_KILAT,
                        ZokasUsagePreset.KASIR_MULTI_BAYAR,
                        ZokasUsagePreset.STOK_DAN_PRODUKSI,
                        ZokasUsagePreset.KULINER_MEJA_KDS,
                        ZokasUsagePreset.LAPORAN_KEUANGAN,
                        ZokasUsagePreset.LENGKAP_MULTI_UNIT
                    ).forEach { preset ->
                        OutlinedButton(
                            onClick = {
                                val isCul = settingsManager.businessType.equals("KULINER", ignoreCase = true)
                                val nextCfg = FeatureVisibilityManager.configForPreset(preset, isCulinary = isCul)
                                onConfigUpdated(nextCfg)
                                showQuestionnairePopup = false
                                Toast.makeText(
                                    context,
                                    zokasText("Preset '${preset.titleId}' diterapkan!", "Preset '${preset.titleEn}' applied!", language),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(zokasText(preset.titleId, preset.titleEn, language), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(zokasText(preset.descId, preset.descEn, language), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuestionnairePopup = false }) {
                    Text(zokasText("Tutup", "Close", language))
                }
            }
        )
    }

    if (showBusinessHelperDialog) {
        var bizQuery by remember { mutableStateOf("") }
        val matches = remember(bizQuery) {
            if (bizQuery.isBlank()) BusinessCatalog500.allBusinesses.take(50)
            else BusinessCatalog500.allBusinesses.filter {
                it.name.contains(bizQuery.trim(), ignoreCase = true) ||
                    it.sectorGroup.contains(bizQuery.trim(), ignoreCase = true)
            }.take(50)
        }
        AlertDialog(
            onDismissRequest = { showBusinessHelperDialog = false },
            title = {
                Text(
                    zokasText("Bantu Pilih Preset dari Jenis Usaha", "Suggest Preset by Business Type", language),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bizQuery,
                        onValueChange = { bizQuery = it },
                        placeholder = { Text(zokasText("Cari dari ~2.000 jenis usaha...", "Search ~2,000 business types...", language), fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(matches, key = { it.id }) { biz ->
                            val (recPreset, recReason) = FeatureVisibilityManager.recommendPresetForBusiness(biz)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        settingsManager.businessType = biz.mappedBusinessType
                                        settingsManager.businessDetailName = biz.name
                                        val isCul = biz.mappedBusinessType.equals("KULINER", ignoreCase = true)
                                        val nextCfg = FeatureVisibilityManager.configForPreset(recPreset, isCulinary = isCul)
                                        onConfigUpdated(nextCfg)
                                        showBusinessHelperDialog = false
                                        Toast.makeText(
                                            context,
                                            zokasText("Saran '${recPreset.titleId}' diterapkan!", "Suggested '${recPreset.titleEn}' applied!", language),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(biz.name, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    Text("${biz.sectorGroup} -> ${recPreset.titleId}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text(recReason, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBusinessHelperDialog = false }) {
                    Text(zokasText("Tutup", "Close", language))
                }
            }
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    SettingsSectionLeadingIcon(Icons.Default.Tune, MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = zokasText("Kebutuhan & Visibilitas Fitur", "Feature Needs & Visibility", language),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${zokasText(activePreset.titleId, activePreset.titleEn, language)} • ${config.activeGroupCount()}/8 ${zokasText("kelompok aktif", "active groups", language)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = isExpanded, enter = expandVertically(), exit = shrinkVertically()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Bagian A: Ganti Preset Cepat
                        Text(
                            text = zokasText("A. Ganti Preset Fokus Cepat", "A. Quick Focus Preset", language),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val quickPresets = listOf(
                            ZokasUsagePreset.NOTA_SAJA,
                            ZokasUsagePreset.KASIR_TUNAI_KILAT,
                            ZokasUsagePreset.KASIR_MULTI_BAYAR,
                            ZokasUsagePreset.STOK_DAN_PRODUKSI,
                            ZokasUsagePreset.KULINER_MEJA_KDS,
                            ZokasUsagePreset.LAPORAN_KEUANGAN,
                            ZokasUsagePreset.LENGKAP_MULTI_UNIT
                        )
                        quickPresets.forEach { preset ->
                            val selected = config.presetKey == preset.key
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val isCul = settingsManager.businessType.equals("KULINER", ignoreCase = true)
                                        onConfigUpdated(FeatureVisibilityManager.configForPreset(preset, isCulinary = isCul))
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = selected,
                                        onClick = {
                                            val isCul = settingsManager.businessType.equals("KULINER", ignoreCase = true)
                                            onConfigUpdated(FeatureVisibilityManager.configForPreset(preset, isCulinary = isCul))
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(zokasText(preset.titleId, preset.titleEn, language), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text(zokasText(preset.descId, preset.descEn, language), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Bagian B: Bantu Pilih dari Jenis Usaha
                        OutlinedButton(
                            onClick = { showBusinessHelperDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                zokasText("B. Bantu Pilih Preset dari Jenis Usaha (~2.000)", "B. Suggest Preset from Business Type (~2,000)", language),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Bagian C: Saklar Kebutuhan per Kelompok
                        Text(
                            text = zokasText("C. Saklar Kebutuhan per Kelompok", "C. Feature Group Toggles", language),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )

                        val toggles = listOf(
                            Triple(
                                zokasText("Mode Fokus Nota & Struk Saja", "Notes & Receipts Only Mode", language),
                                config.receiptOnlyMode
                            ) { v: Boolean ->
                                if (v) {
                                    onConfigUpdated(FeatureVisibilityManager.configForPreset(ZokasUsagePreset.NOTA_SAJA, false))
                                } else {
                                    onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, receiptOnlyMode = false))
                                }
                            },
                            Triple(
                                zokasText("Shift Kasir, Kas Laci & Arus Kas", "Cashier Shifts, Drawer & Cash Flow", language),
                                config.shiftAndDrawerEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, receiptOnlyMode = false, shiftAndDrawerEnabled = v, cashFlowEnabled = v))
                            },
                            Triple(
                                zokasText("Tab Produk, Varian & Audit Stok", "Products Tab, Variants & Stock Audit", language),
                                config.productCatalogEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, productCatalogEnabled = v, variantsAndStockEnabled = v))
                            },
                            Triple(
                                zokasText("Bahan Baku, Resep (BOM) & Supplier PO", "Raw Materials, BOM & Supplier PO", language),
                                config.bomAndRawMaterialEnabled || config.supplierPoEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, bomAndRawMaterialEnabled = v, supplierPoEnabled = v))
                            },
                            Triple(
                                zokasText("Meja Restoran, Tipe Pesanan & Dapur (KDS)", "Restaurant Tables, Order Types & Kitchen", language),
                                config.kitchenAndTableEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, kitchenAndTableEnabled = v))
                            },
                            Triple(
                                zokasText("Tab Laporan Laba Rugi & Pembukuan", "Profit Reports & Bookkeeping Tab", language),
                                config.reportsAndProfitEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(config.copy(presetKey = ZokasUsagePreset.CUSTOM.key, reportsAndProfitEnabled = v, bookkeepingExportEnabled = v))
                            },
                            Triple(
                                zokasText("CRM Pelanggan, HR Karyawan, Cabang & Owner Monitor", "CRM, HR Staff, Multi-Branch & Owner Monitor", language),
                                config.crmEnabled || config.hrPayrollEnabled || config.multiBranchEnabled
                            ) { v: Boolean ->
                                onConfigUpdated(
                                    config.copy(
                                        presetKey = ZokasUsagePreset.CUSTOM.key,
                                        crmEnabled = v,
                                        hrPayrollEnabled = v,
                                        multiBranchEnabled = v,
                                        remoteSyncEnabled = v
                                    )
                                )
                            }
                        )

                        toggles.forEach { (label, checked, onToggle) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggle(!checked) }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                Switch(checked = checked, onCheckedChange = onToggle)
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Bagian D: Aksi Cepat & Reset Aman
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showQuestionnairePopup = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(zokasText("Ulangi Kuisioner", "Re-run Guide", language), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    onConfigUpdated(FeatureVisibilityManager.configForPreset(ZokasUsagePreset.LENGKAP_MULTI_UNIT, isCulinary = settingsManager.businessType.equals("KULINER", ignoreCase = true)))
                                    Toast.makeText(context, zokasText("Semua fitur dikembalikan ke Mode Lengkap.", "All features restored to Full Mode.", language), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(zokasText("Mode Lengkap", "Full Mode", language), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
