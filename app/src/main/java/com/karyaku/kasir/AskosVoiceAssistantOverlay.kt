package com.karyaku.kasir

import android.Manifest
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.karyaku.kasir.data.local.ProductEntity
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Host AsKos Global:
 * - Mengelola sesi suara (STT + TTS) tetap aktif saat dialog berubah menjadi Floating Icon.
 * - Saat "Bicara dengan AsKos" diklik, otomatis mengecil menjadi Floating Icon yang bisa digeser
 *   sehingga kasir bisa langsung melihat Keranjang, Produk, atau Pengaturan secara live.
 */
@Composable
fun AskosAssistantHost(
    isDialogOpen: Boolean,
    isFloatingActive: Boolean,
    showQuickFloatingShortcut: Boolean,
    storeContext: AskosStoreContext,
    cartItemCount: Int,
    language: String = "id",
    onOpenDialog: () -> Unit,
    onMinimizeToFloating: () -> Unit,
    onCloseAll: () -> Unit,
    onAction: (AskosPosAction) -> Unit,
    onMascotStateChange: (AskosState) -> Unit = {}
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val speechManager = remember { AskosSpeechRecognizerManager(context) }
    val modelStatus = remember { AskosSpeechRecognizerManager.checkOfflineModelStatus(context) }

    var activeLang by remember { mutableStateOf(LanguageManager.normalizeLang(language)) }
    var askosState by remember { mutableStateOf(AskosState.IDLE) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var lastTranscript by remember { mutableStateOf("") }
    var askosReply by remember {
        mutableStateOf("Halo! Saya AsKos. Tekan mikrofon lalu bilang \"Keranjang baru\", \"Ayam 5,5 Kg\", atau \"Ke thermal printer\".")
    }
    val voicePrefs = remember { context.getSharedPreferences("zokas_askos_prefs", Context.MODE_PRIVATE) }
    var childVoiceMode by remember { mutableStateOf(voicePrefs.getBoolean("askos_child_voice", true)) }
    var continuousSellMode by remember { mutableStateOf(true) }
    var manualInput by remember { mutableStateOf("") }
    var isTtsReady by remember { mutableStateOf(false) }

    var floatingOffsetX by remember { mutableFloatStateOf(0f) }
    var floatingOffsetY by remember { mutableFloatStateOf(0f) }

    val latestStoreContext by rememberUpdatedState(storeContext)
    val latestOnAction by rememberUpdatedState(onAction)
    val latestContinuous by rememberUpdatedState(continuousSellMode)
    val latestLang by rememberUpdatedState(activeLang)
    val latestChildVoice by rememberUpdatedState(childVoiceMode)
    val latestSessionActive by rememberUpdatedState(isDialogOpen || isFloatingActive)
    val productDraftState by AskosNavigationBus.productDraft.collectAsStateWithLifecycle()
    val latestProductDraft by rememberUpdatedState(productDraftState)
    val sessionRequestedItems = remember { mutableStateListOf<AskosRequestedItem>() }

    LaunchedEffect(cartItemCount) {
        if (cartItemCount == 0 && sessionRequestedItems.isNotEmpty()) {
            sessionRequestedItems.clear()
        }
    }

    LaunchedEffect(askosState) {
        onMascotStateChange(askosState)
    }

    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    val startListeningRef = remember { mutableStateOf<() -> Unit>({}) }

    fun speakReply(text: String, autoRestartListening: Boolean) {
        askosReply = text
        val engine = ttsRef.value
        if (engine != null && isTtsReady) {
            engine.language = if (latestLang == "en") Locale.US else Locale("id", "ID")
            engine.setPitch(if (latestChildVoice) 1.52f else 1.0f)
            engine.setSpeechRate(if (latestChildVoice) 1.10f else 1.05f)
            val utteranceId = if (autoRestartListening) "askos_auto_listen" else "askos_once"
            askosState = AskosState.SPEAKING
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } else {
            askosState = AskosState.HAPPY
            if (autoRestartListening && latestSessionActive) {
                mainHandler.postDelayed({ startListeningRef.value.invoke() }, 900L)
            }
        }
    }

    fun handleHypotheses(hypotheses: List<String>) {
        if (hypotheses.isEmpty()) {
            askosState = AskosState.IDLE
            return
        }
        lastTranscript = hypotheses.first()
        askosState = AskosState.THINKING

        // Jika AsKos sedang dalam mode Wizard Tambah Produk Otomatis, arahkan jawaban ke form produk
        val activeDraft = latestProductDraft
        if (activeDraft.isActive && activeDraft.step != AskosProductDraftStep.IDLE) {
            val (nextDraft, reply) = AskosVoicePosEngine.parseProductDraftAnswer(hypotheses.first(), activeDraft)
            AskosNavigationBus.updateProductDraft(nextDraft)
            val keepListeningWizard = nextDraft.isActive && !nextDraft.shouldSave && !nextDraft.shouldClose
            speakReply(reply, autoRestartListening = keepListeningWizard)
            return
        }

        val effectiveStoreContext = latestStoreContext.copy(
            sessionRequestedItems = sessionRequestedItems.toList()
        )
        val action = AskosVoicePosEngine.parseHypotheses(hypotheses, effectiveStoreContext, latestLang)

        // Catat histori permintaan item user di sesi ini agar AsKos bisa mengecek kecocokan keranjang
        when (action) {
            is AskosPosAction.OpenNewCart -> sessionRequestedItems.clear()
            is AskosPosAction.AddItemToCart -> {
                val idx = sessionRequestedItems.indexOfFirst {
                    it.productId == action.product.id && it.variation.equals(action.variation, ignoreCase = true)
                }
                if (idx >= 0) {
                    val prev = sessionRequestedItems[idx]
                    sessionRequestedItems[idx] = prev.copy(requestedQty = prev.requestedQty + action.quantity)
                } else {
                    sessionRequestedItems.add(
                        AskosRequestedItem(action.product.id, action.product.name, action.variation, action.quantity)
                    )
                }
            }
            is AskosPosAction.AddMultipleItemsToCart -> {
                action.items.forEach { parsed ->
                    val idx = sessionRequestedItems.indexOfFirst {
                        it.productId == parsed.product.id && it.variation.equals(parsed.variation, ignoreCase = true)
                    }
                    if (idx >= 0) {
                        val prev = sessionRequestedItems[idx]
                        sessionRequestedItems[idx] = prev.copy(requestedQty = prev.requestedQty + parsed.quantity)
                    } else {
                        sessionRequestedItems.add(
                            AskosRequestedItem(parsed.product.id, parsed.product.name, parsed.variation, parsed.quantity)
                        )
                    }
                }
            }
            is AskosPosAction.RemoveItemFromCart -> {
                val idx = sessionRequestedItems.indexOfFirst {
                    it.productId == action.product.id && it.variation.equals(action.variation, ignoreCase = true)
                }
                if (idx >= 0) {
                    val nextQty = sessionRequestedItems[idx].requestedQty - action.quantity
                    if (nextQty <= 0.01) sessionRequestedItems.removeAt(idx)
                    else sessionRequestedItems[idx] = sessionRequestedItems[idx].copy(requestedQty = nextQty)
                }
            }
            else -> {}
        }

        latestOnAction(action)

        val shouldKeepListening = latestContinuous && when (action) {
            is AskosPosAction.OpenNewCart,
            is AskosPosAction.OpenCart,
            is AskosPosAction.AddItemToCart,
            is AskosPosAction.AddMultipleItemsToCart,
            is AskosPosAction.RemoveItemFromCart,
            is AskosPosAction.SetDiscount,
            is AskosPosAction.SelectCustomer,
            is AskosPosAction.SetOrderTypeOrTable,
            is AskosPosAction.StartCreateProduct -> true
            else -> false
        }

        val reply = when (action) {
            is AskosPosAction.OpenNewCart -> action.spokenReply
            is AskosPosAction.OpenCart -> action.spokenReply
            is AskosPosAction.AddItemToCart -> action.spokenReply
            is AskosPosAction.AddMultipleItemsToCart -> action.spokenReply
            is AskosPosAction.RemoveItemFromCart -> action.spokenReply
            is AskosPosAction.SetDiscount -> action.spokenReply
            is AskosPosAction.SelectCustomer -> action.spokenReply
            is AskosPosAction.HoldCurrentOrder -> action.spokenReply
            is AskosPosAction.SetOrderTypeOrTable -> action.spokenReply
            is AskosPosAction.OpenCheckout -> action.spokenReply
            is AskosPosAction.NavigateMenu -> action.spokenReply
            is AskosPosAction.StartCreateProduct -> action.spokenReply
            is AskosPosAction.SpeakOnlyInfo -> action.spokenReply
            is AskosPosAction.NotUnderstood -> action.spokenReply
        }
        speakReply(reply, autoRestartListening = shouldKeepListening)
    }

    fun startSmartListening() {
        ttsRef.value?.stop()
        speechManager.startListening(
            langCode = latestLang,
            preferOffline = true,
            onReady = { askosState = AskosState.LISTENING },
            onRmsChanged = { micLevel = it },
            onPartial = { partial -> lastTranscript = partial },
            onResults = { matches -> handleHypotheses(matches) },
            onError = { errMsg ->
                askosState = AskosState.IDLE
                micLevel = 0f
                askosReply = errMsg
            }
        )
    }

    startListeningRef.value = { startSmartListening() }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onMinimizeToFloating()
            startSmartListening()
        } else {
            Toast.makeText(context, "Izin mikrofon diperlukan agar AsKos bisa mendengar suara Anda.", Toast.LENGTH_LONG).show()
        }
    }

    fun triggerVoiceAndFloat() {
        if (askosState == AskosState.LISTENING) {
            speechManager.stopListening()
            askosState = AskosState.IDLE
        } else {
            if (speechManager.hasMicPermission()) {
                onMinimizeToFloating()
                startSmartListening()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    DisposableEffect(Unit) {
        val tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = ttsRef.value
                engine?.language = Locale("id", "ID")
                engine?.setPitch(if (latestChildVoice) 1.52f else 1.0f)
                engine?.setSpeechRate(if (latestChildVoice) 1.10f else 1.05f)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { askosState = AskosState.SPEAKING }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            if (utteranceId == "askos_auto_listen" && latestContinuous && latestSessionActive) {
                                askosState = AskosState.IDLE
                                mainHandler.postDelayed({ startListeningRef.value.invoke() }, 350L)
                            } else {
                                askosState = AskosState.IDLE
                            }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { askosState = AskosState.IDLE }
                    }
                })
                isTtsReady = true
            }
        }
        ttsRef.value = tts

        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            speechManager.destroy()
            try {
                ttsRef.value?.stop()
                ttsRef.value?.shutdown()
                ttsRef.value = null
            } catch (_: Exception) {}
            onMascotStateChange(AskosState.IDLE)
        }
    }

    // 1. Dialog Pengaturan & Kontrol Lengkap AsKos
    if (isDialogOpen) {
        Dialog(
            onDismissRequest = onCloseAll,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .wrapContentHeight(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                border = BorderStroke(1.5.dp, Color(0xFFD4AF37).copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AsKos — Asisten Pintar ZoKas",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${modelStatus.engineLabel} • Keranjang: $cartItemCount item",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onCloseAll, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Tutup")
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "id" to "Indonesia",
                            "jv" to "Jawa",
                            "su" to "Sunda",
                            "mad" to "Madura",
                            "en" to "English"
                        ).forEach { (code, label) ->
                            FilterChip(
                                selected = activeLang == code,
                                onClick = { activeLang = code },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    AskosMascotAvatar(
                        state = askosState,
                        size = 86.dp,
                        onClick = { triggerVoiceAndFloat() }
                    )

                    Text(
                        text = when (askosState) {
                            AskosState.LISTENING -> "Mendengarkan... silakan bicara"
                            AskosState.THINKING -> "AI mencocokkan suara & perintah..."
                            AskosState.SPEAKING -> "AsKos sedang menjawab..."
                            AskosState.HAPPY -> "Berhasil!"
                            AskosState.IDLE -> "Ketuk burung atau tombol Mic (otomatis jadi Floating Icon)"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        color = if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (lastTranscript.isNotBlank()) {
                                Text(
                                    text = "Kamu: \"$lastTranscript\"",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Text(
                                text = askosReply,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Jualan Aktif (Terus Mendengar)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Otomatis siap dengar item berikutnya setelah menambah pesanan",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = continuousSellMode,
                            onCheckedChange = { continuousSellMode = it }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Suara AsKos Anak-anak (Ceria)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (childVoiceMode) "Nada ceria khas burung kecil aktif" else "Nada suara normal",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = childVoiceMode,
                            onCheckedChange = { enabled ->
                                childVoiceMode = enabled
                                voicePrefs.edit().putBoolean("askos_child_voice", enabled).apply()
                                val sample = if (enabled) "Halo! Ini suara ceria AsKos." else "Halo, ini suara normal AsKos."
                                speakReply(sample, autoRestartListening = false)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Keranjang baru", "Cek pesanan?", "Omzet hari ini?", "Ada promo?").forEach { quickCmd ->
                            AssistChip(
                                onClick = {
                                    onMinimizeToFloating()
                                    handleHypotheses(listOf(quickCmd))
                                },
                                label = { Text(quickCmd, fontSize = 11.sp) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = { triggerVoiceAndFloat() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (askosState == AskosState.LISTENING)
                                MaterialTheme.colorScheme.error
                            else
                                MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Icon(
                            imageVector = if (askosState == AskosState.LISTENING) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (askosState == AskosState.LISTENING) "Berhenti Mendengar" else "Bicara dengan AsKos",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            placeholder = { Text("Atau ketik (cth: Ayam 5,5 Kg / Ke printer)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        IconButton(
                            onClick = {
                                if (manualInput.isNotBlank()) {
                                    val cmd = manualInput
                                    manualInput = ""
                                    onMinimizeToFloating()
                                    handleHypotheses(listOf(cmd))
                                }
                            }
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "Kirim", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    // 2. Floating Icon AsKos (Aktif saat bicara ATAU saat berada di layar Keranjang HP)
    if (!isDialogOpen && (isFloatingActive || showQuickFloatingShortcut)) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = 84.dp)
                    .offset { IntOffset(floatingOffsetX.roundToInt(), floatingOffsetY.roundToInt()) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            floatingOffsetX += dragAmount.x
                            floatingOffsetY += dragAmount.y
                        }
                    }
            ) {
                // Balon status ringkas hanya saat sesi Floating AsKos aktif
                if (isFloatingActive) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        shadowElevation = 6.dp,
                        border = BorderStroke(
                            1.2.dp,
                            if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else Color(0xFFD4AF37)
                        ),
                        modifier = Modifier.widthIn(max = 220.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (askosState) {
                                        AskosState.LISTENING -> "Mendengarkan..."
                                        AskosState.THINKING -> "Memproses..."
                                        AskosState.SPEAKING -> "AsKos menjawab"
                                        else -> "Ketuk burung u/ bicara"
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else Color(0xFFD4AF37)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.OpenInFull,
                                        contentDescription = "Perbesar",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp).clickable { onOpenDialog() }
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Tutup Floating",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(15.dp).clickable {
                                            speechManager.stopListening()
                                            ttsRef.value?.stop()
                                            askosState = AskosState.IDLE
                                            onCloseAll()
                                        }
                                    )
                                }
                            }
                            if (askosState == AskosState.LISTENING) {
                                Spacer(modifier = Modifier.height(3.dp))
                                LinearProgressIndicator(
                                    progress = { micLevel.coerceIn(0.1f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                    color = Color(0xFF00BFA5)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (askosState == AskosState.LISTENING && lastTranscript.isNotBlank())
                                    "\"$lastTranscript\""
                                else
                                    askosReply,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Ikon Floating Burung AsKos (stabil, kedip-kedip, paruh gerak)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(
                        2.dp,
                        if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else Color(0xFFD4AF37)
                    ),
                    modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AskosMascotAvatar(
                            state = askosState,
                            size = 46.dp,
                            onClick = {
                                if (isFloatingActive) {
                                    triggerVoiceAndFloat()
                                } else {
                                    onOpenDialog()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
