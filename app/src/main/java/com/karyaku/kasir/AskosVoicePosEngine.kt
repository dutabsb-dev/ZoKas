package com.karyaku.kasir

import com.karyaku.kasir.data.local.ProductEntity
import java.util.Locale

/**
 * Hasil terjemahan perintah suara kasir untuk dieksekusi oleh PosScreen / MainActivity
 */
sealed class AskosPosAction {
    /** "AsKos ke keranjang baru" / "Pesanan baru" -> Buka keranjang & kosongkan untuk pembeli baru */
    data class OpenNewCart(val spokenReply: String) : AskosPosAction()

    /** "Buka keranjang" -> Pindah ke layar keranjang tanpa menghapus isi */
    data class OpenCart(val spokenReply: String) : AskosPosAction()

    /** "Ayam 5,5 Kg" / "Kopi susu 2" -> Tambah item (mendukung qty desimal & satuan) */
    data class AddItemToCart(
        val product: ProductEntity,
        val quantity: Double,
        val unitLabel: String,
        val spokenReply: String
    ) : AskosPosAction()

    /** "Hapus ayam" / "Kurangi kopi 1" */
    data class RemoveItemFromCart(
        val product: ProductEntity,
        val quantity: Double,
        val spokenReply: String
    ) : AskosPosAction()

    /** "Bayar" / "Bayar tunai 50 ribu" / "Bayar QRIS" */
    data class OpenCheckout(
        val paymentMethod: String? = null,
        val cashAmount: Long? = null,
        val spokenReply: String
    ) : AskosPosAction()

    /** Navigasi menu bantuan (misal "buka printer", "tutup kasir", "lihat omzet") */
    data class NavigateMenu(
        val targetRoute: String,
        val spokenReply: String
    ) : AskosPosAction()

    /** Produk tidak ditemukan atau perintah kurang jelas */
    data class NotUnderstood(val spokenReply: String) : AskosPosAction()
}

object AskosVoicePosEngine {

    private val numberWords = mapOf(
        "setengah" to "0.5", "separuh" to "0.5", "seperempat" to "0.25",
        "satu" to "1", "siji" to "1", "hiji" to "1", "settong" to "1",
        "dua" to "2", "loro" to "2", "kalih" to "2", "duwa" to "2",
        "tiga" to "3", "telu" to "3", "tilu" to "3", "tello" to "3",
        "empat" to "4", "papat" to "4", "opat" to "4", "empa" to "4",
        "lima" to "5", "limo" to "5", "lema" to "5",
        "enam" to "6", "nem" to "6", "genep" to "6",
        "tujuh" to "7", "pitu" to "7", "peto" to "7",
        "delapan" to "8", "wolu" to "8", "dalapan" to "8",
        "sembilan" to "9", "sanga" to "9", "salapan" to "9",
        "sepuluh" to "10", "sedasa" to "10"
    )

    private val unitKeywords = listOf(
        "kilogram", "kilo", "kg", "gram", "gr", "ons", "liter", "ltr", "ml",
        "pcs", "buah", "biji", "bungkus", "bks", "pak", "pack", "dus", "kardus",
        "box", "botol", "btl", "gelas", "porsi", "ekor", "ikat", "lembar", "meter"
    )

    fun parseCommand(
        rawTranscript: String,
        products: List<ProductEntity>
    ): AskosPosAction {
        val cleaned = normalizeText(rawTranscript)
        if (cleaned.isBlank()) {
            return AskosPosAction.NotUnderstood("Maaf, suara kurang jelas. Coba ulangi lagi ya.")
        }

        // 1. Cek perintah Keranjang Baru
        if (cleaned.contains("keranjang baru") ||
            cleaned.contains("pesanan baru") ||
            cleaned.contains("transaksi baru") ||
            cleaned.contains("pembeli baru") ||
            cleaned.contains("mulai jualan")
        ) {
            return AskosPosAction.OpenNewCart("Siap! Keranjang baru sudah dibuka. Silakan sebutkan pesanannya.")
        }

        // 2. Cek perintah Buka Keranjang
        if (cleaned == "keranjang" || cleaned.contains("buka keranjang") || cleaned.contains("lihat keranjang")) {
            return AskosPosAction.OpenCart("Baik, ini keranjang belanja saat ini.")
        }

        // 3. Cek perintah Bayar / Checkout
        if (cleaned.startsWith("bayar") || cleaned.contains("checkout") || cleaned.contains("selesai pesan") || cleaned.contains("totalnya")) {
            val method = when {
                cleaned.contains("qris") || cleaned.contains("kris") -> "QRIS"
                cleaned.contains("transfer") || cleaned.contains("bank") -> "Bank Transfer"
                cleaned.contains("bon") || cleaned.contains("hutang") -> "BON"
                cleaned.contains("tunai") || cleaned.contains("cash") || cleaned.contains("uang") -> "CASH"
                else -> null
            }
            val cashAmount = extractMoneyAmount(cleaned)
            val reply = when {
                method != null && cashAmount != null -> "Siap, bayar $method sebesar Rp $cashAmount."
                method != null -> "Siap, saya buka pembayaran $method."
                else -> "Baik, saya buka halaman pembayaran sekarang."
            }
            return AskosPosAction.OpenCheckout(method, cashAmount, reply)
        }

        // 4. Cek perintah Navigasi Bantuan / Pengaturan
        when {
            cleaned.contains("printer") || cleaned.contains("cetak struk") ->
                return AskosPosAction.NavigateMenu("SETTINGS_PRINTER", "Siap, saya arahkan ke pengaturan Printer.")
            cleaned.contains("tutup kasir") || cleaned.contains("tutup shift") ->
                return AskosPosAction.NavigateMenu("CLOSE_SHIFT", "Baik, saya buka menu Tutup Kasir.")
            cleaned.contains("omzet") || cleaned.contains("laporan") ->
                return AskosPosAction.NavigateMenu("TAB_REPORTS", "Siap, saya buka halaman Laporan.")
            cleaned.contains("barcode") ->
                return AskosPosAction.NavigateMenu("BARCODE_STUDIO", "Baik, saya buka menu Cetak Barcode.")
        }

        // 5. Cek perintah Kurangi / Hapus Item
        val isRemove = cleaned.startsWith("hapus") || cleaned.startsWith("kurangi") || cleaned.startsWith("batal")

        // 6. Parsing Item + Qty (mendukung desimal seperti "5,5 Kg" / "5 koma 5 kilo")
        val (qty, unit, itemQuery) = extractQuantityUnitAndName(cleaned)
        val matchedProduct = findBestProductMatch(itemQuery, products)

        if (matchedProduct != null) {
            val qtyStr = if (qty % 1.0 == 0.0) qty.toInt().toString() else String.format(Locale("id", "ID"), "%.2f", qty).trimEnd('0').trimEnd(',')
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

        return AskosPosAction.NotUnderstood("Maaf, produk '$itemQuery' belum ketemu di daftar barang. Coba sebutkan nama produknya lagi ya.")
    }

    private fun normalizeText(raw: String): String {
        var text = raw.lowercase(Locale("id", "ID")).trim()
        text = text.replace(Regex("^(hei |hai |halo )?(askos|as kos|askoz|zokas|kasir)[,\s]*"), "")
        text = text.replace(Regex("(\d+)\s*(koma|titik)\s*(\d+)"), "$1.$3")
        text = text.replace(Regex("(\d+),(\d+)"), "$1.$2")
        text = text.replace(Regex("(\d+)\s+setengah"), "$1.5")
        val tokens = text.split(Regex("\s+")).map { token ->
            numberWords[token] ?: token
        }
        return tokens.joinToString(" ").trim()
    }

    private fun extractQuantityUnitAndName(cleaned: String): Triple<Double, String, String> {
        var work = cleaned
            .replace(Regex("^(tambah|tambahkan|pesan|beli|masukkan|masuk|ambil|hapus|kurangi|batal)\s+"), "")
            .trim()

        val regex = Regex("(\d+(?:\.\d+)?)\s*([a-zA-Z]*)")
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

        work = work.replace(Regex("\s+"), " ").trim()
        return Triple(qty, unit, work)
    }

    private fun extractMoneyAmount(cleaned: String): Long? {
        val jutaMatch = Regex("(\d+(?:\.\d+)?)\s*juta").find(cleaned)
        if (jutaMatch != null) {
            return ((jutaMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000_000).toLong()
        }
        val ribuMatch = Regex("(\d+(?:\.\d+)?)\s*(ribu|rb)").find(cleaned)
        if (ribuMatch != null) {
            return ((ribuMatch.groupValues[1].toDoubleOrNull() ?: 0.0) * 1_000).toLong()
        }
        val rawNum = Regex("\b(\d{4,7})\b").find(cleaned)
        return rawNum?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun findBestProductMatch(query: String, products: List<ProductEntity>): ProductEntity? {
        if (query.isBlank() || products.isEmpty()) return null
        val q = query.lowercase(Locale("id", "ID")).trim()

        products.firstOrNull { it.name.lowercase(Locale("id", "ID")) == q }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).startsWith(q) }?.let { return it }
        products.firstOrNull { it.name.lowercase(Locale("id", "ID")).contains(q) }?.let { return it }

        val qWords = q.split(" ").filter { it.length >= 2 }
        if (qWords.isEmpty()) return null

        return products
            .map { prod ->
                val pName = prod.name.lowercase(Locale("id", "ID"))
                val score = qWords.count { word -> pName.contains(word) }
                prod to score
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }
}
