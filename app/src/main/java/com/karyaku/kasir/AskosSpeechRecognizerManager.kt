package com.karyaku.kasir

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.io.File

data class AskosOfflineModelStatus(
    val hasExternalAiModel: Boolean,
    val modelFileName: String?,
    val engineLabel: String
)

/**
 * Manajer Pengenal Suara Pintar AsKos (Upgrade 11):
 * - Multi-Hypothesis (mengambil hingga 5 kandidat transkripsi agar cocok di lingkungan toko bising)
 * - Smart Locale Routing (Indonesia, Jawa, Sunda, Madura, Melayu, Inggris)
 * - Auto-Fallback otomatis jika paket suara offline perangkat belum terunduh
 * - Noise-tolerant silence window (tidak mudah terpotong saat kasir jeda menyebut angka desimal)
 * - Siap mendeteksi model AI lokal opsional (.onnx / .bin) di folder internal aplikasi tanpa menambah beban .aab
 */
class AskosSpeechRecognizerManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false
    private var retriedWithoutOfflineFlag = false

    companion object {
        fun checkOfflineModelStatus(context: Context): AskosOfflineModelStatus {
            val dir = File(context.filesDir, "askos_models")
            val found = dir.listFiles()?.firstOrNull { f ->
                f.isFile && (f.name.endsWith(".onnx", ignoreCase = true) || f.name.endsWith(".bin", ignoreCase = true))
            }
            return if (found != null) {
                AskosOfflineModelStatus(
                    hasExternalAiModel = true,
                    modelFileName = found.name,
                    engineLabel = "AI Lokal (${found.name}) + Fonetik Daerah"
                )
            } else {
                AskosOfflineModelStatus(
                    hasExternalAiModel = false,
                    modelFileName = null,
                    engineLabel = "Hybrid STT + AI Fonetik Bahasa Daerah"
                )
            }
        }

        fun mapLanguageToBcp47(langCode: String): String {
            return when (langCode.lowercase()) {
                "jv", "jawa" -> "jv-ID"
                "su", "sunda" -> "su-ID"
                "en", "english" -> "en-US"
                // Madura, Melayu, Minang, Betawi, dll paling akurat ditangkap akustik id-ID + kamus fonetik lokal
                else -> "id-ID"
            }
        }
    }

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startListening(
        langCode: String = "id",
        preferOffline: Boolean = true,
        onReady: () -> Unit = {},
        onRmsChanged: (Float) -> Unit = {},
        onPartial: (String) -> Unit = {},
        onResults: (List<String>) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasMicPermission()) {
            onError("Izin mikrofon belum diberikan.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Layanan pengenal suara tidak tersedia di perangkat ini.")
            return
        }

        retriedWithoutOfflineFlag = false
        launchRecognizerInternal(
            langCode = langCode,
            preferOffline = preferOffline,
            onReady = onReady,
            onRmsChanged = onRmsChanged,
            onPartial = onPartial,
            onResults = onResults,
            onError = onError
        )
    }

    private fun launchRecognizerInternal(
        langCode: String,
        preferOffline: Boolean,
        onReady: () -> Unit,
        onRmsChanged: (Float) -> Unit,
        onPartial: (String) -> Unit,
        onResults: (List<String>) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            try {
                speechRecognizer?.cancel()
                val sr = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
                    speechRecognizer = it
                }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListeningActive = true
                        onReady()
                    }

                    override fun onBeginningOfSpeech() {
                        isListeningActive = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        // Normalisasi rentang dB (-2f .. 10f) menjadi 0f..1f untuk visualizer
                        val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        onRmsChanged(norm)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        isListeningActive = false
                        onRmsChanged(0f)
                    }

                    override fun onError(error: Int) {
                        isListeningActive = false
                        onRmsChanged(0f)

                        // Auto-fallback: jika offline pack bahasa daerah / id-ID belum diunduh di HP user,
                        // otomatis coba sekali lagi tanpa paksaan offline & fallback ke id-ID.
                        val isOfflineOrLangError = error == SpeechRecognizer.ERROR_NETWORK ||
                            error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE

                        if (isOfflineOrLangError && !retriedWithoutOfflineFlag) {
                            retriedWithoutOfflineFlag = true
                            val fallbackLang = if (langCode == "en") "en" else "id"
                            launchRecognizerInternal(
                                langCode = fallbackLang,
                                preferOffline = false,
                                onReady = onReady,
                                onRmsChanged = onRmsChanged,
                                onPartial = onPartial,
                                onResults = onResults,
                                onError = onError
                            )
                            return
                        }

                        val friendlyMsg = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Belum terdengar jelas. Coba ucapkan lebih dekat ke mikrofon."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tidak ada suara terdeteksi. Ketuk mikrofon untuk mulai lagi."
                            SpeechRecognizer.ERROR_AUDIO -> "Mikrofon sedang dipakai aplikasi lain atau bermasalah."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Paket suara offline belum terpasang & internet tidak aktif. Kamu tetap bisa ketik manual."
                            else -> "Pengenal suara berhenti (kode $error). Ketuk mikrofon untuk coba lagi."
                        }
                        onError(friendlyMsg)
                    }

                    override fun onResults(results: Bundle?) {
                        isListeningActive = false
                        onRmsChanged(0f)
                        val matches = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.map { it.trim() }
                            ?.filter { it.isNotBlank() }
                            ?: emptyList()
                        if (matches.isEmpty()) {
                            onError("Suara belum terbaca. Coba ulangi lagi ya.")
                        } else {
                            onResults(matches)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        if (!partial.isNullOrBlank()) {
                            onPartial(partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val bcp47 = mapLanguageToBcp47(langCode)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, bcp47)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                    // Beri ruang jeda lebih lega agar ucapan seperti "Ayam ... 5 koma 5 kilo" tidak terpotong
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1800L)
                }

                isListeningActive = true
                sr.startListening(intent)
            } catch (e: Exception) {
                isListeningActive = false
                onError("Gagal memulai mikrofon: ${e.message}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                isListeningActive = false
                speechRecognizer?.stopListening()
            } catch (_: Exception) {}
        }
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            isListeningActive = false
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {}
    }
}
