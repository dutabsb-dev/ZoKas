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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.karyaku.kasir.data.local.ProductEntity
import java.util.Locale

@Composable
fun AskosAssistantDialog(
    products: List<ProductEntity>,
    cartItemCount: Int,
    language: String = "id",
    onAction: (AskosPosAction) -> Unit,
    onMascotStateChange: (AskosState) -> Unit = {},
    onDismiss: () -> Unit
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
        mutableStateOf("Halo! Saya AsKos. Tekan mikrofon lalu bilang \"Keranjang baru\" atau sebutkan barang seperti \"Ayam 5,5 Kg dan gula 2 kilo\".")
    }
    val voicePrefs = remember { context.getSharedPreferences("zokas_askos_prefs", Context.MODE_PRIVATE) }
    var childVoiceMode by remember { mutableStateOf(voicePrefs.getBoolean("askos_child_voice", true)) }
    var continuousSellMode by remember { mutableStateOf(true) }
    var manualInput by remember { mutableStateOf("") }
    var isTtsReady by remember { mutableStateOf(false) }

    val latestProducts by rememberUpdatedState(products)
    val latestOnAction by rememberUpdatedState(onAction)
    val latestContinuous by rememberUpdatedState(continuousSellMode)
    val latestLang by rememberUpdatedState(activeLang)
    val latestChildVoice by rememberUpdatedState(childVoiceMode)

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
            if (autoRestartListening) {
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

        val action = AskosVoicePosEngine.parseHypotheses(hypotheses, latestProducts, latestLang)
        latestOnAction(action)

        val shouldKeepListening = latestContinuous && when (action) {
            is AskosPosAction.OpenNewCart,
            is AskosPosAction.OpenCart,
            is AskosPosAction.AddItemToCart,
            is AskosPosAction.AddMultipleItemsToCart,
            is AskosPosAction.RemoveItemFromCart -> true
            else -> false
        }

        val reply = when (action) {
            is AskosPosAction.OpenNewCart -> action.spokenReply
            is AskosPosAction.OpenCart -> action.spokenReply
            is AskosPosAction.AddItemToCart -> action.spokenReply
            is AskosPosAction.AddMultipleItemsToCart -> action.spokenReply
            is AskosPosAction.RemoveItemFromCart -> action.spokenReply
            is AskosPosAction.OpenCheckout -> action.spokenReply
            is AskosPosAction.NavigateMenu -> action.spokenReply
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
            startSmartListening()
        } else {
            Toast.makeText(context, "Izin mikrofon diperlukan agar AsKos bisa mendengar suara Anda.", Toast.LENGTH_LONG).show()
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
                            if (utteranceId == "askos_auto_listen" && latestContinuous) {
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

    Dialog(
        onDismissRequest = onDismiss,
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
                // Header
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
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Pemilih Bahasa & Logat Daerah Cepat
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

                // Avatar Burung AsKos (Kedip-kedip + Paruh Gerak)
                AskosMascotAvatar(
                    state = askosState,
                    size = 88.dp,
                    onClick = {
                        if (askosState == AskosState.LISTENING) {
                            speechManager.stopListening()
                            askosState = AskosState.IDLE
                        } else {
                            if (speechManager.hasMicPermission()) startSmartListening()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )

                // Indikator level suara langsung saat mendengarkan
                if (askosState == AskosState.LISTENING) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(0.7f).padding(vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color(0xFF00BFA5),
                            modifier = Modifier.size(16.dp)
                        )
                        LinearProgressIndicator(
                            progress = { micLevel.coerceIn(0.08f, 1f) },
                            modifier = Modifier.weight(1f).height(6.dp),
                            color = Color(0xFF00BFA5)
                        )
                    }
                }

                Text(
                    text = when (askosState) {
                        AskosState.LISTENING -> "Mendengarkan... silakan bicara"
                        AskosState.THINKING -> "AI mencocokkan suara & produk..."
                        AskosState.SPEAKING -> "AsKos sedang menjawab..."
                        AskosState.HAPPY -> "Berhasil!"
                        AskosState.IDLE -> "Ketuk burung atau tombol Mic untuk bicara"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Balon Balasan AsKos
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
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Start
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Mode Jualan Aktif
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

                // Mode Suara Anak-anak (Lucu) vs Normal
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

                // Tombol Cepat Contoh Perintah
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Keranjang baru", "Buka keranjang", "Bayar tunai", "Tutup kasir").forEach { quickCmd ->
                        AssistChip(
                            onClick = { handleHypotheses(listOf(quickCmd)) },
                            label = { Text(quickCmd, fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Tombol Mikrofon Utama
                Button(
                    onClick = {
                        if (askosState == AskosState.LISTENING) {
                            speechManager.stopListening()
                            askosState = AskosState.IDLE
                        } else {
                            if (speechManager.hasMicPermission()) startSmartListening()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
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

                // Fallback ketik singkat
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        placeholder = { Text("Atau ketik (cth: Ayam 5,5 Kg dan gula 2)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    IconButton(
                        onClick = {
                            if (manualInput.isNotBlank()) {
                                val cmd = manualInput
                                manualInput = ""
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
