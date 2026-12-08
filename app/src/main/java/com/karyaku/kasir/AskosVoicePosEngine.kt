package com.karyaku.kasir

import com.karyaku.kasir.data.local.BestSellerData
import com.karyaku.kasir.data.local.CustomerEntity
import com.karyaku.kasir.data.local.ExpenseEntity
import com.karyaku.kasir.data.local.ProductEntity
import com.karyaku.kasir.data.local.TransactionEntity
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class AskosParsedCartItem(
    val product: ProductEntity,
    val quantity: Double,
    val unitLabel: String,
    val variation: String = ""
)

/**
 * Snapshot data toko real-time agar AsKos dapat menjawab pertanyaan omzet, laba,
 * stok menipis, barang terlaris, piutang/bon, cek harga, pelanggan, & keranjang secara 100% offline.
 */
data class AskosRequestedItem(
    val productId: Long,
    val productName: String,
    val variation: String = "",
    val requestedQty: Double
)

data class AskosStoreContext(
    val products: List<ProductEntity>,
    val transactions: List<TransactionEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val bestSellers: List<BestSellerData> = emptyList(),
    val cart: List<CartItem> = emptyList(),
    val currentBranchId: Long = 1L,
    val canViewReports: Boolean = true,
    val activeDiscount: Long = 0L,
    val activeVoucherDiscount: Long = 0L,
    val activeVoucherCode: String = "",
    val sessionRequestedItems: List<AskosRequestedItem> = emptyList()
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
        val spokenReply: String,
        val variation: String = ""
    ) : AskosPosAction()

    data class AddMultipleItemsToCart(
        val items: List<AskosParsedCartItem>,
        val spokenReply: String
    ) : AskosPosAction()

    data class RemoveItemFromCart(
        val product: ProductEntity,
        val quantity: Double,
        val spokenReply: String,
        val variation: String = ""
    ) : AskosPosAction()

    data class SetDiscount(
        val amount: Long,
        val isPercent: Boolean,
        val spokenReply: String
    ) : AskosPosAction()

    data class SelectCustomer(
        val customer: CustomerEntity,
        val spokenReply: String
    ) : AskosPosAction()

    data class HoldCurrentOrder(val spokenReply: String) : AskosPosAction()

    data class SetOrderTypeOrTable(
        val orderType: String? = null,
        val tableName: String? = null,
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

    /** "Buat produk baru" / "Tambah produk baru" -> Buka form Tambah Produk & mulai panduan suara */
    data class StartCreateProduct(val spokenReply: String) : AskosPosAction()

    /** Jawaban informatif (omzet, laba, stok menipis, cek harga, panduan ZoKas) */
    data class SpeakOnlyInfo(val spokenReply: String) : AskosPosAction()

    data class NotUnderstood(val spokenReply: String) : AskosPosAction()
}

/**
 * Mesin NLP + AI Fonetik Lokal + Business Intelligence Offline untuk AsKos (Max Intelligence)
 * Mendukung: Indonesia, Jawa, Sunda, Madura, Melayu, Minang, Betawi, Banjar, Bali, Inggris.
 */
object AskosVoicePosEngine {

    private val numberWords = mapOf(
        "setengah" to "0.5", "separuh" to "0.5", "separo" to "0.5", "satengah" to "0.5", "satengnga" to "0.5", "half" to "0.5",
        "seperempat" to "0.25", "seprapat" to "0.25", "saparapat" to "0.25", "quarter" to "0.25",
        "tiga perempat" to "0.75",
        "satu" to "1", "siji" to "1", "setunggal" to "1", "hiji" to "1", "settong" to "1",
        "ciek" to "1", "besik" to "1", "se" to "1", "sak" to "1", "sa" to "1", "one" to "1",
        "dua" to "2", "loro" to "2", "kalih" to "2", "duwa" to "2", "duo" to "2", "two" to "2",
        "tiga" to "3", "telu" to "3", "tilu" to "3", "tello" to "3", "tigo" to "3", "three" to "3",
        "empat" to "4", "papat" to "4", "sekawan" to "4", "opat" to "4", "empa" to "4", "ampek" to "4", "pat" to "4", "four" to "4",
        "lima" to "5", "limo" to "5", "gangsal" to "5", "lema" to "5", "five" to "5",
        "enam" to "6", "nem" to "6", "genep" to "6", "ennem" to "6", "anam" to "6", "six" to "6",
        "tujuh" to "7", "pitu" to "7", "peto" to "7", "tujuah" to "7", "seven" to "7",
        "delapan" to "8", "wolu" to "8", "dalapan" to "8", "ballu" to "8", "salapan" to "8", "eight" to "8",
        "sembilan" to "9", "sanga" to "9", "songo" to "9", "nine" to "9",
        "sepuluh" to "10", "sedasa" to "10", "sapuluh" to "10", "sapolo" to "10", "sapuluah" to "10", "ten" to "10",
        "sebelas" to "11", "sewelas" to "11", "sabelas" to "11",
        "duabelas" to "12", "rolas" to "12", "selusin" to "12", "lusin" to "12",
        "limabelas" to "15", "limolas" to "15",
        "duapuluh" to "20", "rongpuluh" to "20"
    )

    private val regionalPhraseMap = listOf(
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
        "kosongkan keranjang" to "keranjang baru",
        "hapus semua keranjang" to "keranjang baru",
        "reset keranjang" to "keranjang baru",
        "bukak kranjang" to "buka keranjang",
        "buka kranjang" to "buka keranjang",
        "delok kranjang" to "buka keranjang",
        "tingali karanjang" to "buka keranjang",
        "liat keranjang" to "buka keranjang",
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
        "tutup toko" to "tutup kasir",
        "tutup buku" to "tutup kasir",
        "delok omzet" to "lihat omzet",
        "ndelok omzet" to "lihat omzet",
        "tingali omzet" to "lihat omzet",
        "cek omset" to "berapa omzet",
        "omset" to "omzet",
        "piro" to "berapa",
        "pira" to "berapa",
        "sabaraha" to "berapa",
        "barampa" to "berapa",
        "regone" to "harga",
        "regane" to "harga",
        "pangaos" to "harga",
        "argana" to "harga",
        "nyitak struk" to "cetak struk",
        "nyetak struk" to "cetak struk",
        "print struk" to "cetak struk",
        "busak" to "hapus",
        "apus" to "hapus",
        "hapuskeun" to "hapus",
        "hapuske" to "hapus",
        "kurangke" to "kurangi",
        "kurangkeun" to "kurangi",
        "kurangin" to "kurangi",
        "korang" to "kurangi",
        "sudanen" to "kurangi",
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
        "bali" to "beli",
        "potongan" to "diskon",
        "bungkus" to "take away",
        "bawa pulang" to "take away",
        "makan di sini" to "dine in",
        "makan di tempat" to "dine in",
        "antar" to "delivery"
    )

    private val unitKeywords = listOf(
        "kilogram", "kilo", "kg", "gram", "gr", "ons", "liter", "ltr", "ml",
        "pcs", "buah", "biji", "bungkus", "bks", "pak", "pack", "dus", "kardus",
        "box", "botol", "btl", "gelas", "porsi", "ekor", "ikat", "lembar", "meter", "lusin", "sak", "karung"
    )

    private val multiItemSplitRegex = Regex("\\s+(dan|sama|karo|lan|sareng|jeung|ban|plus|terus|lalu)\\s+")

    fun parseHypotheses(
        hypotheses: List<String>,
        storeContext: AskosStoreContext,
        langCode: String = "id"
    ): AskosPosAction {
        val validCandidates = hypotheses.map { it.trim() }.filter { it.isNotBlank() }
        if (validCandidates.isEmpty()) {
            return AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
        }

        var bestAction: AskosPosAction? = null
        var bestPriority = -1

        for (candidate in validCandidates) {
            val action = parseSingleCommand(candidate, storeContext, langCode)
            val priority = when (action) {
                is AskosPosAction.OpenNewCart -> 100
                is AskosPosAction.StartCreateProduct -> 99
                is AskosPosAction.OpenCheckout -> 96
                is AskosPosAction.SpeakOnlyInfo -> 94
                is AskosPosAction.SetDiscount -> 93
                is AskosPosAction.SelectCustomer -> 92
                is AskosPosAction.HoldCurrentOrder -> 91
                is AskosPosAction.SetOrderTypeOrTable -> 91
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
            if (priority >= 88) break
        }

        return bestAction ?: AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
    }

    /** Wrapper kompatibilitas lama */
    fun parseHypotheses(
        hypotheses: List<String>,
        products: List<ProductEntity>,
        langCode: String = "id"
    ): AskosPosAction {
        return parseHypotheses(hypotheses, AskosStoreContext(products = products), langCode)
    }

    fun parseCommand(
        rawTranscript: String,
        products: List<ProductEntity>,
        langCode: String = "id"
    ): AskosPosAction {
        return parseHypotheses(listOf(rawTranscript), AskosStoreContext(products = products), langCode)
    }

    private fun parseSingleCommand(
        rawTranscript: String,
        ctx: AskosStoreContext,
        langCode: String
    ): AskosPosAction {
        val cleaned = normalizeText(rawTranscript)
        if (cleaned.isBlank()) {
            val rawLow = rawTranscript.lowercase(Locale("id", "ID")).trim()
            if (rawLow.contains("askos") || rawLow.contains("as kos") || rawLow.contains("halo") || rawLow.contains("hai") || rawLow.contains("hei")) {
                return AskosPosAction.SpeakOnlyInfo(buildTimeGreeting(langCode))
            }
            return AskosPosAction.NotUnderstood(localizedReply(langCode, "unclear"))
        }

        val products = ctx.products

        // 0. Salam & Sapaan Prioritas (agar selalu dijawab ramah dan tidak salah tangkap jadi produk)
        handleGreetingPriority(cleaned, langCode)?.let { return it }

        // 0b. Pertanyaan Kemampuan & Bantuan Cara Pakai ZoKas (Knowledge Base Offline)
        handleKnowledgeBaseQuery(cleaned)?.let { return it }

        // 1. Business Intelligence Real-Time (Omzet, Laba, Terlaris, Stok Menipis, Expired, Bon, Cek Harga/Stok, Total Keranjang)
        handleBusinessIntelligenceQuery(cleaned, ctx)?.let { return it }

        // 1b. Perintah Buat / Tambah Produk Baru Otomatis
        if (cleaned.contains("buat produk") ||
            cleaned.contains("bikin produk") ||
            cleaned.contains("tambah produk") ||
            cleaned.contains("produk baru") ||
            cleaned.contains("tambah barang baru") ||
            cleaned.contains("buat barang baru") ||
            cleaned.contains("bikin barang baru") ||
            cleaned.contains("gawe produk") ||
            cleaned.contains("damel produk")
        ) {
            return AskosPosAction.StartCreateProduct(
                "Siap! Saya buka menu Tambah Produk sekarang. Apa nama produk barunya?"
            )
        }

        // 2. Perintah Keranjang Baru / Reset
        if (cleaned.contains("keranjang baru") ||
            cleaned.contains("pesanan baru") ||
            cleaned.contains("transaksi baru") ||
            cleaned.contains("pembeli baru") ||
            cleaned.contains("mulai jualan")
        ) {
            return AskosPosAction.OpenNewCart(localizedReply(langCode, "new_cart"))
        }

        // 3. Parkir / Tahan Pesanan Saat Ini
        if (cleaned == "parkir" || cleaned.contains("parkir pesanan ini") || cleaned.contains("tahan pesanan") || cleaned.contains("simpan pesanan")) {
            return if (ctx.cart.isEmpty()) {
                AskosPosAction.SpeakOnlyInfo("Keranjang masih kosong, belum ada pesanan yang bisa diparkir.")
            } else {
                AskosPosAction.HoldCurrentOrder("Siap! Pesanan saat ini sudah saya parkir.")
            }
        }

        // 4. Diskon via Suara (cth: "Diskon 5 ribu", "Diskon 10 persen", "Hapus diskon")
        if (cleaned.contains("diskon")) {
            if (cleaned.contains("hapus") || cleaned.contains("nol") || cleaned.contains("batal")) {
                return AskosPosAction.SetDiscount(0L, false, "Baik, diskon sudah saya hapus menjadi nol.")
            }
            val pctMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*(persen|%)").find(cleaned)
            if (pctMatch != null) {
                val pct = pctMatch.groupValues[1].toDoubleOrNull()?.toLong() ?: 0L
                if (pct in 1..100) {
                    return AskosPosAction.SetDiscount(pct, true, "Siap, diskon $pct persen diterapkan ke keranjang.")
                }
            }
            val amt = extractMoneyAmount(cleaned)
            if (amt != null && amt > 0L) {
                return AskosPosAction.SetDiscount(amt, false, "Siap, diskon ${formatRupiahSpoken(amt)} diterapkan.")
            }
        }

        // 5. Pilih Pelanggan via Suara (cth: "Pelanggan Budi", "Atas nama Siti")
        if (cleaned.startsWith("pelanggan ") || cleaned.startsWith("atas nama ") || cleaned.startsWith("member ")) {
            val nameQuery = cleaned
                .replace(Regex("^(pelanggan|atas nama|member)\\s+"), "")
                .trim()
            val matchedCustomer = findBestCustomerMatch(nameQuery, ctx.customers)
            return if (matchedCustomer != null) {
                AskosPosAction.SelectCustomer(matchedCustomer, "Siap, pelanggan ${matchedCustomer.name} sudah dipilih.")
            } else {
                AskosPosAction.SpeakOnlyInfo("Maaf, pelanggan '$nameQuery' belum terdaftar di data pelanggan.")
            }
        }

        // 6. Tipe Pesanan & Nomor Meja via Suara
        if (cleaned.contains("take away") || cleaned.contains("dine in") || cleaned.contains("delivery") || cleaned.startsWith("meja ")) {
            val orderType = when {
                cleaned.contains("take away") -> "Take-Away"
                cleaned.contains("delivery") -> "Delivery"
                cleaned.contains("dine in") -> "Dine-In"
                else -> null
            }
            val tableMatch = Regex("meja\\s+(\\w+)").find(cleaned)
            val tableName = tableMatch?.let { "Meja ${it.groupValues[1].uppercase(Locale.ROOT)}" }
            if (orderType != null || tableName != null) {
                val reply = buildString {
                    append("Siap")
                    if (orderType != null) append(", tipe pesanan diubah ke $orderType")
                    if (tableName != null) append(", $tableName dipilih")
                    append(".")
                }
                return AskosPosAction.SetOrderTypeOrTable(orderType, tableName, reply)
            }
        }

        // 7. Perintah Buka Keranjang (Dinamis: "ayo ke keranjang", "bawa aku ke keranjang", "masuk keranjang", dll.)
        val intentCore = stripDynamicFillers(cleaned)
        if (intentCore == "keranjang" ||
            cleaned.contains("buka keranjang") ||
            cleaned.contains("lihat keranjang") ||
            (hasNavigationVerb(cleaned) && cleaned.contains("keranjang") && !cleaned.contains("baru"))
        ) {
            return AskosPosAction.OpenCart(localizedReply(langCode, "open_cart"))
        }

        // 7b. Dynamic Intent Scoring untuk navigasi/aksi dengan kalimat santai/bebas
        resolveDynamicNavigationIntent(cleaned, intentCore, langCode)?.let { return it }

        // 8. Perintah Bayar / Checkout
        if (cleaned.startsWith("bayar") || cleaned.contains("checkout") || cleaned.contains("selesai pesan")) {
            val method = when {
                cleaned.contains("qris") -> "QRIS"
                cleaned.contains("transfer") || cleaned.contains("bank") -> "Bank Transfer"
                cleaned.contains("bon") || cleaned.contains("hutang") -> "BON"
                cleaned.contains("tunai") || cleaned.contains("cash") || cleaned.contains("uang") -> "CASH"
                else -> null
            }
            val cashAmount = extractMoneyAmount(cleaned)
            val promoReminder = if (ctx.cart.isNotEmpty() && ctx.activeDiscount <= 0L && ctx.activeVoucherDiscount <= 0L) {
                " Jangan lupa cek apakah ada diskon atau promo untuk pembeli ini ya."
            } else ""
            val reply = when {
                method != null && cashAmount != null -> "Siap, bayar $method sebesar ${formatRupiahSpoken(cashAmount)}.$promoReminder"
                method != null -> "Siap, saya buka pembayaran $method.$promoReminder"
                else -> "${localizedReply(langCode, "checkout")}$promoReminder"
            }
            return AskosPosAction.OpenCheckout(method, cashAmount, reply)
        }

        // 9. Navigasi Lengkap Seluruh Menu ZoKas (Kasir, Produk, Laporan, Dapur, & Sub-menu Pengaturan)
        when {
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

            cleaned.contains("tutup kasir") || cleaned.contains("tutup shift") ->
                return AskosPosAction.NavigateMenu("CLOSE_SHIFT", "Baik, saya buka menu Tutup Kasir.")
            cleaned.contains("target shift") || cleaned.contains("target omzet") ->
                return AskosPosAction.NavigateMenu("TARGET_SHIFT", "Siap, saya buka Target Sebelum Tutup Kasir.")
            cleaned.contains("buka laci") || cleaned.contains("laci kasir") ->
                return AskosPosAction.NavigateMenu("DRAWER", "Baik, saya buka konfirmasi Laci Kasir.")
            cleaned.contains("kas masuk") || cleaned.contains("kas keluar") || cleaned.contains("arus kas") ->
                return AskosPosAction.NavigateMenu("CASHFLOW", "Siap, saya buka menu Kas Masuk dan Keluar.")
            cleaned.contains("pesanan parkir") || cleaned.contains("hold order") ->
                return AskosPosAction.NavigateMenu("HOLD", "Baik, saya buka daftar Pesanan Parkir.")
            cleaned.contains("gabung meja") ->
                return AskosPosAction.NavigateMenu("MERGE", "Siap, saya buka menu Gabung Meja.")
            cleaned.contains("layar pelanggan") || cleaned.contains("cfd") ->
                return AskosPosAction.NavigateMenu("OPEN_CFD", "Baik, saya buka pengaturan Layar Pelanggan.")
            cleaned.contains("riwayat nota") || cleaned.contains("nota tercetak") ->
                return AskosPosAction.NavigateMenu("RECEIPT_HISTORY", "Siap, saya buka Riwayat Nota Tercetak.")
            cleaned.contains("katalog") || cleaned.contains("daftar barang") || cleaned.contains("halaman kasir") ->
                return AskosPosAction.NavigateMenu("TAB_POS_CATALOG", "Siap, saya tampilkan katalog produk kasir.")

            cleaned.contains("omzet") || cleaned.contains("laporan") || cleaned.contains("riwayat transaksi") || cleaned.contains("laba") ->
                return AskosPosAction.NavigateMenu("TAB_REPORTS", "Siap, saya buka halaman Laporan.")
            cleaned.contains("barcode") || cleaned.contains("kelola produk") || cleaned.contains("tab produk") || cleaned.contains("stok barang") ->
                return AskosPosAction.NavigateMenu("TAB_PRODUCTS", "Baik, saya buka halaman Manajemen Produk.")
            cleaned.contains("dapur") || cleaned.contains("kitchen") ->
                return AskosPosAction.NavigateMenu("TAB_KITCHEN", "Siap, saya buka Layar Dapur.")
            cleaned.contains("panduan") || cleaned.contains("tutorial") || cleaned.contains("bantuan") ->
                return AskosPosAction.NavigateMenu("OPEN_TUTORIAL", "Baik, saya buka Pusat Panduan dan Tutorial ZoKas.")
        }

        // 10. Cek apakah perintah hapus/kurangi
        val isRemove = cleaned.startsWith("hapus") || cleaned.startsWith("kurangi") || cleaned.startsWith("batal")

        // 11. Multi-Item sekaligus (cth: "Ayam 5,5 Kg dan gula 2 kilo")
        if (!isRemove && multiItemSplitRegex.containsMatchIn(cleaned)) {
            val segments = cleaned.split(multiItemSplitRegex).map { it.trim() }.filter { it.isNotBlank() }
            if (segments.size >= 2) {
                val parsedItems = mutableListOf<AskosParsedCartItem>()
                for (seg in segments) {
                    val (q, u, query) = extractQuantityUnitAndName(seg)
                    val matched = findBestProductMatch(query, products)
                    if (matched != null) {
                        val variant = detectVariantForProduct(query, matched)
                        parsedItems.add(AskosParsedCartItem(matched, q, u, variant))
                    }
                }
                if (parsedItems.size >= 2) {
                    val summary = parsedItems.joinToString(", ") { item ->
                        val qs = formatQty(item.quantity)
                        val ut = if (item.unitLabel.isNotBlank()) " ${item.unitLabel}" else ""
                        val vt = if (item.variation.isNotBlank()) " (${item.variation})" else ""
                        "${item.product.name}$vt $qs$ut"
                    }
                    return AskosPosAction.AddMultipleItemsToCart(
                        items = parsedItems,
                        spokenReply = "Siap, $summary ditambahkan ke keranjang."
                    )
                }
            }
        }

        // 12. Single Item + Qty desimal + Deteksi Varian Otomatis
        val (qty, unit, itemQuery) = extractQuantityUnitAndName(cleaned)
        val matchedProduct = findBestProductMatch(itemQuery, products)

        if (matchedProduct != null) {
            val matchedVariant = detectVariantForProduct(itemQuery, matchedProduct)
            val qtyStr = formatQty(qty)
            val unitText = if (unit.isNotBlank()) " $unit" else ""
            val varText = if (matchedVariant.isNotBlank()) " varian $matchedVariant" else ""

            return if (isRemove) {
                AskosPosAction.RemoveItemFromCart(
                    product = matchedProduct,
                    quantity = qty,
                    spokenReply = "Oke, ${matchedProduct.name}$varText dikurangi $qtyStr$unitText.",
                    variation = matchedVariant
                )
            } else {
                AskosPosAction.AddItemToCart(
                    product = matchedProduct,
                    quantity = qty,
                    unitLabel = unit,
                    spokenReply = "Siap, ${matchedProduct.name}$varText $qtyStr$unitText ditambahkan ke keranjang.",
                    variation = matchedVariant
                )
            }
        }

        // 13. Lapisan Basa-basi (Small Talk) — Prioritas di bawah transaksi & produk agar tidak mengganggu jualan
        handleSmallTalkQuery(cleaned, langCode)?.let { return it }

        return AskosPosAction.NotUnderstood("Maaf, saya tidak menemukan perintah ini.")
    }

    /**
     * Mesin Business Intelligence Real-Time Offline
     */
    private fun handleBusinessIntelligenceQuery(cleaned: String, ctx: AskosStoreContext): AskosPosAction? {
        val isQuestion = cleaned.contains("berapa") || cleaned.contains("apa") ||
            cleaned.contains("cek ") || cleaned.contains("info ") || cleaned.contains("ada ") ||
            cleaned.contains("siapa") || cleaned.contains("totalnya") || cleaned.contains("ringkasan")

        // A. Detail Keranjang + Verifikasi Histori Pesanan + Pengingat Diskon/Promo
        val asksCartDetailOrVerify = cleaned.contains("total keranjang") ||
            cleaned.contains("isi keranjang") ||
            cleaned.contains("bacakan keranjang") ||
            cleaned.contains("detail keranjang") ||
            cleaned.contains("cek keranjang") ||
            cleaned.contains("cek pesanan") ||
            cleaned.contains("sudah benar") ||
            cleaned.contains("udah benar") ||
            cleaned.contains("sesuai pesanan") ||
            cleaned.contains("sesuai permintaan") ||
            cleaned.contains("rekap pesanan") ||
            cleaned.contains("ulangi pesanan") ||
            cleaned == "totalnya" ||
            cleaned.contains("berapa total")

        if (asksCartDetailOrVerify) {
            if (ctx.cart.isEmpty()) {
                return AskosPosAction.SpeakOnlyInfo("Keranjang belanja saat ini masih kosong. Belum ada produk yang dimasukkan.")
            }

            val detailParts = ctx.cart.map { item ->
                val isWholesale = item.product.wholesaleMinQty > 0 &&
                    item.quantity >= item.product.wholesaleMinQty &&
                    item.product.wholesalePrice > 0
                val unitPrice = if (isWholesale) item.product.wholesalePrice else item.product.price
                val lineTotal = (unitPrice * item.effectiveQty).toLong()
                val varText = if (item.selectedVariation.isNotBlank()) " varian ${item.selectedVariation}" else ""
                val grosirTag = if (isWholesale) " harga grosir" else ""
                "${item.product.name}$varText ${formatQty(item.effectiveQty)} (${formatRupiahSpoken(lineTotal)}$grosirTag)"
            }
            val subtotalCart = ctx.cart.sumOf { item ->
                val unitPrice = if (item.product.wholesaleMinQty > 0 && item.quantity >= item.product.wholesaleMinQty && item.product.wholesalePrice > 0) {
                    item.product.wholesalePrice
                } else {
                    item.product.price
                }
                (unitPrice * item.effectiveQty).toLong()
            }
            val totalDisc = (ctx.activeDiscount + ctx.activeVoucherDiscount).coerceAtLeast(0L)
            val netTotal = (subtotalCart - totalDisc).coerceAtLeast(0L)

            // Verifikasi kecocokan keranjang dengan histori yang diminta user pada sesi ini
            val verifyNote = if (ctx.sessionRequestedItems.isNotEmpty()) {
                val mismatches = mutableListOf<String>()
                for (req in ctx.sessionRequestedItems) {
                    val actual = ctx.cart.firstOrNull {
                        it.product.id == req.productId &&
                            it.selectedVariation.equals(req.variation, ignoreCase = true)
                    }
                    if (actual == null) {
                        mismatches.add("${req.productName} diminta ${formatQty(req.requestedQty)} tapi belum ada di keranjang")
                    } else if (kotlin.math.abs(actual.effectiveQty - req.requestedQty) > 0.01) {
                        mismatches.add("${req.productName} diminta ${formatQty(req.requestedQty)}, di keranjang ${formatQty(actual.effectiveQty)}")
                    }
                }
                if (mismatches.isEmpty()) {
                    " Semuanya sudah cocok dengan histori pesanan yang diminta."
                } else {
                    " Perlu dicek: ${mismatches.take(3).joinToString("; ")}."
                }
            } else ""

            // Cek peluang promo grosir yang hampir tercapai
            val nearWholesale = ctx.cart.firstOrNull { item ->
                item.product.wholesaleMinQty > 0 &&
                    item.product.wholesalePrice > 0 &&
                    item.quantity < item.product.wholesaleMinQty &&
                    (item.product.wholesaleMinQty - item.quantity) <= 2
            }
            val promoNote = when {
                totalDisc > 0L -> " Diskon aktif sebesar ${formatRupiahSpoken(totalDisc)}."
                nearWholesale != null -> {
                    val kurang = nearWholesale.product.wholesaleMinQty - nearWholesale.quantity
                    " Info promo: tambah $kurang lagi untuk ${nearWholesale.product.name} bisa dapat harga grosir ${formatRupiahSpoken(nearWholesale.product.wholesalePrice)}. Apakah ada diskon atau promo lain?"
                }
                else -> " Belum ada diskon terpasang, apakah ada diskon atau promo untuk pembeli ini?"
            }

            val itemsSummary = detailParts.take(5).joinToString(", ")
            val more = if (detailParts.size > 5) ", dan ${detailParts.size - 5} item lainnya" else ""
            return AskosPosAction.SpeakOnlyInfo(
                "Isi keranjang saat ini ada ${ctx.cart.size} item: $itemsSummary$more. Total ${formatRupiahSpoken(netTotal)}.$verifyNote$promoNote"
            )
        }

        // A2. Cek Promo / Diskon Aktif
        if (cleaned.contains("ada promo") || cleaned.contains("ada diskon") || cleaned.contains("cek promo") || cleaned.contains("promo apa")) {
            val totalDisc = ctx.activeDiscount + ctx.activeVoucherDiscount
            val wholesaleProds = ctx.products.filter { it.wholesaleMinQty > 0 && it.wholesalePrice > 0 }.take(3)
            val reply = buildString {
                if (totalDisc > 0L) {
                    append("Saat ini sudah ada diskon aktif sebesar ${formatRupiahSpoken(totalDisc)}")
                    if (ctx.activeVoucherCode.isNotBlank()) append(" (voucher ${ctx.activeVoucherCode})")
                    append(". ")
                } else {
                    append("Belum ada diskon atau voucher yang dipasang di keranjang. ")
                }
                if (wholesaleProds.isNotEmpty()) {
                    val listText = wholesaleProds.joinToString(", ") {
                        "${it.name} min ${it.wholesaleMinQty} jadi ${formatRupiahSpoken(it.wholesalePrice)}"
                    }
                    append("Produk dengan promo grosir: $listText. ")
                }
                append("Kalau mau pasang diskon, cukup bilang misalnya Diskon 5 ribu atau Diskon 10 persen.")
            }
            return AskosPosAction.SpeakOnlyInfo(reply)
        }

        // B. Cek Harga atau Stok Produk Tertentu (cth: "Harga ayam berapa", "Cek stok gula")
        if (cleaned.contains("harga ") || cleaned.contains("cek harga") || (cleaned.contains("stok ") && isQuestion)) {
            val query = cleaned
                .replace(Regex("\\b(berapa|cek|info|harga|harganya|stok|stoknya|sisa|barang|produk|saat|ini|sekarang)\\b"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (query.isNotBlank()) {
                val prod = findBestProductMatch(query, ctx.products)
                if (prod != null) {
                    val stockInfo = if (prod.isService) "layanan jasa tanpa stok" else "sisa stok ${prod.stock}"
                    return AskosPosAction.SpeakOnlyInfo(
                        "${prod.name} harganya ${formatRupiahSpoken(prod.price)}, dengan $stockInfo."
                    )
                }
            }
        }

        // C. Cek Stok Menipis / Habis
        if (cleaned.contains("stok menipis") || cleaned.contains("stok habis") || cleaned.contains("mau habis") || cleaned.contains("stok sedikit")) {
            val lowStock = ctx.products.filter { !it.isService && it.stock <= 5 }.sortedBy { it.stock }
            return if (lowStock.isEmpty()) {
                AskosPosAction.SpeakOnlyInfo("Aman! Semua stok produk saat ini masih di atas 5.")
            } else {
                val topNames = lowStock.take(4).joinToString(", ") { "${it.name} sisa ${it.stock}" }
                val more = if (lowStock.size > 4) " dan ${lowStock.size - 4} barang lainnya" else ""
                AskosPosAction.SpeakOnlyInfo("Ada ${lowStock.size} barang stok menipis: $topNames$more.")
            }
        }

        // D. Cek Barang Kadaluarsa / Expired
        if (cleaned.contains("kadaluarsa") || cleaned.contains("kedaluwarsa") || cleaned.contains("expired") || cleaned.contains("exp")) {
            val now = System.currentTimeMillis()
            val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
            val expiring = ctx.products.filter { it.expiryDate > 0L && it.expiryDate <= now + sevenDaysMs }
            return if (expiring.isEmpty()) {
                AskosPosAction.SpeakOnlyInfo("Bagus! Tidak ada barang yang mendekati tanggal kadaluarsa dalam 7 hari ke depan.")
            } else {
                val names = expiring.take(4).joinToString(", ") { it.name }
                AskosPosAction.SpeakOnlyInfo("Perhatian! Ada ${expiring.size} produk mendekati atau lewat kadaluarsa: $names.")
            }
        }

        // E. Cek Piutang / Bon Belum Lunas
        if (isQuestion && (cleaned.contains("bon") || cleaned.contains("piutang") || cleaned.contains("belum lunas"))) {
            if (!ctx.canViewReports) {
                return AskosPosAction.SpeakOnlyInfo("Maaf, akses laporan keuangan belum diaktifkan untuk akun ini.")
            }
            val unpaid = ctx.transactions.filter {
                it.branchId == ctx.currentBranchId &&
                    (it.status.equals("UNPAID", ignoreCase = true) || it.paymentMethod.equals("BON", ignoreCase = true))
            }
            return if (unpaid.isEmpty()) {
                AskosPosAction.SpeakOnlyInfo("Mantap! Tidak ada transaksi bon yang belum lunas.")
            } else {
                val totalBon = unpaid.sumOf { it.totalPrice }
                AskosPosAction.SpeakOnlyInfo("Ada ${unpaid.size} transaksi bon belum lunas dengan total ${formatRupiahSpoken(totalBon)}.")
            }
        }

        // F. Cek Produk Terlaris
        if (cleaned.contains("paling laris") || cleaned.contains("terlaris") || cleaned.contains("best seller") || cleaned.contains("paling laku")) {
            if (!ctx.canViewReports) {
                return AskosPosAction.SpeakOnlyInfo("Maaf, akses laporan belum diaktifkan untuk akun ini.")
            }
            return if (ctx.bestSellers.isEmpty()) {
                AskosPosAction.SpeakOnlyInfo("Belum ada data penjualan yang cukup untuk menentukan produk terlaris.")
            } else {
                val top3 = ctx.bestSellers.take(3).mapIndexed { idx: Int, item: BestSellerData ->
                    "${idx + 1}. ${item.productName}"
                }.joinToString(", ")
                AskosPosAction.SpeakOnlyInfo("Produk paling laris di toko saat ini adalah: $top3.")
            }
        }

        // G. Cek Omzet & Laba Real-Time (Hari ini / Minggu ini / Bulan ini)
        if (isQuestion && (cleaned.contains("omzet") || cleaned.contains("penjualan") || cleaned.contains("pemasukan") || cleaned.contains("laba") || cleaned.contains("untung") || cleaned.contains("keuntungan"))) {
            if (!ctx.canViewReports) {
                return AskosPosAction.SpeakOnlyInfo("Maaf, akun kasir saat ini tidak memiliki izin melihat omzet dan laba.")
            }
            val cal = Calendar.getInstance()
            val periodLabel: String
            val startMillis: Long
            when {
                cleaned.contains("bulan ini") -> {
                    cal.set(Calendar.DAY_OF_MONTH, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                    startMillis = cal.timeInMillis
                    periodLabel = "bulan ini"
                }
                cleaned.contains("minggu ini") -> {
                    cal.add(Calendar.DAY_OF_YEAR, -6)
                    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                    startMillis = cal.timeInMillis
                    periodLabel = "7 hari terakhir"
                }
                else -> {
                    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
                    startMillis = cal.timeInMillis
                    periodLabel = "hari ini"
                }
            }

            val filteredTx = ctx.transactions.filter {
                it.branchId == ctx.currentBranchId &&
                    it.timestamp >= startMillis &&
                    it.status.equals("SUCCESS", ignoreCase = true)
            }
            val omzet = filteredTx.sumOf { it.totalPrice }
            val grossProfit = filteredTx.sumOf { (it.totalPrice - it.totalCost).coerceAtLeast(0L) }
            val count = filteredTx.size

            return if (cleaned.contains("laba") || cleaned.contains("untung") || cleaned.contains("keuntungan")) {
                AskosPosAction.SpeakOnlyInfo(
                    "Estimasi laba kotor $periodLabel sebesar ${formatRupiahSpoken(grossProfit)} dari $count transaksi dengan total omzet ${formatRupiahSpoken(omzet)}."
                )
            } else {
                AskosPosAction.SpeakOnlyInfo(
                    "Omzet $periodLabel sebesar ${formatRupiahSpoken(omzet)} dari $count transaksi sukses."
                )
            }
        }

        return null
    }

    /**
     * Knowledge Base Offline: Menjawab pertanyaan cara pakai ZoKas secara instan
     */
    private fun handleKnowledgeBaseQuery(cleaned: String): AskosPosAction? {
        if (cleaned.contains("bisa apa") || cleaned.contains("fitur askos") || cleaned.contains("bantu apa")) {
            return AskosPosAction.SpeakOnlyInfo(
                "Saya AsKos! Saya bisa bantu tambah barang ke keranjang, atur diskon, pilih pelanggan, cek omzet dan laba hari ini, cek stok menipis, hingga langsung membuka menu seperti Thermal Printer dan Hak Akses Kasir."
            )
        }
        if (cleaned.contains("cara ") || cleaned.contains("gimana ") || cleaned.contains("bagaimana ")) {
            return when {
                cleaned.contains("printer") || cleaned.contains("cetak") ->
                    AskosPosAction.NavigateMenu("SETTINGS_PRINTER", "Untuk menyambungkan printer, nyalakan Bluetooth lalu pilih nama printer di menu Thermal Printer. Saya bukakan sekarang ya.")
                cleaned.contains("qris") || cleaned.contains("transfer") ->
                    AskosPosAction.NavigateMenu("SETTINGS_PAYMENT", "Kamu bisa atur QRIS dan rekening bank di menu Metode Pembayaran. Saya arahkan ke sana ya.")
                cleaned.contains("kasir") || cleaned.contains("karyawan") || cleaned.contains("hak akses") ->
                    AskosPosAction.NavigateMenu("SETTINGS_USERS", "Akun kasir dan hak aksesnya diatur di Manajemen Akun. Saya bukakan sekarang.")
                cleaned.contains("backup") || cleaned.contains("cadangkan") ->
                    AskosPosAction.NavigateMenu("SETTINGS_BACKUP", "Kamu bisa cadangkan database atau ekspor Excel di kartu Backup. Saya arahkan ke sana ya.")
                cleaned.contains("split bill") || cleaned.contains("pisah nota") ->
                    AskosPosAction.SpeakOnlyInfo("Untuk pisah nota atau Split Bill, buka keranjang lalu aktifkan saklar Split Bill, centang item yang mau dibayar duluan, lalu tekan Bayar.")
                else -> null
            }
        }
        return null
    }


    /**
     * Lapisan Basa-basi (Small Talk) 100% Offline:
     * Sapaan sesuai jam, tanya kabar, penyemangat jualan, terima kasih, pujian, candaan/pantun,
     * serta dukungan sapaan Jawa, Sunda, Madura, dan Inggris.
     */
    /**
     * Penjawab salam prioritas tinggi (Islam, Kristen, Hindu, Buddha, Konghucu, & sapaan waktu/daerah)
     */
    private fun handleGreetingPriority(cleaned: String, langCode: String): AskosPosAction? {
        if (cleaned.contains("assalam") || cleaned.contains("asalam") || cleaned == "salam") {
            return AskosPosAction.SpeakOnlyInfo("Waalaikumsalam warahmatullahi wabarakatuh! Semoga dagangan hari ini berkah dan laris manis ya.")
        }
        if (cleaned.contains("shalom") || cleaned.contains("syalom")) {
            return AskosPosAction.SpeakOnlyInfo("Shalom! Semoga damai sejahtera dan jualan hari ini lancar ya.")
        }
        if (cleaned.contains("om swastiastu") || cleaned.contains("swastiastu")) {
            return AskosPosAction.SpeakOnlyInfo("Om Swastiastu! Semoga hari ini penuh keberkahan dan laris manis.")
        }
        if (cleaned.contains("namo buddhaya") || cleaned.contains("namo budaya")) {
            return AskosPosAction.SpeakOnlyInfo("Namo Buddhaya! Semoga usaha hari ini lancar dan penuh berkah.")
        }
        if (cleaned.contains("salam kebajikan") || cleaned.contains("wei de dong tian")) {
            return AskosPosAction.SpeakOnlyInfo("Salam kebajikan! AsKos siap bantu transaksi hari ini.")
        }
        if (cleaned == "halo" || cleaned == "hai" || cleaned == "hei" || cleaned == "hello" || cleaned == "hi" ||
            cleaned == "pagi" || cleaned == "siang" || cleaned == "sore" || cleaned == "malam" ||
            cleaned.contains("selamat pagi") || cleaned.contains("selamat siang") ||
            cleaned.contains("selamat sore") || cleaned.contains("selamat malam") ||
            cleaned.contains("sugeng enjang") || cleaned.contains("sugeng siang") ||
            cleaned.contains("sugeng sonten") || cleaned.contains("sugeng dalu") ||
            cleaned.contains("wilujeng enjing") || cleaned.contains("good morning") ||
            cleaned.contains("good afternoon") || cleaned.contains("good evening")
        ) {
            return AskosPosAction.SpeakOnlyInfo(buildTimeGreeting(langCode))
        }
        return null
    }

    private fun handleSmallTalkQuery(cleaned: String, langCode: String): AskosPosAction? {
        // A. Sapaan & Salam
        if (cleaned == "halo" || cleaned == "hai" || cleaned == "hei" || cleaned == "hello" || cleaned == "hi" ||
            cleaned.contains("selamat pagi") || cleaned.contains("selamat siang") ||
            cleaned.contains("selamat sore") || cleaned.contains("selamat malam") ||
            cleaned == "pagi" || cleaned == "siang" || cleaned == "sore" || cleaned == "malam" ||
            cleaned.contains("assalamualaikum") || cleaned.contains("assalamu'alaikum") ||
            cleaned.contains("sugeng enjang") || cleaned.contains("sugeng siang") || cleaned.contains("sugeng sonten") ||
            cleaned.contains("wilujeng enjing") || cleaned.contains("good morning") || cleaned.contains("good afternoon")
        ) {
            if (cleaned.contains("assalam")) {
                return AskosPosAction.SpeakOnlyInfo("Waalaikumsalam warahmatullahi wabarakatuh! Semoga dagangan hari ini berkah dan laris manis ya.")
            }
            return AskosPosAction.SpeakOnlyInfo(buildTimeGreeting(langCode))
        }

        // B. Tanya Kabar (Indonesia, Jawa, Sunda, Madura, Inggris)
        if (cleaned.contains("apa kabar") || cleaned.contains("gimana kabarnya") || cleaned.contains("kabar kamu") ||
            cleaned.contains("piye kabare") || cleaned.contains("pripun kabare") ||
            cleaned.contains("kumaha damang") || cleaned.contains("baramma kabarra") ||
            cleaned.contains("how are you")
        ) {
            val replies = when (langCode) {
                "jv" -> listOf(
                    "Alhamdulillah apik banget! Aku siap ngrewangi dodolan dina iki.",
                    "Sehat lan semangat! Muga-muga tokomu rame terus ya."
                )
                "su" -> listOf(
                    "Alhamdulillah damang pisan! Abdi siap ngabantos icalan dinten ieu.",
                    "Saé pisan! Mugia tokona laris manis nya."
                )
                "mad" -> listOf(
                    "Alhamdulillah sae! Engkok siap abanto ajhuwalan are sateya."
                )
                "en" -> listOf(
                    "I am doing great and ready to help your store today!"
                )
                else -> listOf(
                    "Alhamdulillah kabar baik dan selalu semangat! Siap bantu jualan hari ini.",
                    "Luar biasa baik! Baterai semangatku penuh, yuk kita bikin toko laris manis!",
                    "Sehat dan ceria! Ada pesanan yang mau dicatat?"
                )
            }
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }

        // C. Terima Kasih
        if (cleaned.contains("terima kasih") || cleaned.contains("makasih") || cleaned.contains("thanks") ||
            cleaned.contains("thank you") || cleaned.contains("matur nuwun") || cleaned.contains("suwun") ||
            cleaned.contains("hatur nuhun") || cleaned.contains("nuhun") || cleaned.contains("sakalangkong")
        ) {
            val replies = when (langCode) {
                "jv" -> listOf("Sami-sami! Seneng banget bisa ngrewangi.", "Padha-padha! Nek butuh bantuan panggil wae AsKos.")
                "su" -> listOf("Sami-sami! Resep pisan tiasa ngabantos.", "Sami-sami! Mangga panggil deui upami peryogi.")
                "mad" -> listOf("Pade-pade! Seneng bisa abanto.")
                "en" -> listOf("You are very welcome! Happy to help anytime.")
                else -> listOf(
                    "Sama-sama! Senang banget bisa bantu kamu.",
                    "Terima kasih kembali! Semoga rezekinya lancar terus ya.",
                    "Sama-sama! Kalau butuh apa-apa tinggal panggil AsKos lagi."
                )
            }
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }

        // D. Curhat / Semangat Jualan (Sepi, Capek, Lelah, Ngantuk, Ramai)
        if (cleaned.contains("sepi") || cleaned.contains("belum laku") || cleaned.contains("belum ada pembeli")) {
            val replies = listOf(
                "Tenang, rezeki tidak ke mana! Tetap semangat dan senyum, sebentar lagi pasti ramai pembeli.",
                "Sabar ya, biasanya habis sepi langsung datang rombongan pembeli. Semangat terus!",
                "Sambil nunggu pembeli, mau aku bantu cek stok barang yang mau habis atau cek omzet?"
            )
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }
        if (cleaned.contains("capek") || cleaned.contains("lelah") || cleaned.contains("ngantuk") || cleaned.contains("pegel")) {
            val replies = listOf(
                "Wah, semangat ya! Jangan lupa minum air putih dan tarik napas sebentar. Biar AsKos yang bantu catat pesanannya.",
                "Istirahat sebentar kalau sempat ya. Kamu hebat sudah kerja keras hari ini!",
                "Capeknya pasti terbayar sama hasil jualan hari ini. Tetap jaga kesehatan ya!"
            )
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }
        if (cleaned.contains("ramai") || cleaned.contains("rame banget") || cleaned.contains("laris")) {
            return AskosPosAction.SpeakOnlyInfo("Alhamdulillah! Semoga makin laris manis dan berkah terus ya. Sebutkan saja pesanannya biar cepat masuk keranjang!")
        }

        // E. Pujian & Maaf
        if (cleaned.contains("pintar") || cleaned.contains("pinter") || cleaned.contains("keren") ||
            cleaned.contains("hebat") || cleaned.contains("bagus") || cleaned.contains("lucu") || cleaned.contains("imut")
        ) {
            val replies = listOf(
                "Hehe, makasih pujiannya! Jadi makin semangat nih bantu jaga kasir.",
                "Wah, makasih ya! Aku memang dilatih khusus supaya bisa jadi asisten terbaik di ZoKas.",
                "Hehe, bisa aja! Yuk lanjut bikin jualan makin lancar."
            )
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }
        if (cleaned.contains("maaf") || cleaned.contains("sorry") || cleaned.contains("ngapunten") || cleaned.contains("hapunten")) {
            return AskosPosAction.SpeakOnlyInfo("Santai saja, tidak apa-apa kok! Kita lanjut lagi ya.")
        }

        // F. Identitas & Lagi Ngapain
        if (cleaned.contains("kamu siapa") || cleaned.contains("siapa kamu") || cleaned.contains("namamu siapa") || cleaned.contains("burung apa")) {
            return AskosPosAction.SpeakOnlyInfo(
                "Aku AsKos, robot burung asisten pintar di aplikasi ZoKas! Tugas utamaku bantu catat pesanan, cek laporan, dan memandu semua menu di tokomu."
            )
        }
        if (cleaned.contains("lagi ngapain") || cleaned.contains("sedang apa") || cleaned.contains("ngapain")) {
            val replies = listOf(
                "Lagi standby nunggu perintah kamu nih! Mau catat pesanan atau cek omzet?",
                "Lagi jaga kasir bareng kamu dong. Ada yang bisa aku bantu?"
            )
            return AskosPosAction.SpeakOnlyInfo(replies.random())
        }

        // G. Hiburan / Pantun / Candaan Ringan
        if (cleaned.contains("pantun") || cleaned.contains("hibur") || cleaned.contains("jokes") || cleaned.contains("becanda") || cleaned.contains("lucu dong")) {
            val jokes = listOf(
                "Beli mangga di pasar pagi, jangan lupa bawa keranjang. Semoga hari ini laris lagi, omzet naik hati pun senang!",
                "Burung pipit terbang ke awan, hinggap sebentar di pohon jati. Jualan lancar penuh senyuman, pembeli puas datang lagi!",
                "Kenapa kasir selalu sabar? Karena tiap hari sudah biasa menghadapi banyak kembalian dan perhitungan. Hehe!"
            )
            return AskosPosAction.SpeakOnlyInfo(jokes.random())
        }

        // H. Pamit / Sampai Jumpa
        if (cleaned.contains("dadah") || cleaned.contains("bye") || cleaned.contains("sampai jumpa") || cleaned.contains("pamit")) {
            return AskosPosAction.SpeakOnlyInfo("Dadah! Sampai ketemu lagi ya, semoga harimu menyenangkan.")
        }

        return null
    }

    private fun buildTimeGreeting(langCode: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (langCode) {
            "jv" -> when (hour) {
                in 4..10 -> "Sugeng enjang! Aku AsKos, siap ngrewangi dodolan dina iki."
                in 11..14 -> "Sugeng siang! Tetep semangat ya, ana pesenan sing arep dicatet?"
                in 15..17 -> "Sugeng sonten! Muga-muga dodolane laris terus."
                else -> "Sugeng dalu! Aku AsKos, siap mbantu ngatur tokomu."
            }
            "su" -> when (hour) {
                in 4..10 -> "Wilujeng énjing! Abdi AsKos, siap ngabantos icalan dinten ieu."
                in 11..14 -> "Wilujeng siang! Aya pesenan anu badé dicatet?"
                in 15..17 -> "Wilujeng sonten! Mugia daganganana laris manis."
                else -> "Wilujeng wengi! Abdi AsKos, siap ngabantos."
            }
            "mad" -> "Halo! Engkok AsKos, siap abanto ajhuwalan. Badha pesenan?"
            "en" -> when (hour) {
                in 4..11 -> "Good morning! I am AsKos, ready to help your store today."
                in 12..17 -> "Good afternoon! I am AsKos, how can I help you?"
                else -> "Good evening! I am AsKos, ready to assist you."
            }
            else -> when (hour) {
                in 4..10 -> "Selamat pagi! Aku AsKos. Semoga dagangan hari ini laris manis ya!"
                in 11..14 -> "Selamat siang! Tetap semangat jualan ya, ada pesanan yang mau dicatat?"
                in 15..17 -> "Selamat sore! Aku AsKos, siap bantu catat pesanan atau cek omzet."
                else -> "Selamat malam! Aku AsKos, siap bantu transaksi atau persiapan tutup kasir."
            }
        }
    }

    private fun detectVariantForProduct(query: String, product: ProductEntity): String {
        if (product.variations.isBlank()) return ""
        val q = query.lowercase(Locale("id", "ID"))
        val variantNames = product.variations
            .replace("|", ",")
            .split(",")
            .map { it.split(":").firstOrNull()?.trim().orEmpty() }
            .filter { it.isNotBlank() }

        return variantNames.firstOrNull { v ->
            val vl = v.lowercase(Locale("id", "ID"))
            q.contains(vl) || toIndonesianPhonetic(q).contains(toIndonesianPhonetic(vl))
        } ?: ""
    }

    private fun findBestCustomerMatch(query: String, customers: List<CustomerEntity>): CustomerEntity? {
        if (query.isBlank() || customers.isEmpty()) return null
        val q = query.lowercase(Locale("id", "ID")).trim()
        customers.firstOrNull { it.name.lowercase(Locale("id", "ID")) == q }?.let { return it }
        customers.firstOrNull { it.name.lowercase(Locale("id", "ID")).contains(q) }?.let { return it }
        val qPh = toIndonesianPhonetic(q)
        return customers
            .map { c -> c to max(normalizedSimilarity(q, c.name.lowercase(Locale("id", "ID"))), normalizedSimilarity(qPh, toIndonesianPhonetic(c.name))) }
            .filter { it.second >= 0.72 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun formatRupiahSpoken(amount: Long): String {
        val formatted = String.format(Locale("id", "ID"), "%,d", amount).replace(',', '.')
        return "Rp $formatted"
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
        text = text.replace(Regex("^(hei |hai |halo |eh |woy |mas |mbak )?(askos|as kos|askoz|ascos|zokas|kasir)[,\\s]*"), "")
        for ((regional, standard) in regionalPhraseMap) {
            if (text.contains(regional)) {
                text = text.replace(Regex("\\b${Regex.escape(regional)}\\b"), standard)
            }
        }
        text = text.replace(Regex("(\\d+)\\s*(koma|titik|point)\\s*(\\d+)"), "$1.$3")
        text = text.replace(Regex("(\\d+),(\\d+)"), "$1.$2")
        text = text.replace(Regex("(\\d+)\\s+(setengah|separo|separuh|satengah|satengnga)"), "$1.5")
        text = text.replace(Regex("(\\d+)\\s+(seperempat|seprapat|saparapat)"), "$1.25")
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

        work = work
            .replace(Regex("\\b(nya|dong|ya|aja|saja|nih|tuh|tolong|yang)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return Triple(qty, unit, work)
    }


    /**
     * Memproses jawaban suara bertahap saat AsKos mengisi form Tambah Produk secara otomatis:
     * NAME -> CATEGORY -> PRICE -> STOCK -> COST_PRICE -> AUTO SAVE
     */
    fun parseProductDraftAnswer(
        rawTranscript: String,
        current: AskosProductDraft
    ): Pair<AskosProductDraft, String> {
        val rawTrim = rawTranscript.trim()
        val cleaned = normalizeText(rawTrim)
        if (cleaned.isBlank()) {
            return current to "Suara kurang jelas, coba sebutkan lagi ya."
        }

        // Batal kapan saja
        if (cleaned == "batal" || cleaned.contains("batalkan") || cleaned.contains("tutup form") || cleaned.contains("tidak jadi") || cleaned.contains("gak jadi")) {
            return AskosProductDraft(isActive = false, step = AskosProductDraftStep.IDLE, shouldClose = true) to
                "Baik, pembuatan produk baru dibatalkan."
        }

        val isSkip = cleaned == "lewati" || cleaned == "skip" || cleaned == "lanjut" || cleaned == "tidak ada" || cleaned == "kosong" || cleaned == "nol" || cleaned == "0"

        return when (current.step) {
            AskosProductDraftStep.NAME -> {
                val cleanName = rawTrim
                    .replace(Regex("^(hei |hai |halo )?(askos|as kos)[,\\s]*", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("^(namanya|nama produknya|nama produk|nama)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (cleanName.length < 2) {
                    current to "Nama produknya terlalu singkat. Coba sebutkan nama produknya lagi ya."
                } else {
                    val formattedName = cleanName.split(" ").joinToString(" ") { w ->
                        w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("id", "ID")) else it.toString() }
                    }
                    current.copy(
                        name = formattedName,
                        step = AskosProductDraftStep.CATEGORY
                    ) to "Oke, nama produk $formattedName. Masuk kategori apa? Misalnya Minuman, Makanan, atau Sembako. Bilang lewati kalau mau Umum."
                }
            }

            AskosProductDraftStep.CATEGORY -> {
                val cat = if (isSkip) {
                    "Umum"
                } else {
                    rawTrim
                        .replace(Regex("^(kategorinya|kategori)\\s+", RegexOption.IGNORE_CASE), "")
                        .trim()
                        .split(" ")
                        .joinToString(" ") { w ->
                            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("id", "ID")) else it.toString() }
                        }
                        .ifBlank { "Umum" }
                }
                current.copy(
                    category = cat,
                    step = AskosProductDraftStep.PRICE
                ) to "Kategori $cat. Sekarang berapa harga jualnya?"
            }

            AskosProductDraftStep.PRICE -> {
                val parsedPrice = extractFlexiblePrice(cleaned)
                if (parsedPrice == null || parsedPrice <= 0L) {
                    current to "Maaf, harga jualnya belum terbaca. Coba sebutkan misalnya 15 ribu atau 25000."
                } else {
                    current.copy(
                        price = parsedPrice,
                        step = AskosProductDraftStep.STOCK
                    ) to "Harga jual ${formatRupiahSpoken(parsedPrice)}. Berapa jumlah stok awalnya?"
                }
            }

            AskosProductDraftStep.STOCK -> {
                val parsedStock = if (isSkip) 0 else extractFlexibleInt(cleaned)
                if (parsedStock == null || parsedStock < 0) {
                    current to "Jumlah stoknya belum terbaca. Coba sebutkan angkanya, misalnya 20 atau 50."
                } else {
                    current.copy(
                        stock = parsedStock,
                        step = AskosProductDraftStep.COST_PRICE
                    ) to "Stok awal $parsedStock. Terakhir, berapa harga modalnya? Bilang lewati kalau mau langsung simpan."
                }
            }

            AskosProductDraftStep.COST_PRICE -> {
                val parsedCost = if (isSkip) 0L else (extractFlexiblePrice(cleaned) ?: 0L)
                current.copy(
                    costPrice = parsedCost,
                    shouldSave = true,
                    isActive = false,
                    step = AskosProductDraftStep.IDLE
                ) to "Mantap! Produk ${current.name} kategori ${current.category.ifBlank { "Umum" }} harga ${formatRupiahSpoken(current.price ?: 0L)} stok ${current.stock ?: 0} langsung saya simpan sekarang!"
            }

            AskosProductDraftStep.IDLE -> current to "Tidak ada form produk yang sedang aktif."
        }
    }

    /**
     * Menghapus kata pengisi percakapan dinamis (stopwords) agar maksud utama langsung terbaca.
     * Contoh: "ayo bawa aku ke keranjang dong" -> "keranjang"
     */
    private fun stripDynamicFillers(cleaned: String): String {
        return cleaned
            .replace(
                Regex(
                    "\\b(ayo|yuk|yok|mari|coba|tolong|bisa|minta|mau|ingin|pengen|pengin|" +
                        "bawa|bawaan|antar|anter|arahkan|arahin|geser|pindah|pindahin|masuk|masukin|" +
                        "pergi|menuju|tampilkan|tampilin|tunjukkan|tunjukin|kasih|liat|lihat|buka|bukain|bukakan|" +
                        "aku|saya|gue|gw|kami|kita|dong|deh|nih|tuh|ya|yah|lah|kan|sih|aja|saja|sekarang|langsung|ke|di|halaman|menu)\\b"
                ),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun hasNavigationVerb(cleaned: String): Boolean {
        return Regex(
            "\\b(ayo|yuk|bawa|antar|anter|arahkan|arahin|geser|pindah|masuk|pergi|menuju|buka|bukain|bukakan|lihat|liat|tampilkan|tampilin|ke)\\b"
        ).containsMatchIn(cleaned)
    }

    /**
     * Dynamic Intent Scoring: menangkap variasi kalimat bebas untuk navigasi & aksi utama.
     */
    private fun resolveDynamicNavigationIntent(
        cleaned: String,
        intentCore: String,
        langCode: String
    ): AskosPosAction? {
        if (intentCore.isBlank()) return null

        // Keranjang baru dinamis (misal: "yuk bikin keranjang baru", "bawa aku ke transaksi baru")
        if ((intentCore.contains("keranjang") || intentCore.contains("transaksi") || intentCore.contains("pesanan") || intentCore.contains("nota")) &&
            (intentCore.contains("baru") || intentCore.contains("kosong") || intentCore.contains("reset"))
        ) {
            return AskosPosAction.OpenNewCart(localizedReply(langCode, "new_cart"))
        }

        // Buat produk baru dinamis (misal: "ayo kita tambahin produk baru dong")
        if ((intentCore.contains("produk") || intentCore.contains("barang")) &&
            (intentCore.contains("baru") || cleaned.contains("buat") || cleaned.contains("bikin") || cleaned.contains("tambah"))
        ) {
            return AskosPosAction.StartCreateProduct(
                "Siap! Saya buka menu Tambah Produk sekarang. Apa nama produk barunya?"
            )
        }

        // Bayar / Checkout dinamis (misal: "yuk kita bayar sekarang")
        if (intentCore == "bayar" || intentCore == "pembayaran" || intentCore == "checkout" ||
            (hasNavigationVerb(cleaned) && (intentCore.contains("bayar") || intentCore.contains("pembayaran")))
        ) {
            val method = when {
                cleaned.contains("qris") -> "QRIS"
                cleaned.contains("transfer") || cleaned.contains("bank") -> "Bank Transfer"
                cleaned.contains("bon") || cleaned.contains("hutang") -> "BON"
                cleaned.contains("tunai") || cleaned.contains("cash") -> "CASH"
                else -> null
            }
            val cashAmount = extractMoneyAmount(cleaned)
            val reply = when {
                method != null && cashAmount != null -> "Siap, bayar $method sebesar ${formatRupiahSpoken(cashAmount)}."
                method != null -> "Siap, saya buka pembayaran $method."
                else -> localizedReply(langCode, "checkout")
            }
            return AskosPosAction.OpenCheckout(method, cashAmount, reply)
        }

        // Navigasi menu dinamis dengan kata pengantar bebas ("ayo ke ...", "bawa aku ke ...")
        if (hasNavigationVerb(cleaned)) {
            when {
                intentCore.contains("printer") || intentCore.contains("thermal") || intentCore.contains("struk") ->
                    return AskosPosAction.NavigateMenu("SETTINGS_PRINTER", "Siap, saya langsung buka pengaturan Thermal Printer.")
                intentCore.contains("kasir") && (intentCore.contains("tutup") || intentCore.contains("close") || intentCore.contains("shift")) ->
                    return AskosPosAction.NavigateMenu("CLOSE_SHIFT", "Baik, saya buka menu Tutup Kasir.")
                intentCore.contains("laporan") || intentCore.contains("omzet") || intentCore.contains("riwayat") ->
                    return AskosPosAction.NavigateMenu("TAB_REPORTS", "Siap, saya buka halaman Laporan.")
                intentCore.contains("produk") || intentCore.contains("stok") || intentCore.contains("barcode") ->
                    return AskosPosAction.NavigateMenu("TAB_PRODUCTS", "Baik, saya buka halaman Manajemen Produk.")
                intentCore.contains("setting") || intentCore.contains("pengaturan") || intentCore.contains("setelan") ->
                    return AskosPosAction.NavigateMenu("TAB_SETTINGS", "Siap, saya buka halaman Pengaturan.")
                intentCore.contains("dapur") || intentCore.contains("kitchen") ->
                    return AskosPosAction.NavigateMenu("TAB_KITCHEN", "Siap, saya buka Layar Dapur.")
                intentCore.contains("katalog") || intentCore == "kasir" || intentCore == "jualan" ->
                    return AskosPosAction.NavigateMenu("TAB_POS_CATALOG", "Siap, saya tampilkan katalog produk kasir.")
            }
        }

        return null
    }

    private fun extractFlexiblePrice(cleaned: String): Long? {
        extractMoneyAmount(cleaned)?.let { if (it > 0L) return it }
        // Tangkap angka terformat ribuan seperti 35.000 atau 1.250.000
        val cleanNoRp = cleaned.replace(Regex("(?i)rp\\.?\\s*"), "").trim()
        val thousandMatch = Regex("(\\d{1,3}(?:[.,]\\d{3})+)").find(cleanNoRp)
        if (thousandMatch != null) {
            val digitsOnly = thousandMatch.groupValues[1].replace(".", "").replace(",", "")
            digitsOnly.toLongOrNull()?.let { if (it > 0L) return it }
        }
        // Tangkap angka polos
        val numMatch = Regex("(\\d+)").find(cleanNoRp)
        return numMatch?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun extractFlexibleInt(cleaned: String): Int? {
        val cleanNoSep = cleaned.replace(Regex("(\\d)\\.(\\d{3})\\b"), "$1$2")
        val numMatch = Regex("(\\d+)").find(cleanNoSep)
        return numMatch?.groupValues?.get(1)?.toIntOrNull()
    }

    /**
     * Parser nominal uang Indonesia super-tangguh:
     * Mendukung: "35.000", "Rp 35.000", "35,000", "1.500.000", "35 ribu", "35,5 ribu",
     * "tiga puluh lima ribu", "seratus lima puluh ribu", "setengah juta", "25000".
     */
    private fun extractMoneyAmount(cleaned: String): Long? {
        val work = cleaned
            .lowercase(Locale("id", "ID"))
            .replace(Regex("rp\\.?\\s*"), "")
            .replace("rupiah", "")
            .trim()

        // 1. Format ribuan dengan titik/koma (cth: "35.000", "1.250.000", "35,000")
        val formattedThousand = Regex("\\b(\\d{1,3}(?:[.,]\\d{3})+)\\b").find(work)
        if (formattedThousand != null) {
            val parsed = formattedThousand.groupValues[1].replace(".", "").replace(",", "").toLongOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }

        // 2. Pengali "juta" (cth: "1.5 juta", "setengah juta" -> sudah dinormalisasi jadi "0.5 juta")
        val jutaMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*juta").find(work)
        if (jutaMatch != null) {
            val v = ((jutaMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()
            if (v > 0L) return v
        }

        // 3. Kalimat angka terbilang majemuk (cth: "tiga puluh lima ribu" -> "3 puluh 5 ribu", "seratus ribu")
        parseSpokenIndonesianMoney(work)?.let { if (it > 0L) return it }

        // 4. Pengali "ribu" / "rb" / "ewu" (cth: "35 ribu", "12.5 ribu")
        val ribuMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*(ribu|rb|ewu)").find(work)
        if (ribuMatch != null) {
            val v = ((ribuMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000).toLong()
            if (v > 0L) return v
        }

        // 5. Pengali "ratus" (cth: "5 ratus" -> 500)
        val ratusMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*ratus").find(work)
        if (ratusMatch != null) {
            val v = ((ratusMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 100).toLong()
            if (v > 0L) return v
        }

        // 6. Angka polos 3-9 digit (cth: "35000", "500")
        val rawNum = Regex("\\b(\\d{3,9})\\b").find(work)
        return rawNum?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun parseSpokenIndonesianMoney(text: String): Long? {
        if (!text.contains("puluh") && !text.contains("ratus") && !text.contains("belas") &&
            !text.contains("seribu") && !text.contains("seratus") && !text.contains("sejuta")
        ) {
            return null
        }
        val tokens = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        var total = 0L
        var current = 0L
        var matchedAny = false

        for (t in tokens) {
            when {
                t == "seratus" -> { current += 100L; matchedAny = true }
                t == "seribu" -> { total += if (current > 0L) current * 1000L else 1000L; current = 0L; matchedAny = true }
                t == "sejuta" -> { total += 1_000_000L; current = 0L; matchedAny = true }
                t == "belas" -> { current = if (current in 1..9) current + 10L else current; matchedAny = true }
                t == "puluh" -> { current = if (current > 0L) current * 10L else 10L; matchedAny = true }
                t == "ratus" -> { current = if (current > 0L) current * 100L else 100L; matchedAny = true }
                t == "ribu" || t == "rb" || t == "ewu" -> {
                    total += (if (current > 0L) current else 1L) * 1000L
                    current = 0L
                    matchedAny = true
                }
                t == "juta" -> {
                    total += (if (current > 0L) current else 1L) * 1_000_000L
                    current = 0L
                    matchedAny = true
                }
                t.toLongOrNull() != null -> {
                    current += t.toLong()
                    matchedAny = true
                }
            }
        }
        val finalVal = total + current
        return if (matchedAny && finalVal > 0L) finalVal else null
    }

    private fun findBestProductMatch(query: String, products: List<ProductEntity>): ProductEntity? {
        if (query.isBlank() || products.isEmpty()) return null
        val q = query.lowercase(Locale("id", "ID")).trim()

        products.firstOrNull { it.name.lowercase(Locale("id", "ID")) == q }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).startsWith(q) }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).contains(q) }?.let { return it }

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
            .replace("o", "a")
            .replace("e", "a")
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
