package com.karyaku.kasir

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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
import androidx.core.content.ContextCompat
import com.karyaku.kasir.data.local.ProductEntity
import java.util.Locale

@Composable
fun AskosAssistantDialog(
    products: List<ProductEntity>,
    cartItemCount: Int,
    onAction: (AskosPosAction) -> Unit,
    onMascotStateChange: (AskosState) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var askosState by remember { mutableStateOf(AskosState.IDLE) }
    var lastTranscript by remember { mutableStateOf("") }
    var askosReply by remember {
        mutableStateOf("Halo! Saya AsKos. Tekan mikrofon lalu bilang "Keranjang baru" atau sebutkan barang seperti "Ayam 5,5 Kg".")
    }
    var continuousSellMode by remember { mutableStateOf(true) }
    var manualInput by remember { mutableStateOf("") }
    var isTtsReady by remember { mutableStateOf(false) }

    val latestProducts by rememberUpdatedState(products)
    val latestOnAction by rememberUpdatedState(onAction)
    val latestContinuous by rememberUpdatedState(continuousSellMode)

    LaunchedEffect(askosState) {
        onMascotStateChange(askosState)
    }

    // Text-to-Speech (TTS) Engine
    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    val recognizerRef = remember { mutableStateOf<SpeechRecognizer?>(null) }
    val startListeningRef = remember { mutableStateOf<() -> Unit>({}) }

    fun speakReply(text: String, autoRestartListening: Boolean) {
        askosReply = text
        val engine = ttsRef.value
        if (engine != null && isTtsReady) {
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

    fun handleCommandText(rawText: String) {
        if (rawText.isBlank()) {
            askosState = AskosState.IDLE
            return
        }
        lastTranscript = rawText
        askosState = AskosState.THINKING

        val action = AskosVoicePosEngine.parseCommand(rawText, latestProducts)
        latestOnAction(action)

        val shouldKeepListening = latestContinuous && when (action) {
            is AskosPosAction.OpenNewCart,
            is AskosPosAction.OpenCart,
            is AskosPosAction.AddItemToCart,
            is AskosPosAction.RemoveItemFromCart -> true
            else -> false
        }

        val reply = when (action) {
            is AskosPosAction.OpenNewCart -> action.spokenReply
            is AskosPosAction.OpenCart -> action.spokenReply
            is AskosPosAction.AddItemToCart -> action.spokenReply
            is AskosPosAction.RemoveItemFromCart -> action.spokenReply
            is AskosPosAction.OpenCheckout -> action.spokenReply
            is AskosPosAction.NavigateMenu -> action.spokenReply
            is AskosPosAction.NotUnderstood -> action.spokenReply
        }
        speakReply(reply, autoRestartListening = shouldKeepListening)
    }

    fun createAndStartListening() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "Layanan pengenal suara tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
            askosState = AskosState.IDLE
            return
        }

        mainHandler.post {
            try {
                ttsRef.value?.stop()
                recognizerRef.value?.cancel()
                val sr = recognizerRef.value ?: SpeechRecognizer.createSpeechRecognizer(context).also {
                    recognizerRef.value = it
                }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        askosState = AskosState.LISTENING
                    }
                    override fun onBeginningOfSpeech() {
                        askosState = AskosState.LISTENING
                    }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        askosState = AskosState.THINKING
                    }
                    override fun onError(error: Int) {
                        askosState = AskosState.IDLE
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Belum terdengar jelas. Tekan mikrofon untuk coba lagi."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tidak ada suara terdeteksi. Tekan mikrofon untuk bicara."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Butuh paket suara offline Bahasa Indonesia atau koneksi internet."
                            else -> "Pengenal suara berhenti (kode $error). Coba tekan mikrofon lagi."
                        }
                        askosReply = msg
                    }
                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull().orEmpty()
                        handleCommandText(best)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            lastTranscript = partial
                        }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                }
                askosState = AskosState.LISTENING
                sr.startListening(intent)
            } catch (e: Exception) {
                askosState = AskosState.IDLE
                askosReply = "Gagal memulai mikrofon: ${e.message}"
            }
        }
    }

    startListeningRef.value = { createAndStartListening() }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            createAndStartListening()
        } else {
            Toast.makeText(context, "Izin mikrofon diperlukan agar AsKos bisa mendengar suara Anda.", Toast.LENGTH_LONG).show()
        }
    }

    DisposableEffect(Unit) {
        val tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = ttsRef.value
                engine?.language = Locale("id", "ID")
                engine?.setSpeechRate(1.05f)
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
            try {
                recognizerRef.value?.destroy()
                recognizerRef.value = null
            } catch (_: Exception) {}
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
                    Column {
                        Text(
                            text = "AsKos — Asisten Pintar ZoKas",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Keranjang saat ini: $cartItemCount item",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Avatar Burung AsKos (Kedip-kedip + Paruh Gerak)
                AskosMascotAvatar(
                    state = askosState,
                    size = 92.dp,
                    onClick = {
                        if (askosState == AskosState.LISTENING) {
                            recognizerRef.value?.stopListening()
                            askosState = AskosState.IDLE
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) createAndStartListening()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )

                Text(
                    text = when (askosState) {
                        AskosState.LISTENING -> "Mendengarkan... silakan bicara"
                        AskosState.THINKING -> "Memproses perintah..."
                        AskosState.SPEAKING -> "AsKos sedang menjawab..."
                        AskosState.HAPPY -> "Berhasil!"
                        AskosState.IDLE -> "Ketuk burung atau tombol Mic untuk bicara"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (askosState == AskosState.LISTENING) Color(0xFF00BFA5) else MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Balon Balasan AsKos
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (lastTranscript.isNotBlank()) {
                            Text(
                                text = "Kamu: "$lastTranscript"",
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

                Spacer(modifier = Modifier.height(10.dp))

                // Mode Jualan Aktif (Auto dengar lagi setelah tambah item)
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

                Spacer(modifier = Modifier.height(8.dp))

                // Tombol Cepat Contoh Perintah
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Keranjang baru", "Buka keranjang", "Bayar tunai", "Tutup kasir").forEach { quickCmd ->
                        AssistChip(
                            onClick = { handleCommandText(quickCmd) },
                            label = { Text(quickCmd, fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Tombol Mikrofon Utama
                Button(
                    onClick = {
                        if (askosState == AskosState.LISTENING) {
                            recognizerRef.value?.stopListening()
                            askosState = AskosState.IDLE
                        } else {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) createAndStartListening()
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

                // Fallback ketik singkat jika kondisi toko sangat bising
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { manualInput = it },
                        placeholder = { Text("Atau ketik (cth: Ayam 5,5 Kg)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    IconButton(
                        onClick = {
                            if (manualInput.isNotBlank()) {
                                val cmd = manualInput
                                manualInput = ""
                                handleCommandText(cmd)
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
