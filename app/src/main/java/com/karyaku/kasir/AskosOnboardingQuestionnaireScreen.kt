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
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.karyaku.kasir.data.local.UserEntity
import java.util.Locale

/**
 * Gerbang Pendaftaran Awal ZoKas (Upgrade 11):
 * User bisa memilih:
 *  1. Daftar Bareng AsKos (Kuisioner interaktif + opsi suara/ketik)
 *  2. Daftar Manual (Formulir existing SetupWizardScreen — aman jika mic bermasalah)
 */
@Composable
fun AskosOnboardingEntryScreen(
    settingsManager: SettingsManager,
    viewModel: PosViewModel,
    onSetupComplete: (UserEntity) -> Unit
) {
    var useManualExisting by rememberSaveable { mutableStateOf(false) }

    if (useManualExisting) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Bar kecil di atas agar user bisa kembali ke mode AsKos jika mau
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Mode Pendaftaran Manual",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { useManualExisting = false },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("Pakai Asisten AsKos", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                SetupWizardScreen(
                    settingsManager = settingsManager,
                    viewModel = viewModel,
                    onSetupComplete = onSetupComplete
                )
            }
        }
    } else {
        AskosOnboardingQuestionnaireScreen(
            settingsManager = settingsManager,
            viewModel = viewModel,
            onSwitchToManual = { useManualExisting = true },
            onSetupComplete = onSetupComplete
        )
    }
}

private data class AskosBizChoice(
    val key: String,
    val title: String,
    val subtitle: String,
    val mappedBusinessType: String,
    val defaultPreset: ZokasUsagePreset
)

private val ASKOS_BIZ_CHOICES = listOf(
    AskosBizChoice("WARUNG", "Warung / Toko Kelontong", "Sembako, snack, minuman, kebutuhan harian", "RETAIL", ZokasUsagePreset.KASIR_TUNAI_KILAT),
    AskosBizChoice("KULINER", "Kuliner / Kafe / Kedai", "Makanan, minuman, meja, dapur (KDS)", "KULINER", ZokasUsagePreset.KULINER_MEJA_KDS),
    AskosBizChoice("PASAR", "Daging / Ayam / Bahan Pokok", "Timbangan desimal (Kg), stok & rendemen", "RETAIL", ZokasUsagePreset.STOK_DAN_PRODUKSI),
    AskosBizChoice("JASA", "Jasa / Laundry / Bengkel", "Layanan, DP/Kas Bon, transfer & QRIS", "JASA", ZokasUsagePreset.KASIR_MULTI_BAYAR),
    AskosBizChoice("NOTA", "Fotokopi / Percetakan / Nota", "Fokus buat & kirim Nota Kontan / struk", "JASA", ZokasUsagePreset.NOTA_SAJA)
)

@Composable
fun AskosOnboardingQuestionnaireScreen(
    settingsManager: SettingsManager,
    viewModel: PosViewModel,
    onSwitchToManual: () -> Unit,
    onSetupComplete: (UserEntity) -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // Step 0: Pilih Bahasa & Mode | 1: Nama Toko & Owner | 2: Jenis Usaha | 3: Fokus Fitur | 4: PIN & Selesai
    var currentStep by rememberSaveable { mutableIntStateOf(0) }
    var selectedLang by rememberSaveable { mutableStateOf(LanguageManager.normalizeLang(settingsManager.language)) }

    var storeName by rememberSaveable { mutableStateOf(settingsManager.storeName ?: "") }
    var ownerName by rememberSaveable { mutableStateOf("") }
    var selectedBizKey by rememberSaveable { mutableStateOf("WARUNG") }
    var selectedPresetKey by rememberSaveable { mutableStateOf(ZokasUsagePreset.KASIR_TUNAI_KILAT.key) }
    var pinCode by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }

    var askosState by remember { mutableStateOf(AskosState.SPEAKING) }
    var isTtsReady by remember { mutableStateOf(false) }
    var voiceEnabled by rememberSaveable { mutableStateOf(true) }
    var voiceTargetField by remember { mutableStateOf("STORE") } // "STORE" | "OWNER"

    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    val recognizerRef = remember { mutableStateOf<SpeechRecognizer?>(null) }

    val langOptions = remember {
        listOf(
            Triple("id", "Indonesia", "Halo! Aku AsKos. Yuk atur tokomu bareng-bareng, gampang dan cepat!"),
            Triple("jv", "Basa Jawa", "Halo! Aku AsKos. Ayo ngatur tokomu bareng-bareng, gampang lan cepet!"),
            Triple("su", "Basa Sunda", "Halo! Abdi AsKos. Hayu urang atur toko anjeun babarengan, gampil sareng gancang!"),
            Triple("mad", "Madura", "Halo! Engkok AsKos. Mayo ngator tokona abareng, gampang ban ceppet!"),
            Triple("en", "English", "Hi! I am AsKos. Let us set up your store together, quick and easy!")
        )
    }

    val activeGreeting = remember(selectedLang) {
        langOptions.firstOrNull { it.first == selectedLang }?.third ?: langOptions.first().third
    }

    val stepPromptText = when (currentStep) {
        0 -> activeGreeting
        1 -> when (selectedLang) {
            "jv" -> "Jeneng tokomu lan jenengmu sapa? Bisa diketik utawa pencet tombol Mic ya."
            "su" -> "Naon nami toko sareng nami anjeun? Tiasa diketik atanapi pencet tombol Mic."
            "mad" -> "Sapa nyamana tokona ban nyamana sampeyan? Bisa eketik otaba pencet Mic."
            "en" -> "What is your store name and your name? You can type or tap the Mic button."
            else -> "Nama usaha dan nama panggilanmu apa nih? Boleh ketik atau pencet tombol Mic ya!"
        }
        2 -> when (selectedLang) {
            "jv" -> "Saben dina dodolan apa? Pilih salah siji sing paling cocok."
            "su" -> "Sadidinten icalan naon? Mangga pilih anu paling cocog."
            "en" -> "What type of business do you run? Pick the closest one."
            else -> "Sehari-hari jualan apa? Pilih yang paling dekat dengan usahamu ya!"
        }
        3 -> when (selectedLang) {
            "jv" -> "Pengin tampilan kasir sing simpel utawa lengkap? Mengko tetep bisa diowahi."
            "en" -> "Do you want a simple cashier or full features? You can always change this later."
            else -> "Mau tampilan yang simpel dulu atau langsung lengkap? Tenang, nanti bisa diubah kapan saja."
        }
        else -> when (selectedLang) {
            "jv" -> "Terakhir, gawe PIN 6 angka kanggo keamanan akun Owner."
            "en" -> "Last step, create a 6-digit PIN to secure your Owner account."
            else -> "Terakhir! Buat PIN 6 angka untuk keamanan akun Owner. Setelah ini langsung siap jualan!"
        }
    }

    fun speak(text: String) {
        if (!voiceEnabled || !isTtsReady) {
            askosState = AskosState.IDLE
            return
        }
        val engine = ttsRef.value ?: return
        val locale = if (selectedLang == "en") Locale.US else Locale("id", "ID")
        engine.language = locale
        askosState = AskosState.SPEAKING
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "askos_onboard")
    }

    LaunchedEffect(currentStep, selectedLang, isTtsReady) {
        if (isTtsReady && voiceEnabled) {
            speak(stepPromptText)
        }
    }

    fun startVoiceInput(target: String) {
        voiceTargetField = target
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "Mikrofon suara tidak tersedia. Silakan ketik manual.", Toast.LENGTH_SHORT).show()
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
                    override fun onReadyForSpeech(params: Bundle?) { askosState = AskosState.LISTENING }
                    override fun onBeginningOfSpeech() { askosState = AskosState.LISTENING }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { askosState = AskosState.THINKING }
                    override fun onError(error: Int) {
                        askosState = AskosState.IDLE
                        Toast.makeText(context, "Suara kurang jelas. Silakan coba lagi atau ketik manual.", Toast.LENGTH_SHORT).show()
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                        if (spoken.isNotBlank()) {
                            if (voiceTargetField == "STORE") storeName = spoken
                            else ownerName = spoken
                            askosState = AskosState.HAPPY
                        } else {
                            askosState = AskosState.IDLE
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (selectedLang == "en") "en-US" else "id-ID")
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                askosState = AskosState.LISTENING
                sr.startListening(intent)
            } catch (_: Exception) {
                askosState = AskosState.IDLE
                Toast.makeText(context, "Gagal membuka mikrofon. Silakan ketik manual.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceInput(voiceTargetField)
        else Toast.makeText(context, "Izin mikrofon ditolak. Kamu tetap bisa lanjut dengan mengetik.", Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(Unit) {
        val tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsRef.value?.language = Locale("id", "ID")
                ttsRef.value?.setSpeechRate(1.05f)
                ttsRef.value?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { askosState = AskosState.SPEAKING }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { askosState = AskosState.IDLE }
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
            try { recognizerRef.value?.destroy() } catch (_: Exception) {}
            try { ttsRef.value?.stop(); ttsRef.value?.shutdown() } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar: Progress & tombol selalu tersedia untuk pindah ke Mode Manual
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (currentStep == 0) "Selamat Datang di ZoKas" else "Langkah $currentStep dari 4",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        voiceEnabled = !voiceEnabled
                        if (!voiceEnabled) ttsRef.value?.stop()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (voiceEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                        contentDescription = "Suara AsKos",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                TextButton(
                    onClick = {
                        ttsRef.value?.stop()
                        onSwitchToManual()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("Mode Manual", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (currentStep > 0) {
            LinearProgressIndicator(
                progress = { currentStep / 4f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                color = Color(0xFFD4AF37)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Maskot AsKos (Kedip-kedip + Paruh Gerak)
            AskosMascotAvatar(
                state = askosState,
                size = 96.dp,
                onClick = { speak(stepPromptText) }
            )

            // Balon ucapan AsKos
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) {
                Text(
                    text = stepPromptText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedContent(targetState = currentStep, label = "askos_onboard_step") { step ->
                when (step) {
                    0 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "1. Pilih bahasa yang paling nyaman:",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            langOptions.forEach { (code, label, _) ->
                                val isSel = selectedLang == code
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) Color(0xFFD4AF37).copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) Color(0xFFD4AF37) else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedLang = code
                                        settingsManager.language = code
                                        LanguageManager.setLanguage(context, code)
                                        ZokasLocaleManager.setLanguage(context, code)
                                        askosState = AskosState.HAPPY
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(label, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp)
                                        if (isSel) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFFD4AF37), modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = storeName,
                                onValueChange = { storeName = it },
                                label = { Text("Nama Toko / Usaha *") },
                                placeholder = { Text("Contoh: Warung Berkah / Kedai Kopi") },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        voiceTargetField = "STORE"
                                        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                        if (hasPerm) startVoiceInput("STORE")
                                        else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }) {
                                        Icon(Icons.Default.Mic, contentDescription = "Sebutkan Nama Toko", tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )

                            OutlinedTextField(
                                value = ownerName,
                                onValueChange = { ownerName = it },
                                label = { Text("Nama Pemilik (Owner) *") },
                                placeholder = { Text("Contoh: Budi / Siti") },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        voiceTargetField = "OWNER"
                                        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                        if (hasPerm) startVoiceInput("OWNER")
                                        else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }) {
                                        Icon(Icons.Default.Mic, contentDescription = "Sebutkan Nama Owner", tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )

                            Text(
                                text = "Tips: Jika mikrofon HP sedang bermasalah, cukup ketik langsung di kotak di atas.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    2 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ASKOS_BIZ_CHOICES.forEach { biz ->
                                val isSel = selectedBizKey == biz.key
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedBizKey = biz.key
                                        selectedPresetKey = biz.defaultPreset.key
                                        askosState = AskosState.HAPPY
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(biz.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(biz.subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        val presets = listOf(
                            ZokasUsagePreset.NOTA_SAJA,
                            ZokasUsagePreset.KASIR_TUNAI_KILAT,
                            ZokasUsagePreset.KASIR_MULTI_BAYAR,
                            ZokasUsagePreset.STOK_DAN_PRODUKSI,
                            ZokasUsagePreset.KULINER_MEJA_KDS,
                            ZokasUsagePreset.LENGKAP_MULTI_UNIT
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            presets.forEach { preset ->
                                val isSel = selectedPresetKey == preset.key
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSel) Color(0xFFD4AF37).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isSel) 2.dp else 1.dp,
                                        color = if (isSel) Color(0xFFD4AF37) else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selectedPresetKey = preset.key
                                        askosState = AskosState.HAPPY
                                    }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(preset.titleId, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                        Text(preset.descId, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    4 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = pinCode,
                                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) pinCode = it },
                                label = { Text("PIN Owner (6 Digit Angka) *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = confirmPin,
                                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) confirmPin = it },
                                label = { Text("Ulangi PIN Owner *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Ringkasan Toko:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("• Toko: ${storeName.ifBlank { "-" }}", fontSize = 12.sp)
                                    Text("• Owner: ${ownerName.ifBlank { "-" }}", fontSize = 12.sp)
                                    Text("• Preset: ${ZokasUsagePreset.fromKey(selectedPresetKey).titleId}", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Tombol Navigasi Bawah
        if (currentStep == 0) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { currentStep = 1 },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Mulai Bareng AsKos", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        ttsRef.value?.stop()
                        onSwitchToManual()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text("Daftar Manual (Formulir Lengkap)", fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { currentStep = (currentStep - 1).coerceAtLeast(0) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Kembali")
                }

                Button(
                    onClick = {
                        when (currentStep) {
                            1 -> {
                                if (storeName.isBlank() || ownerName.isBlank()) {
                                    Toast.makeText(context, "Nama toko dan nama pemilik wajib diisi.", Toast.LENGTH_SHORT).show()
                                } else {
                                    currentStep = 2
                                }
                            }
                            2 -> currentStep = 3
                            3 -> currentStep = 4
                            4 -> {
                                if (pinCode.length != 6) {
                                    Toast.makeText(context, "PIN harus tepat 6 digit angka.", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                if (pinCode != confirmPin) {
                                    Toast.makeText(context, "Konfirmasi PIN tidak sama.", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val biz = ASKOS_BIZ_CHOICES.firstOrNull { it.key == selectedBizKey } ?: ASKOS_BIZ_CHOICES.first()
                                val preset = ZokasUsagePreset.fromKey(selectedPresetKey)
                                val isKuliner = biz.mappedBusinessType.equals("KULINER", ignoreCase = true)

                                settingsManager.language = selectedLang
                                LanguageManager.setLanguage(context, selectedLang)
                                ZokasLocaleManager.setLanguage(context, selectedLang)
                                settingsManager.storeName = storeName.trim()
                                settingsManager.businessType = biz.mappedBusinessType
                                settingsManager.businessDetailName = biz.title
                                settingsManager.paymentMethods = setOf("CASH")
                                settingsManager.isTableModeEnabled = isKuliner

                                val visCfg = FeatureVisibilityManager.configForPreset(preset, isCulinary = isKuliner)
                                FeatureVisibilityManager.syncToSettingsManager(context, settingsManager, visCfg)
                                settingsManager.isSetupCompleted = true

                                val adminEntity = UserEntity(
                                    id = 1L,
                                    name = ownerName.trim(),
                                    pin = hashPin(pinCode),
                                    role = "OWNER",
                                    totalCommission = 0L,
                                    branchId = 1L
                                )
                                viewModel.addUser(ownerName.trim(), pinCode, "OWNER", 0L, adminEntity)
                                ttsRef.value?.stop()
                                onSetupComplete(adminEntity)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.4f).height(48.dp)
                ) {
                    Text(
                        text = if (currentStep == 4) "Selesai & Mulai Jualan!" else "Lanjut",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
