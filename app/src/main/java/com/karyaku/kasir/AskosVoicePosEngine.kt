package com.karyaku.kasir

import com.karyaku.kasir.data.local.ProductEntity
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class AskosParsedCartItem(
    val product: ProductEntity,
    val quantity: Double,
    val unitLabel: String
)

/**
 * Hasil terjemahan perintah suara kasir untuk dieksekusi oleh PosScreen / MainActivity
 */
sealed class AskosPosAction {
    data class OpenNewCart(val spokenReply: String) : AskosPosAction()
    data class OpenCart(val spokenReply: String) : AskosPosAction()

    data class AddItemToCart(
        val product: ProductEntity,
        val quantity: Double,
        val unitLabel: String,
        val spokenReply: String
    ) : AskosPosAction()

    /** Mendukung ucapan banyak item sekaligus: "Ayam 5,5 Kg dan gula 2 kilo" */
    data class AddMultipleItemsToCart(
        val items: List<AskosParsedCartItem>,
        val spokenReply: String
    ) : AskosPosAction()

    data class RemoveItemFromCart(
        val product: ProductEntity,
        val quantity: Double,
        val spokenReply: String
    ) : AskosPosAction()

    data class OpenCheckout(
        val paymentMethod: String? = null,
        val cashAmount: Long? = null,
        val spokenReply: String
    ) : AskosPosAction()

    data class NavigateMenu(
        val targetRoute: String,
        val spokenReply: String
    ) : AskosPosAction()

    data class NotUnderstood(val spokenReply: String) : AskosPosAction()
}

/**
 * Mesin NLP + AI Fonetik Lokal + Bahasa Daerah Indonesia untuk AsKos (Upgrade 11)
 * Mendukung: Indonesia, Jawa, Sunda, Madura, Melayu, Minang, Betawi, Banjar, Manado, Ambon, Bali, Inggris.
 */
object AskosVoicePosEngine {

    // Kamus angka multi-bahasa daerah Indonesia + pecahan umum pasar
    private val numberWords = mapOf(
        // Pecahan
        "setengah" to "0.5", "separuh" to "0.5", "separo" to "0.5", "satengah" to "0.5", "satengnga" to "0.5", "half" to "0.5",
        "seperempat" to "0.25", "seprapat" to "0.25", "saparapat" to "0.25", "quarter" to "0.25",
        "tiga perempat" to "0.75",
        // 1
        "satu" to "1", "siji" to "1", "setunggal" to "1", "hiji" to "1", "settong" to "1",
        "ciek" to "1", "besik" to "1", "se" to "1", "sak" to "1", "sa" to "1", "one" to "1",
        // 2
        "dua" to "2", "loro" to "2", "kalih" to "2", "duwa" to "2", "duo" to "2", "two" to "2",
        // 3
        "tiga" to "3", "telu" to "3", "tilu" to "3", "tello" to "3", "tigo" to "3", "three" to "3",
        // 4
        "empat" to "4", "papat" to "4", "sekawan" to "4", "opat" to "4", "empa" to "4", "ampek" to "4", "pat" to "4", "four" to "4",
        // 5
        "lima" to "5", "limo" to "5", "gangsal" to "5", "lema" to "5", "five" to "5",
        // 6
        "enam" to "6", "nem" to "6", "genep" to "6", "ennem" to "6", "anam" to "6", "six" to "6",
        // 7
        "tujuh" to "7", "pitu" to "7", "peto" to "7", "tujuah" to "7", "seven" to "7",
        // 8
        "delapan" to "8", "wolu" to "8", "dalapan" to "8", "ballu" to "8", "salapan" to "8", "eight" to "8",
        // 9
        "sembilan" to "9", "sanga" to "9", "songo" to "9", "salapan" to "9", "nine" to "9",
        // 10
        "sepuluh" to "10", "sedasa" to "10", "sapuluh" to "10", "sapolo" to "10", "sapuluah" to "10", "ten" to "10",
        // Belasan & puluhan umum
        "sebelas" to "11", "sewelas" to "11", "sabelas" to "11",
        "duabelas" to "12", "rolas" to "12", "selusin" to "12", "lusin" to "12",
        "limabelas" to "15", "limolas" to "15",
        "duapuluh" to "20", "rongpuluh" to "20"
    )

    // Normalisasi sinonim perintah bahasa daerah -> kata baku internal
    private val regionalPhraseMap = listOf(
        // Keranjang baru
        "kranjang anyar" to "keranjang baru",
        "karanjang anyar" to "keranjang baru",
        "pesenan anyar" to "keranjang baru",
        "orderan anyar" to "keranjang baru",
        "nota anyar" to "keranjang baru",
        "nota baru" to "keranjang baru",
        "bikin baru" to "keranjang baru",
        "gawe anyar" to "keranjang baru",
        "damel anyar" to "keranjang baru",
        "new cart" to "keranjang baru",
        // Buka keranjang
        "bukak kranjang" to "buka keranjang",
        "buka kranjang" to "buka keranjang",
        "delok kranjang" to "buka keranjang",
        "tingali karanjang" to "buka keranjang",
        "liat keranjang" to "buka keranjang",
        // Bayar
        "mbayar" to "bayar",
        "mayar" to "bayar",
        "majar" to "bayar",
        "bayaran" to "bayar",
        "kontan" to "tunai",
        "keris" to "qris",
        "kris" to "qris",
        "grace" to "qris",
        "kiuris" to "qris",
        "utang" to "bon",
        "ngutang" to "bon",
        // Tutup kasir / Laporan / Printer
        "tutup toko" to "tutup kasir",
        "tutup buku" to "tutup kasir",
        "delok omzet" to "lihat omzet",
        "ndelok omzet" to "lihat omzet",
        "tingali omzet" to "lihat omzet",
        "cek omset" to "lihat omzet",
        "omset" to "omzet",
        "nyitak struk" to "cetak struk",
        "nyetak struk" to "cetak struk",
        "print struk" to "cetak struk",
        // Hapus / Kurangi
        "busak" to "hapus",
        "apus" to "hapus",
        "hapuskeun" to "hapus",
        "hapuske" to "hapus",
        "kurangke" to "kurangi",
        "kurangkeun" to "kurangi",
        "kurangin" to "kurangi",
        "korang" to "kurangi",
        "sudanen" to "kurangi",
        // Tambah / Beli
        "tambahke" to "tambah",
        "tambahkeun" to "tambah",
        "tambahin" to "tambah",
        "lebokke" to "tambah",
        "lebetkeun" to "tambah",
        "asupkeun" to "tambah",
        "masukin" to "tambah",
        "tuku" to "beli",
        "mundhut" to "beli",
        "meser" to "beli",
        "meuli" to "beli",
        "melle" to "beli",
        "bali" to "beli"
    )

    private val unitKeywords = listOf(
        "kilogram", "kilo", "kg", "gram", "gr", "ons", "liter", "ltr", "ml",
        "pcs", "buah", "biji", "bungkus", "bks", "pak", "pack", "dus", "kardus",
        "box", "botol", "btl", "gelas", "porsi", "ekor", "ikat", "lembar", "meter", "lusin", "sak", "karung"
    )

    private val multiItemSplitRegex = Regex("\\s+(dan|sama|karo|lan|sareng|jeung|ban|plus|terus|lalu)\\s+")

    /**
     * Evaluasi banyak kandidat transkripsi (N-best hypotheses) dari SpeechRecognizer / AI STT.
     * Memilih kandidat yang paling akurat cocok dengan perintah POS atau katalog produk.
     */
    fun parseHypotheses(
        hypotheses: List<String>,
        products: List<ProductEntity>,
        langCode: String = "id"
    ): AskosPosAction {
        val validCandidates = hypotheses.map { it.trim() }.filter { it.isNotBlank() }
        if (validCandidates.isEmpty()) {
            return AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
        }

        var bestAction: AskosPosAction? = null
        var bestPriority = -1

        for (candidate in validCandidates) {
            val action = parseSingleCommand(candidate, products, langCode)
            val priority = when (action) {
                is AskosPosAction.OpenNewCart -> 100
                is AskosPosAction.OpenCheckout -> 95
                is AskosPosAction.NavigateMenu -> 90
                is AskosPosAction.AddMultipleItemsToCart -> 88
                is AskosPosAction.AddItemToCart -> 85
                is AskosPosAction.RemoveItemFromCart -> 82
                is AskosPosAction.OpenCart -> 80
                is AskosPosAction.NotUnderstood -> 0
            }
            if (priority > bestPriority) {
                bestPriority = priority
                bestAction = action
            }
            if (priority >= 85) break // Sudah sangat yakin
        }

        return bestAction ?: AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
    }

    /** Wrapper kompatibilitas untuk input 1 string */
    fun parseCommand(
        rawTranscript: String,
        products: List<ProductEntity>,
        langCode: String = "id"
    ): AskosPosAction {
        return parseHypotheses(listOf(rawTranscript), products, langCode)
    }

    private fun parseSingleCommand(
        rawTranscript: String,
        products: List<ProductEntity>,
        langCode: String
    ): AskosPosAction {
        val cleaned = normalizeText(rawTranscript)
        if (cleaned.isBlank()) {
            return AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
        }

        // 1. Perintah Keranjang Baru
        if (cleaned.contains("keranjang baru") ||
            cleaned.contains("pesanan baru") ||
            cleaned.contains("transaksi baru") ||
            cleaned.contains("pembeli baru") ||
            cleaned.contains("mulai jualan")
        ) {
            return AskosPosAction.OpenNewCart(localizedReply(langCode, "new_cart"))
        }

        // 2. Perintah Buka Keranjang
        if (cleaned == "keranjang" || cleaned.contains("buka keranjang") || cleaned.contains("lihat keranjang")) {
            return AskosPosAction.OpenCart(localizedReply(langCode, "open_cart"))
        }

        // 3. Perintah Bayar / Checkout
        if (cleaned.startsWith("bayar") || cleaned.contains("checkout") || cleaned.contains("selesai pesan") || cleaned.contains("totalnya")) {
            val method = when {
                cleaned.contains("qris") -> "QRIS"
                cleaned.contains("transfer") || cleaned.contains("bank") -> "Bank Transfer"
                cleaned.contains("bon") || cleaned.contains("hutang") -> "BON"
                cleaned.contains("tunai") || cleaned.contains("cash") || cleaned.contains("uang") -> "CASH"
                else -> null
            }
            val cashAmount = extractMoneyAmount(cleaned)
            val reply = when {
                method != null && cashAmount != null -> "Siap, bayar $method sebesar Rp $cashAmount."
                method != null -> "Siap, saya buka pembayaran $method."
                else -> localizedReply(langCode, "checkout")
            }
            return AskosPosAction.OpenCheckout(method, cashAmount, reply)
        }

        // 4. Navigasi Lengkap Seluruh Menu ZoKas (Kasir, Produk, Laporan, Dapur, & Sub-menu Pengaturan)
        when {
            // Sub-menu Pengaturan (Deep-Link)
            cleaned.contains("printer") || cleaned.contains("thermal") || cleaned.contains("bluetooth") || cleaned.contains("cetak struk") ->
                return AskosPosAction.NavigateMenu("SETTINGS_PRINTER", "Siap, saya langsung buka pengaturan Thermal Printer.")
            cleaned.contains("hak akses") || cleaned.contains("manajemen akun") || cleaned.contains("tambah kasir") || cleaned.contains("akun kasir") || cleaned.contains("karyawan") || cleaned.contains("pegawai") ->
                return AskosPosAction.NavigateMenu("SETTINGS_USERS", "Siap, saya arahkan ke Manajemen Akun dan Hak Akses Kasir.")
            cleaned.contains("profil toko") || cleaned.contains("nama toko") || cleaned.contains("alamat toko") || cleaned.contains("logo toko") || cleaned.contains("footer struk") ->
                return AskosPosAction.NavigateMenu("SETTINGS_STORE", "Siap, saya buka pengaturan Profil Toko.")
            cleaned.contains("pajak") || cleaned.contains("ppn") || cleaned.contains("service charge") || cleaned.contains("pembulatan") ->
                return AskosPosAction.NavigateMenu("SETTINGS_TAX", "Baik, saya buka pengaturan Pajak dan Service Charge.")
            cleaned.contains("atur qris") || cleaned.contains("pengaturan qris") || cleaned.contains("rekening") || cleaned.contains("metode bayar") || cleaned.contains("metode pembayaran") ->
                return AskosPosAction.NavigateMenu("SETTINGS_PAYMENT", "Siap, saya buka pengaturan Metode Pembayaran dan QRIS.")
            cleaned.contains("backup") || cleaned.contains("cadangkan") || cleaned.contains("restore") || cleaned.contains("pulihkan") || cleaned.contains("google drive") ->
                return AskosPosAction.NavigateMenu("SETTINGS_BACKUP", "Baik, saya buka menu Backup dan Restore Data.")
            cleaned.contains("mode tampilan") || cleaned.contains("atur fitur") || cleaned.contains("modul") || cleaned.contains("nota kontan") ->
                return AskosPosAction.NavigateMenu("SETTINGS_FEATURES", "Siap, saya buka pengaturan Fitur dan Modul ZoKas.")
            cleaned.contains("tema") || cleaned.contains("dark mode") || cleaned.contains("mode gelap") || cleaned.contains("mode terang") || cleaned.contains("ganti bahasa") ->
                return AskosPosAction.NavigateMenu("SETTINGS_THEME", "Baik, saya buka pengaturan Tampilan, Tema, dan Bahasa.")
            cleaned.contains("pengaturan") || cleaned.contains("setting") || cleaned.contains("setelan") ->
                return AskosPosAction.NavigateMenu("TAB_SETTINGS", "Siap, saya buka halaman Pengaturan.")

            // Aksi Cepat Kasir
            cleaned.contains("tutup kasir") || cleaned.contains("tutup shift") ->
                return AskosPosAction.NavigateMenu("CLOSE_SHIFT", "Baik, saya buka menu Tutup Kasir.")
            cleaned.contains("target shift") || cleaned.contains("target omzet") ->
                return AskosPosAction.NavigateMenu("TARGET_SHIFT", "Siap, saya buka Target Sebelum Tutup Kasir.")
            cleaned.contains("buka laci") || cleaned.contains("laci kasir") ->
                return AskosPosAction.NavigateMenu("DRAWER", "Baik, saya buka konfirmasi Laci Kasir.")
            cleaned.contains("kas masuk") || cleaned.contains("kas keluar") || cleaned.contains("arus kas") ->
                return AskosPosAction.NavigateMenu("CASHFLOW", "Siap, saya buka menu Kas Masuk dan Keluar.")
            cleaned.contains("pesanan parkir") || cleaned.contains("parkir pesanan") || cleaned.contains("hold order") ->
                return AskosPosAction.NavigateMenu("HOLD", "Baik, saya buka daftar Pesanan Parkir.")
            cleaned.contains("gabung meja") ->
                return AskosPosAction.NavigateMenu("MERGE", "Siap, saya buka menu Gabung Meja.")
            cleaned.contains("layar pelanggan") || cleaned.contains("cfd") ->
                return AskosPosAction.NavigateMenu("OPEN_CFD", "Baik, saya buka pengaturan Layar Pelanggan.")
            cleaned.contains("riwayat nota") || cleaned.contains("nota tercetak") ->
                return AskosPosAction.NavigateMenu("RECEIPT_HISTORY", "Siap, saya buka Riwayat Nota Tercetak.")
            cleaned.contains("katalog") || cleaned.contains("daftar barang") || cleaned.contains("halaman kasir") ->
                return AskosPosAction.NavigateMenu("TAB_POS_CATALOG", "Siap, saya tampilkan katalog produk kasir.")

            // Tab Utama Lainnya
            cleaned.contains("omzet") || cleaned.contains("laporan") || cleaned.contains("riwayat transaksi") || cleaned.contains("laba") ->
                return AskosPosAction.NavigateMenu("TAB_REPORTS", "Siap, saya buka halaman Laporan.")
            cleaned.contains("barcode") || cleaned.contains("kelola produk") || cleaned.contains("tab produk") || cleaned.contains("stok barang") ->
                return AskosPosAction.NavigateMenu("TAB_PRODUCTS", "Baik, saya buka halaman Manajemen Produk.")
            cleaned.contains("dapur") || cleaned.contains("kitchen") ->
                return AskosPosAction.NavigateMenu("TAB_KITCHEN", "Siap, saya buka Layar Dapur.")
            cleaned.contains("panduan") || cleaned.contains("tutorial") || cleaned.contains("bantuan") ->
                return AskosPosAction.NavigateMenu("OPEN_TUTORIAL", "Baik, saya buka Pusat Panduan dan Tutorial ZoKas.")
        }

        // 5. Cek apakah perintah hapus/kurangi
        val isRemove = cleaned.startsWith("hapus") || cleaned.startsWith("kurangi") || cleaned.startsWith("batal")

        // 6. Cek Multi-Item sekaligus (cth: "Ayam 5,5 Kg dan gula 2 kilo")
        if (!isRemove && multiItemSplitRegex.containsMatchIn(cleaned)) {
            val segments = cleaned.split(multiItemSplitRegex).map { it.trim() }.filter { it.isNotBlank() }
            if (segments.size >= 2) {
                val parsedItems = mutableListOf<AskosParsedCartItem>()
                for (seg in segments) {
                    val (q, u, query) = extractQuantityUnitAndName(seg)
                    val matched = findBestProductMatch(query, products)
                    if (matched != null) {
                        parsedItems.add(AskosParsedCartItem(matched, q, u))
                    }
                }
                if (parsedItems.size >= 2) {
                    val summary = parsedItems.joinToString(", ") { item ->
                        val qs = formatQty(item.quantity)
                        val ut = if (item.unitLabel.isNotBlank()) " ${item.unitLabel}" else ""
                        "${item.product.name} $qs$ut"
                    }
                    return AskosPosAction.AddMultipleItemsToCart(
                        items = parsedItems,
                        spokenReply = "Siap, $summary ditambahkan ke keranjang."
                    )
                }
            }
        }

        // 7. Parsing Single Item + Qty desimal
        val (qty, unit, itemQuery) = extractQuantityUnitAndName(cleaned)
        val matchedProduct = findBestProductMatch(itemQuery, products)

        if (matchedProduct != null) {
            val qtyStr = formatQty(qty)
            val unitText = if (unit.isNotBlank()) " $unit" else ""

            return if (isRemove) {
                AskosPosAction.RemoveItemFromCart(
                    product = matchedProduct,
                    quantity = qty,
                    spokenReply = "Oke, ${matchedProduct.name} dikurangi $qtyStr$unitText."
                )
            } else {
                AskosPosAction.AddItemToCart(
                    product = matchedProduct,
                    quantity = qty,
                    unitLabel = unit,
                    spokenReply = "Siap, ${matchedProduct.name} $qtyStr$unitText ditambahkan ke keranjang."
                )
            }
        }

        return AskosPosAction.NotUnderstood("Maaf, produk '$itemQuery' belum ketemu di daftar barang. Coba sebutkan lagi ya.")
    }

    private fun formatQty(qty: Double): String {
        return if (qty % 1.0 == 0.0) {
            qty.toInt().toString()
        } else {
            String.format(Locale("id", "ID"), "%.2f", qty).trimEnd('0').trimEnd(',')
        }
    }

    private fun localizedReply(langCode: String, key: String): String {
        return when (key) {
            "new_cart" -> when (langCode) {
                "jv" -> "Siap! Kranjang anyar wis dibukak. Mangga sebutna pesenane."
                "su" -> "Siap! Karanjang anyar tos dibuka. Mangga sebutkeun pesenanana."
                "mad" -> "Siap! Kranjang anyar la ebukkak. Mangga sebut pesenanna."
                "en" -> "Ready! New cart opened. Please say the items."
                else -> "Siap! Keranjang baru sudah dibuka. Silakan sebutkan pesanannya."
            }
            "open_cart" -> when (langCode) {
                "jv" -> "Nggih, iki kranjang belanjane."
                "su" -> "Mangga, ieu karanjang balanjana."
                "en" -> "Here is the current shopping cart."
                else -> "Baik, ini keranjang belanja saat ini."
            }
            "checkout" -> when (langCode) {
                "jv" -> "Siap, tak bukakake halaman pembayaran saiki."
                "su" -> "Siap, abdi buka halaman pamayaran ayeuna."
                "en" -> "Opening payment screen now."
                else -> "Baik, saya buka halaman pembayaran sekarang."
            }
            else -> when (langCode) {
                "jv" -> "Ngapunten, swarane kurang cetha. Coba baleni maneh ya."
                "su" -> "Hapunten, sorana kirang jelas. Cobi balikan deui nya."
                "mad" -> "Saporana, sowarana korang jellas. Coba ulangi pole."
                "en" -> "Sorry, I did not catch that clearly. Please try again."
                else -> "Maaf, suara kurang jelas. Coba ulangi lagi ya."
            }
        }
    }

    private fun normalizeText(raw: String): String {
        var text = raw.lowercase(Locale("id", "ID")).trim()
        // Hapus wake-word sapaan
        text = text.replace(Regex("^(hei |hai |halo |eh |woy |mas |mbak )?(askos|as kos|askoz|ascos|zokas|kasir)[,\\s]*"), "")
        // Normalisasi frasa bahasa daerah
        for ((regional, standard) in regionalPhraseMap) {
            if (text.contains(regional)) {
                text = text.replace(Regex("\\b${Regex.escape(regional)}\\b"), standard)
            }
        }
        // Normalisasi desimal: "5 koma 5", "5 titik 5", "5,5", "2 setengah", "2 separo"
        text = text.replace(Regex("(\\d+)\\s*(koma|titik|point)\\s*(\\d+)"), "$1.$3")
        text = text.replace(Regex("(\\d+),(\\d+)"), "$1.$2")
        text = text.replace(Regex("(\\d+)\\s+(setengah|separo|separuh|satengah|satengnga)"), "$1.5")
        text = text.replace(Regex("(\\d+)\\s+(seperempat|seprapat|saparapat)"), "$1.25")
        // Konversi kata angka bahasa Indonesia & daerah -> digit
        val tokens = text.split(Regex("\\s+")).map { token ->
            numberWords[token] ?: token
        }
        return tokens.joinToString(" ").trim()
    }

    private fun extractQuantityUnitAndName(cleaned: String): Triple<Double, String, String> {
        var work = cleaned
            .replace(Regex("^(tambah|tambahkan|pesan|beli|masukkan|masuk|ambil|hapus|kurangi|batal|mau|minta|tolong)\\s+"), "")
            .trim()

        val regex = Regex("(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]*)")
        val match = regex.find(work)

        var qty = 1.0
        var unit = ""
        if (match != null) {
            qty = match.groupValues[1].toDoubleOrNull() ?: 1.0
            val possibleUnit = match.groupValues[2].lowercase(Locale.ROOT)
            if (possibleUnit in unitKeywords) {
                unit = possibleUnit
                work = work.removeRange(match.range).trim()
            } else {
                val numRange = match.groups[1]!!.range
                work = work.removeRange(numRange).trim()
            }
        }

        // Hapus kata pengisi ringan yang sering ikut terucap
        work = work
            .replace(Regex("\\b(nya|dong|ya|aja|saja|nih|tuh|tolong|yang)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return Triple(qty, unit, work)
    }

    private fun extractMoneyAmount(cleaned: String): Long? {
        val jutaMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*juta").find(cleaned)
        if (jutaMatch != null) {
            return ((jutaMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()
        }
        val ribuMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*(ribu|rb|ewu)").find(cleaned)
        if (ribuMatch != null) {
            return ((ribuMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000).toLong()
        }
        val rawNum = Regex("\\b(\\d{4,7})\\b").find(cleaned)
        return rawNum?.groupValues?.get(1)?.toLongOrNull()
    }

    /**
     * Pencocokan produk cerdas 4 lapis:
     * 1. Exact / StartsWith / Contains
     * 2. Token overlap
     * 3. Normalisasi Fonetik Indonesia/Daerah (cth: "ayem"->"ayam", "gulo"->"gula", "kopi"->"koppi")
     * 4. Fuzzy Levenshtein Similarity (>= 0.72)
     */
    private fun findBestProductMatch(query: String, products: List<ProductEntity>): ProductEntity? {
        if (query.isBlank() || products.isEmpty()) return null
        val q = query.lowercase(Locale("id", "ID")).trim()

        // Lapis 1: Exact / Prefix / Substring
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")) == q }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).startsWith(q) }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).contains(q) }?.let { return it }

        // Lapis 2-4: Skor gabungan Token + Fonetik + Levenshtein
        val qWords = q.split(" ").filter { it.length >= 2 }
        if (qWords.isEmpty()) return null
        val qPhonetic = toIndonesianPhonetic(q)

        var bestProd: ProductEntity? = null
        var bestScore = 0.0

        for (prod in products) {
            val pName = prod.name.lowercase(Locale("id", "ID")).trim()
            val pWords = pName.split(Regex("[\\s/\\-]+")).filter { it.length >= 2 }

            var score = 0.0
            for (qw in qWords) {
                val qwPh = toIndonesianPhonetic(qw)
                var bestWordSim = 0.0
                for (pw in pWords) {
                    val pwPh = toIndonesianPhonetic(pw)
                    val sim = when {
                        pw == qw -> 1.0
                        pwPh == qwPh && qwPh.length >= 2 -> 0.95
                        pw.contains(qw) || qw.contains(pw) -> 0.88
                        else -> max(
                            normalizedSimilarity(qw, pw),
                            normalizedSimilarity(qwPh, pwPh)
                        )
                    }
                    if (sim > bestWordSim) bestWordSim = sim
                }
                score += bestWordSim
            }
            val avgTokenScore = score / qWords.size.toDouble()
            val fullPhraseSim = normalizedSimilarity(qPhonetic, toIndonesianPhonetic(pName))
            val combined = max(avgTokenScore, fullPhraseSim)

            if (combined > bestScore) {
                bestScore = combined
                bestProd = prod
            }
        }

        return if (bestScore >= 0.72) bestProd else null
    }

    /** Normalisasi bunyi khas logat Indonesia & daerah (Jawa/Sunda/Madura/Melayu) */
    private fun toIndonesianPhonetic(input: String): String {
        var s = input.lowercase(Locale("id", "ID")).replace(Regex("[^a-z0-9\\s]"), "")
        s = s.replace("kh", "h")
            .replace("sy", "s")
            .replace("ny", "n")
            .replace("ng", "n")
            .replace("v", "p")
            .replace("f", "p")
            .replace("z", "s")
            .replace("q", "k")
            .replace("c", "s")
            .replace("ai", "e")
            .replace("au", "o")
            .replace("o", "a") // logat Jawa/Madura: gulo/gula, limo/lima
            .replace("e", "a") // ayem/ayam, paser/pasir
        // Hapus huruf ganda berurutan (cth: "koppi" -> "kopi")
        val sb = StringBuilder()
        var prev = '\u0000'
        for (ch in s) {
            if (ch != prev) {
                sb.append(ch)
                prev = ch
            }
        }
        return sb.toString().trim()
    }

    private fun normalizedSimilarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(a, b)
        return (1.0 - dist.toDouble() / maxLen.toDouble()).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val dp = IntArray(n + 1) { it }
        for (i in 1..m) {
            var prevDiag = dp[0]
            dp[0] = i
            for (j in 1..n) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prevDiag + cost)
                prevDiag = temp
            }
        }
        return dp[n]
    }
}
