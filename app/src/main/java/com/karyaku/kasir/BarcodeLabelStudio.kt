package com.karyaku.kasir

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.karyaku.kasir.data.local.ProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class BarcodeLabelTemplate(
    val key: String,
    val title: String,
    val subtitle: String
) {
    RETAIL_CLASSIC(
        "RETAIL_CLASSIC",
        "Klasik Retail (1D)",
        "Nama produk + Barcode 1D + Ukuran & Harga"
    ),
    PRODUCT_VARIANTS(
        "PRODUCT_VARIANTS",
        "Produk & Varian",
        "Nama + pilihan varian/berat + Barcode 1D"
    ),
    SPLIT_QR_RIGHT(
        "SPLIT_QR_RIGHT",
        "Split QR (Kanan)",
        "Nama toko, produk & harga di kiri + QR kanan"
    ),
    SPLIT_QR_LEFT(
        "SPLIT_QR_LEFT",
        "Split QR (Kiri)",
        "QR Code di kiri + Kode/SKU & info di kanan"
    ),
    DETAIL_INFO_BARCODE(
        "DETAIL_INFO_BARCODE",
        "Info Lengkap + 1D",
        "Brand/Toko, Produk, Exp/Kategori + Barcode 1D"
    ),
    HYBRID_QR_BARCODE(
        "HYBRID_QR_BARCODE",
        "Hybrid (QR + 1D)",
        "QR Code kiri + Barcode 1D kanan + kode produk"
    );

    companion object {
        fun fromKey(k: String?): BarcodeLabelTemplate {
            return entries.find { it.key.equals(k, ignoreCase = true) } ?: RETAIL_CLASSIC
        }
    }
}

enum class BarcodePaperCategory(val label: String) {
    A4_DIECUT("A4 Die-Cut"),
    FULL_SHEET("A4/F4 Full"),
    THERMAL_ROLL("Thermal Roll"),
    RECEIPT_ROLL("Struk 58/80mm"),
    CUSTOM("Kustom")
}

enum class BarcodePaperPreset(
    val key: String,
    val category: BarcodePaperCategory,
    val title: String,
    val desc: String,
    val pageWidthMm: Float,
    val pageHeightMm: Float,
    val labelWidthMm: Float,
    val labelHeightMm: Float,
    val columns: Int,
    val rows: Int,
    val marginLeftMm: Float,
    val marginTopMm: Float,
    val gapXMm: Float,
    val gapYMm: Float,
    val defaultCutLines: Boolean = false
) {
    // A4 Die-Cut (Blueprint & Tom & Jerry)
    BLUEPRINT_GL_A44(
        "BLUEPRINT_GL_A44", BarcodePaperCategory.A4_DIECUT,
        "Blueprint GL-A44 (32x19mm)", "A4 • 6x14 = 84 label/lembar",
        210f, 297f, 32f, 19f, 6, 14, 6.5f, 11.5f, 1f, 0.8f, false
    ),
    BLUEPRINT_40X30(
        "BLUEPRINT_40X30", BarcodePaperCategory.A4_DIECUT,
        "Blueprint A4 (40x30mm)", "A4 • 5x8 = 40 label/lembar",
        210f, 297f, 40f, 30f, 5, 8, 3f, 14f, 1f, 3.5f, false
    ),
    BLUEPRINT_64X34(
        "BLUEPRINT_64X34", BarcodePaperCategory.A4_DIECUT,
        "Blueprint A4 (64x34mm)", "A4 • 3x8 = 24 label/lembar",
        210f, 297f, 64f, 34f, 3, 8, 6f, 12.5f, 3f, 0f, false
    ),
    BLUEPRINT_99X38(
        "BLUEPRINT_99X38", BarcodePaperCategory.A4_DIECUT,
        "Blueprint A4 (99x38mm)", "A4 • 2x7 = 14 label/lembar",
        210f, 297f, 99f, 38f, 2, 7, 5f, 15.5f, 2f, 0f, false
    ),
    TJ_103(
        "TJ_103", BarcodePaperCategory.A4_DIECUT,
        "Tom & Jerry 103 (64x32mm)", "Lembar T&J • 2x6 = 12 label",
        165f, 210f, 64f, 32f, 2, 6, 16f, 6f, 5f, 1.2f, false
    ),
    TJ_107(
        "TJ_107", BarcodePaperCategory.A4_DIECUT,
        "Tom & Jerry 107 (50x18mm)", "Lembar T&J • 3x10 = 30 label",
        165f, 210f, 50f, 18f, 3, 10, 5f, 10f, 2.5f, 1.2f, false
    ),
    TJ_121(
        "TJ_121", BarcodePaperCategory.A4_DIECUT,
        "Tom & Jerry 121 (75x38mm)", "Lembar T&J • 2x5 = 10 label",
        165f, 210f, 75f, 38f, 2, 5, 5.5f, 8f, 4f, 1f, false
    ),
    TJ_127(
        "TJ_127", BarcodePaperCategory.A4_DIECUT,
        "Tom & Jerry 127 (70x35mm)", "Lembar T&J • 2x5 = 10 label",
        165f, 210f, 70f, 35f, 2, 5, 10f, 12f, 5f, 2f, false
    ),

    // A4 / F4 Full (Tanpa potong — HVS / Chromo / Vinyl)
    A4_FULL_48X26(
        "A4_FULL_48X26", BarcodePaperCategory.FULL_SHEET,
        "A4 Full (48x26mm)", "A4 Potong Sendiri • 4x10 = 40 label",
        210f, 297f, 48f, 26f, 4, 10, 6f, 12f, 2f, 1.5f, true
    ),
    F4_FULL_48X26(
        "F4_FULL_48X26", BarcodePaperCategory.FULL_SHEET,
        "F4/Folio Full (48x26mm)", "F4 Potong Sendiri • 4x11 = 44 label",
        215f, 330f, 48f, 26f, 4, 11, 8.5f, 14f, 2f, 1.5f, true
    ),

    // Thermal Stiker Roll (1 Line, 2 Line, 3 Line)
    THERMAL_33X15_1L(
        "THERMAL_33X15_1L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 33x15mm (1 Line)", "Roll Stiker • 1 kolom",
        33f, 15f, 33f, 15f, 1, 1, 0f, 0f, 0f, 0f, false
    ),
    THERMAL_40X30_1L(
        "THERMAL_40X30_1L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 40x30mm (1 Line)", "Roll Stiker • 1 kolom",
        40f, 30f, 40f, 30f, 1, 1, 0f, 0f, 0f, 0f, false
    ),
    THERMAL_50X30_1L(
        "THERMAL_50X30_1L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 50x30mm (1 Line)", "Roll Stiker • 1 kolom",
        50f, 30f, 50f, 30f, 1, 1, 0f, 0f, 0f, 0f, false
    ),
    THERMAL_58X40_1L(
        "THERMAL_58X40_1L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 58x40mm (1 Line)", "Roll Stiker • 1 kolom",
        58f, 40f, 58f, 40f, 1, 1, 0f, 0f, 0f, 0f, false
    ),
    THERMAL_60X40_1L(
        "THERMAL_60X40_1L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 60x40mm (1 Line)", "Roll Stiker • 1 kolom",
        60f, 40f, 60f, 40f, 1, 1, 0f, 0f, 0f, 0f, false
    ),
    THERMAL_33X15_2L(
        "THERMAL_33X15_2L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 33x15mm (2 Line)", "Roll Stiker • 2 label sejajar",
        70f, 15f, 33f, 15f, 2, 1, 1f, 0f, 2f, 0f, false
    ),
    THERMAL_33X15_3L(
        "THERMAL_33X15_3L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 33x15mm (3 Line)", "Roll Stiker • 3 label sejajar",
        105f, 15f, 33f, 15f, 3, 1, 1f, 0f, 2f, 0f, false
    ),
    THERMAL_32X18_3L(
        "THERMAL_32X18_3L", BarcodePaperCategory.THERMAL_ROLL,
        "Thermal 32x18mm (3 Line)", "Roll Stiker • 3 label sejajar",
        102f, 18f, 32f, 18f, 3, 1, 1f, 0f, 2f, 0f, false
    ),

    // Struk Thermal Kasir Biasa (58mm / 80mm)
    RECEIPT_58MM(
        "RECEIPT_58MM", BarcodePaperCategory.RECEIPT_ROLL,
        "Struk Kasir 58mm", "Roll Struk 58mm • area 48x28mm",
        58f, 32f, 48f, 28f, 1, 1, 5f, 2f, 0f, 0f, true
    ),
    RECEIPT_80MM(
        "RECEIPT_80MM", BarcodePaperCategory.RECEIPT_ROLL,
        "Struk Kasir 80mm", "Roll Struk 80mm • area 72x35mm",
        80f, 40f, 72f, 35f, 1, 1, 4f, 2.5f, 0f, 0f, true
    ),

    // Kustom
    CUSTOM(
        "CUSTOM", BarcodePaperCategory.CUSTOM,
        "Ukuran Kustom (mm)", "Atur sendiri kertas, label, kolom & baris",
        210f, 297f, 40f, 25f, 4, 10, 8f, 10f, 2f, 2f, true
    );

    companion object {
        fun fromKey(k: String?): BarcodePaperPreset {
            return entries.find { it.key.equals(k, ignoreCase = true) } ?: BLUEPRINT_GL_A44
        }
    }
}

enum class BarcodeBatchCopyMode(val key: String, val label: String) {
    ONE_PER_PRODUCT("ONE", "1 / Produk"),
    BY_STOCK("STOCK", "Sesuai Stok"),
    FIXED_COUNT("FIXED", "Jumlah Tetap"),
    FILL_ONE_PAGE("FILL_PAGE", "Penuhi 1 Lembar")
}

data class BarcodeStudioConfig(
    val template: BarcodeLabelTemplate = BarcodeLabelTemplate.RETAIL_CLASSIC,
    val paperPreset: BarcodePaperPreset = BarcodePaperPreset.BLUEPRINT_GL_A44,
    val showPrice: Boolean = true,
    val showStoreName: Boolean = true,
    val showExpiry: Boolean = false,
    val showCutBorder: Boolean = false,
    val onlyProductsWithBarcode: Boolean = true,
    val customPageW: Float = 210f,
    val customPageH: Float = 297f,
    val customLabelW: Float = 40f,
    val customLabelH: Float = 25f,
    val customCols: Int = 4,
    val customRows: Int = 10,
    val customMarginX: Float = 8f,
    val customMarginY: Float = 10f,
    val customGapX: Float = 2f,
    val customGapY: Float = 2f
) {
    val activePageW: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customPageW.coerceIn(25f, 350f) else paperPreset.pageWidthMm
    val activePageH: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customPageH.coerceIn(12f, 450f) else paperPreset.pageHeightMm
    val activeLabelW: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customLabelW.coerceIn(15f, activePageW) else paperPreset.labelWidthMm
    val activeLabelH: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customLabelH.coerceIn(10f, activePageH) else paperPreset.labelHeightMm
    val activeCols: Int get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customCols.coerceIn(1, 12) else paperPreset.columns
    val activeRows: Int get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customRows.coerceIn(1, 30) else paperPreset.rows
    val activeMarginX: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customMarginX.coerceIn(0f, 40f) else paperPreset.marginLeftMm
    val activeMarginY: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customMarginY.coerceIn(0f, 40f) else paperPreset.marginTopMm
    val activeGapX: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customGapX.coerceIn(0f, 20f) else paperPreset.gapXMm
    val activeGapY: Float get() = if (paperPreset == BarcodePaperPreset.CUSTOM) customGapY.coerceIn(0f, 20f) else paperPreset.gapYMm
    val labelsPerPage: Int get() = (activeCols * activeRows).coerceAtLeast(1)
}

object BarcodeStudioPrefs {
    private const val PREFS = "zokas_barcode_studio_v1"

    fun load(context: Context): BarcodeStudioConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val preset = BarcodePaperPreset.fromKey(p.getString("paper_preset", BarcodePaperPreset.BLUEPRINT_GL_A44.key))
        return BarcodeStudioConfig(
            template = BarcodeLabelTemplate.fromKey(p.getString("template", BarcodeLabelTemplate.RETAIL_CLASSIC.key)),
            paperPreset = preset,
            showPrice = p.getBoolean("show_price", true),
            showStoreName = p.getBoolean("show_store_name", true),
            showExpiry = p.getBoolean("show_expiry", false),
            showCutBorder = p.getBoolean("show_cut_border", preset.defaultCutLines),
            onlyProductsWithBarcode = p.getBoolean("only_with_barcode", true),
            customPageW = p.getFloat("c_pw", 210f),
            customPageH = p.getFloat("c_ph", 297f),
            customLabelW = p.getFloat("c_lw", 40f),
            customLabelH = p.getFloat("c_lh", 25f),
            customCols = p.getInt("c_cols", 4),
            customRows = p.getInt("c_rows", 10),
            customMarginX = p.getFloat("c_mx", 8f),
            customMarginY = p.getFloat("c_my", 10f),
            customGapX = p.getFloat("c_gx", 2f),
            customGapY = p.getFloat("c_gy", 2f)
        )
    }

    fun save(context: Context, c: BarcodeStudioConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("template", c.template.key)
            .putString("paper_preset", c.paperPreset.key)
            .putBoolean("show_price", c.showPrice)
            .putBoolean("show_store_name", c.showStoreName)
            .putBoolean("show_expiry", c.showExpiry)
            .putBoolean("show_cut_border", c.showCutBorder)
            .putBoolean("only_with_barcode", c.onlyProductsWithBarcode)
            .putFloat("c_pw", c.customPageW)
            .putFloat("c_ph", c.customPageH)
            .putFloat("c_lw", c.customLabelW)
            .putFloat("c_lh", c.customLabelH)
            .putInt("c_cols", c.customCols)
            .putInt("c_rows", c.customRows)
            .putFloat("c_mx", c.customMarginX)
            .putFloat("c_my", c.customMarginY)
            .putFloat("c_gx", c.customGapX)
            .putFloat("c_gy", c.customGapY)
            .apply()
    }
}

object BarcodeLabelRenderer {

    fun resolveCleanBarcodeCode(product: ProductEntity): String {
        val raw = product.barcode.trim()
        if (raw.isBlank()) return ""
        val sku = runCatching { extractProductSku(raw) }.getOrDefault("")
        val parts = raw.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        val nonMeta = parts.firstOrNull {
            !it.startsWith("SKU:", true) && !it.startsWith("UNIT:", true) && !it.startsWith("SATUAN:", true)
        }
        return when {
            !nonMeta.isNullOrBlank() -> nonMeta
            sku.isNotBlank() -> sku
            else -> raw
        }
    }

    fun resolveEffectiveCode(product: ProductEntity): String {
        val clean = resolveCleanBarcodeCode(product)
        return if (clean.isNotBlank()) clean else "ZK${product.id.toString().padStart(6, '0')}"
    }

    fun hasBarcodeOrSku(product: ProductEntity): Boolean {
        return resolveCleanBarcodeCode(product).isNotBlank()
    }

    private fun extractVariantNames(product: ProductEntity): List<String> {
        val raw = product.variations.trim()
        if (raw.isEmpty()) return emptyList()
        return raw.replace("|", ",")
            .split(",")
            .mapNotNull { part ->
                part.split(":").firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            }
            .distinct()
            .take(3)
    }

    private fun generateMatrixBitmap(code: String, format: BarcodeFormat, width: Int, height: Int): Bitmap? {
        return try {
            val safeCode = code.trim().ifEmpty { "00000000" }
            val hints = EnumMap<EncodeHintType, Any>(EncodeHintType::class.java).apply {
                put(EncodeHintType.MARGIN, 0)
                if (format == BarcodeFormat.QR_CODE) {
                    put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
                }
            }
            val matrix = MultiFormatWriter().encode(safeCode, format, max(24, width), max(24, height), hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
                }
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun fitTextSize(paint: Paint, text: String, maxWidth: Float, startSize: Float, minSize: Float): Float {
        var size = startSize
        paint.textSize = size
        while (size > minSize && paint.measureText(text) > maxWidth) {
            size -= 0.8f
            paint.textSize = size
        }
        return size
    }

    private fun trimTextToWidth(paint: Paint, text: String, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "..") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + ".."
    }

    fun renderLabelBitmap(
        product: ProductEntity,
        storeName: String,
        config: BarcodeStudioConfig,
        widthPx: Int,
        heightPx: Int
    ): Bitmap {
        val w = widthPx.coerceIn(180, 1400)
        val h = heightPx.coerceIn(90, 900)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawLabelOnCanvas(canvas, RectF(0f, 0f, w.toFloat(), h.toFloat()), product, storeName, config)
        return bmp
    }

    fun drawLabelOnCanvas(
        canvas: Canvas,
        bounds: RectF,
        product: ProductEntity,
        storeName: String,
        config: BarcodeStudioConfig
    ) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 4f || h <= 4f) return

        canvas.save()
        canvas.translate(bounds.left, bounds.top)

        // Latar putih bersih
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            style = Paint.Style.FILL
        }
        val corner = (minOf(w, h) * 0.08f).coerceAtMost(14f)
        canvas.drawRoundRect(RectF(0f, 0f, w, h), corner, corner, bgPaint)

        // Garis potong / bingkai tipis opsional
        if (config.showCutBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#94A3B8")
                style = Paint.Style.STROKE
                strokeWidth = max(0.8f, minOf(w, h) * 0.008f)
                pathEffect = DashPathEffect(floatArrayOf(w * 0.025f, w * 0.02f), 0f)
            }
            canvas.drawRoundRect(RectF(0.6f, 0.6f, w - 0.6f, h - 0.6f), corner, corner, borderPaint)
        }

        val padX = w * 0.055f
        val padY = h * 0.065f
        val innerW = w - padX * 2f
        val innerH = h - padY * 2f

        val code = resolveEffectiveCode(product)
        val unit = runCatching { extractProductBaseUnit(product) }.getOrDefault("pcs")
        val variants = extractVariantNames(product)
        val priceStr = formatRupiah(product.price)
        val safeStore = storeName.ifBlank { "TOKO" }.uppercase(Locale.getDefault())
        val expStr = if (config.showExpiry && product.expiryDate > 0L) {
            "Exp. " + SimpleDateFormat("MM/yyyy", Locale.getDefault()).format(Date(product.expiryDate))
        } else ""

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#0F172A")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#334155")
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#0F172A")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        when (config.template) {
            BarcodeLabelTemplate.RETAIL_CLASSIC -> {
                // Header: Nama Produk (atau Toko + Produk)
                val headerText = if (config.showStoreName && h >= w * 0.45f) "${product.name}" else product.name
                fitTextSize(titlePaint, headerText, innerW, h * 0.17f, h * 0.095f)
                val topY = padY + titlePaint.textSize * 0.95f
                canvas.drawText(trimTextToWidth(titlePaint, headerText, innerW), w / 2f, topY, titlePaint)

                // Barcode 1D di tengah
                val bcTop = topY + h * 0.045f
                val bcBottom = h - padY - h * 0.28f
                val bcH = (bcBottom - bcTop).coerceAtLeast(h * 0.25f)
                val bcBmp = generateMatrixBitmap(code, BarcodeFormat.CODE_128, (innerW * 2.2f).roundToInt(), (bcH * 2.2f).roundToInt())
                if (bcBmp != null) {
                    canvas.drawBitmap(bcBmp, null, RectF(padX + innerW * 0.04f, bcTop, w - padX - innerW * 0.04f, bcTop + bcH), Paint(Paint.FILTER_BITMAP_FLAG))
                    bcBmp.recycle()
                }

                // Angka kode di bawah barcode
                fitTextSize(monoPaint, code, innerW, h * 0.115f, h * 0.075f)
                val codeY = bcTop + bcH + monoPaint.textSize * 1.05f
                canvas.drawText(code, w / 2f, codeY, monoPaint)

                // Baris bawah: Kiri (Satuan/Varian/Exp) | Kanan (Harga Bold)
                val footY = h - padY * 0.65f
                val leftPaint = Paint(subPaint).apply {
                    textAlign = Paint.Align.LEFT
                    textSize = (h * 0.115f).coerceAtLeast(6f)
                }
                val leftInfo = buildString {
                    if (variants.isNotEmpty()) append(variants.first())
                    else if (unit.isNotBlank()) append("1 $unit")
                    if (expStr.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(expStr)
                    }
                }
                if (leftInfo.isNotBlank()) {
                    canvas.drawText(trimTextToWidth(leftPaint, leftInfo, innerW * 0.52f), padX, footY, leftPaint)
                }
                if (config.showPrice) {
                    val rightPaint = Paint(titlePaint).apply {
                        textAlign = Paint.Align.RIGHT
                        textSize = (h * 0.135f).coerceAtLeast(6.5f)
                    }
                    canvas.drawText(priceStr, w - padX, footY, rightPaint)
                }
            }

            BarcodeLabelTemplate.PRODUCT_VARIANTS -> {
                // Seperti contoh Dagingku: Judul Toko/Produk + Sub + Opsi bulat varian + Barcode 1D + angka
                val line1 = if (config.showStoreName) safeStore else product.name.uppercase(Locale.getDefault())
                fitTextSize(titlePaint, line1, innerW, h * 0.155f, h * 0.09f)
                val y1 = padY + titlePaint.textSize * 0.9f
                canvas.drawText(trimTextToWidth(titlePaint, line1, innerW), w / 2f, y1, titlePaint)

                val line2 = if (config.showStoreName) product.name else product.category
                fitTextSize(subPaint, line2, innerW, h * 0.12f, h * 0.075f)
                val y2 = y1 + subPaint.textSize * 1.15f
                canvas.drawText(trimTextToWidth(subPaint, line2, innerW), w / 2f, y2, subPaint)

                // Baris opsi bulatan (○ Varian1  ○ Varian2  ○ Varian3)
                val optionList = if (variants.isNotEmpty()) variants else listOf("1 $unit", if (config.showPrice) priceStr else product.category)
                val optText = optionList.joinToString("   ") { "○ $it" }
                fitTextSize(subPaint, optText, innerW, h * 0.105f, h * 0.068f)
                val y3 = y2 + subPaint.textSize * 1.25f
                canvas.drawText(trimTextToWidth(subPaint, optText, innerW), w / 2f, y3, subPaint)

                val bcTop = y3 + h * 0.045f
                val bcH = (h - padY - h * 0.14f - bcTop).coerceAtLeast(h * 0.22f)
                val bcBmp = generateMatrixBitmap(code, BarcodeFormat.CODE_128, (innerW * 2.2f).roundToInt(), (bcH * 2.2f).roundToInt())
                if (bcBmp != null) {
                    canvas.drawBitmap(bcBmp, null, RectF(padX + innerW * 0.05f, bcTop, w - padX - innerW * 0.05f, bcTop + bcH), Paint(Paint.FILTER_BITMAP_FLAG))
                    bcBmp.recycle()
                }

                fitTextSize(monoPaint, code, innerW, h * 0.11f, h * 0.07f)
                canvas.drawText(code, w / 2f, h - padY * 0.55f, monoPaint)
            }

            BarcodeLabelTemplate.SPLIT_QR_RIGHT -> {
                // Seperti contoh Optik Melawai: Kiri (Toko, Produk, Satuan, Harga) | Kanan (QR Code)
                val qrSize = (minOf(innerH * 0.92f, innerW * 0.38f)).coerceAtLeast(24f)
                val qrLeft = w - padX - qrSize
                val qrTop = (h - qrSize) / 2f
                val qrBmp = generateMatrixBitmap(code, BarcodeFormat.QR_CODE, (qrSize * 3f).roundToInt(), (qrSize * 3f).roundToInt())
                if (qrBmp != null) {
                    canvas.drawBitmap(qrBmp, null, RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize), Paint(Paint.FILTER_BITMAP_FLAG))
                    qrBmp.recycle()
                }

                val leftMaxW = (qrLeft - padX - w * 0.03f).coerceAtLeast(20f)
                val lTitle = Paint(titlePaint).apply { textAlign = Paint.Align.LEFT }
                val lSub = Paint(subPaint).apply { textAlign = Paint.Align.LEFT }

                var curY = padY + h * 0.16f
                if (config.showStoreName) {
                    fitTextSize(lTitle, safeStore, leftMaxW, h * 0.145f, h * 0.085f)
                    canvas.drawText(trimTextToWidth(lTitle, safeStore, leftMaxW), padX, curY, lTitle)
                    curY += lTitle.textSize * 1.25f
                }

                fitTextSize(lSub, product.name, leftMaxW, h * 0.135f, h * 0.08f)
                lSub.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                canvas.drawText(trimTextToWidth(lSub, product.name, leftMaxW), padX, curY, lSub)
                curY += lSub.textSize * 1.2f

                lSub.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                val metaInfo = buildString {
                    append(if (variants.isNotEmpty()) variants.first() else "1 $unit")
                    if (expStr.isNotBlank()) append(" • $expStr")
                }
                fitTextSize(lSub, metaInfo, leftMaxW, h * 0.11f, h * 0.07f)
                canvas.drawText(trimTextToWidth(lSub, metaInfo, leftMaxW), padX, curY, lSub)

                if (config.showPrice) {
                    fitTextSize(lTitle, priceStr, leftMaxW, h * 0.16f, h * 0.095f)
                    canvas.drawText(priceStr, padX, h - padY * 0.7f, lTitle)
                }
            }

            BarcodeLabelTemplate.SPLIT_QR_LEFT -> {
                // Seperti contoh ZUU7LNCT / Lokasi Scan Me: Kiri QR | Kanan Kode Bold, Nama, Harga
                val qrSize = (minOf(innerH * 0.90f, innerW * 0.38f)).coerceAtLeast(24f)
                val qrTop = (h - qrSize) / 2f
                val qrBmp = generateMatrixBitmap(code, BarcodeFormat.QR_CODE, (qrSize * 3f).roundToInt(), (qrSize * 3f).roundToInt())
                if (qrBmp != null) {
                    canvas.drawBitmap(qrBmp, null, RectF(padX, qrTop, padX + qrSize, qrTop + qrSize), Paint(Paint.FILTER_BITMAP_FLAG))
                    qrBmp.recycle()
                }

                val rightX = padX + qrSize + w * 0.045f
                val rightMaxW = (w - padX - rightX).coerceAtLeast(20f)
                val rTitle = Paint(titlePaint).apply { textAlign = Paint.Align.LEFT }
                val rSub = Paint(subPaint).apply { textAlign = Paint.Align.LEFT }

                fitTextSize(rTitle, code, rightMaxW, h * 0.175f, h * 0.09f)
                var curY = padY + rTitle.textSize * 1.05f
                canvas.drawText(trimTextToWidth(rTitle, code, rightMaxW), rightX, curY, rTitle)

                curY += rTitle.textSize * 0.95f
                fitTextSize(rSub, product.name, rightMaxW, h * 0.125f, h * 0.075f)
                rSub.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                canvas.drawText(trimTextToWidth(rSub, product.name, rightMaxW), rightX, curY, rSub)

                curY += rSub.textSize * 1.15f
                rSub.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                val extra = if (config.showPrice) priceStr else safeStore
                fitTextSize(rSub, extra, rightMaxW, h * 0.12f, h * 0.075f)
                canvas.drawText(trimTextToWidth(rSub, extra, rightMaxW), rightX, curY, rSub)

                if (expStr.isNotBlank()) {
                    fitTextSize(rSub, expStr, rightMaxW, h * 0.095f, h * 0.065f)
                    canvas.drawText(expStr, rightX, h - padY * 0.65f, rSub)
                }
            }

            BarcodeLabelTemplate.DETAIL_INFO_BARCODE -> {
                // Seperti contoh Brand / Product / Made In + Barcode 1D
                val lPaint = Paint(subPaint).apply {
                    textAlign = Paint.Align.LEFT
                    textSize = (h * 0.105f).coerceAtLeast(5.5f)
                }
                val rPaint = Paint(titlePaint).apply {
                    textAlign = Paint.Align.RIGHT
                    textSize = (h * 0.105f).coerceAtLeast(5.5f)
                }
                val rowStep = h * 0.135f
                var y = padY + lPaint.textSize * 0.9f

                if (config.showStoreName) {
                    canvas.drawText("Toko :", padX, y, lPaint)
                    canvas.drawText(trimTextToWidth(rPaint, safeStore, innerW * 0.68f), w - padX, y, rPaint)
                    y += rowStep
                }
                canvas.drawText("Produk :", padX, y, lPaint)
                canvas.drawText(trimTextToWidth(rPaint, product.name, innerW * 0.68f), w - padX, y, rPaint)
                y += rowStep

                val thirdLabel = if (expStr.isNotBlank()) "Exp :" else if (config.showPrice) "Harga :" else "Kat :"
                val thirdVal = if (expStr.isNotBlank()) expStr.removePrefix("Exp. ") else if (config.showPrice) priceStr else product.category
                canvas.drawText(thirdLabel, padX, y, lPaint)
                canvas.drawText(trimTextToWidth(rPaint, thirdVal, innerW * 0.68f), w - padX, y, rPaint)

                val bcTop = y + h * 0.055f
                val bcH = (h - padY - h * 0.13f - bcTop).coerceAtLeast(h * 0.22f)
                val bcBmp = generateMatrixBitmap(code, BarcodeFormat.CODE_128, (innerW * 2.2f).roundToInt(), (bcH * 2.2f).roundToInt())
                if (bcBmp != null) {
                    canvas.drawBitmap(bcBmp, null, RectF(padX, bcTop, w - padX, bcTop + bcH), Paint(Paint.FILTER_BITMAP_FLAG))
                    bcBmp.recycle()
                }

                fitTextSize(monoPaint, code, innerW, h * 0.105f, h * 0.068f)
                canvas.drawText(code, w / 2f, h - padY * 0.5f, monoPaint)
            }

            BarcodeLabelTemplate.HYBRID_QR_BARCODE -> {
                // Seperti contoh QR Kiri + Barcode 1D Kanan + kode & info bawah
                val qrSize = (minOf(innerH * 0.72f, innerW * 0.30f)).coerceAtLeast(22f)
                val qrTop = padY + innerH * 0.04f
                val qrBmp = generateMatrixBitmap(code, BarcodeFormat.QR_CODE, (qrSize * 3f).roundToInt(), (qrSize * 3f).roundToInt())
                if (qrBmp != null) {
                    canvas.drawBitmap(qrBmp, null, RectF(padX, qrTop, padX + qrSize, qrTop + qrSize), Paint(Paint.FILTER_BITMAP_FLAG))
                    qrBmp.recycle()
                }

                val rightLeft = padX + qrSize + w * 0.04f
                val rightW = (w - padX - rightLeft).coerceAtLeast(24f)
                val bcH = qrSize * 0.72f
                val bcBmp = generateMatrixBitmap(code, BarcodeFormat.CODE_128, (rightW * 2.2f).roundToInt(), (bcH * 2.2f).roundToInt())
                if (bcBmp != null) {
                    canvas.drawBitmap(bcBmp, null, RectF(rightLeft, qrTop, w - padX, qrTop + bcH), Paint(Paint.FILTER_BITMAP_FLAG))
                    bcBmp.recycle()
                }

                fitTextSize(monoPaint, code, rightW, h * 0.105f, h * 0.065f)
                canvas.drawText(code, rightLeft + rightW / 2f, qrTop + qrSize - 1f, monoPaint)

                // Baris bawah: Nama Produk • Harga
                val bottomInfo = buildString {
                    append(product.name)
                    if (config.showPrice) append(" • $priceStr")
                    if (expStr.isNotBlank()) append(" • $expStr")
                }
                fitTextSize(subPaint, bottomInfo, innerW, h * 0.11f, h * 0.07f)
                subPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                canvas.drawText(trimTextToWidth(subPaint, bottomInfo, innerW), w / 2f, h - padY * 0.55f, subPaint)
            }
        }

        canvas.restore()
    }

    fun generateBatchPdf(
        context: Context,
        labelQueue: List<ProductEntity>,
        storeName: String,
        config: BarcodeStudioConfig,
        fileBaseName: String
    ): File? {
        if (labelQueue.isEmpty()) return null
        val document = PdfDocument()
        // 1 mm = 72 / 25.4 pt ≈ 2.83465 pt
        val mmToPt = 72f / 25.4f
        val pageW = (config.activePageW * mmToPt).roundToInt().coerceAtLeast(72)
        val pageH = (config.activePageH * mmToPt).roundToInt().coerceAtLeast(36)
        val labelW = config.activeLabelW * mmToPt
        val labelH = config.activeLabelH * mmToPt
        val marginX = config.activeMarginX * mmToPt
        val marginY = config.activeMarginY * mmToPt
        val gapX = config.activeGapX * mmToPt
        val gapY = config.activeGapY * mmToPt

        val cols = config.activeCols
        val rows = config.activeRows
        val perPage = cols * rows
        val totalPages = ((labelQueue.size + perPage - 1) / perPage).coerceAtLeast(1)

        var idx = 0
        for (pageNum in 1..totalPages) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(AndroidColor.WHITE)

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if (idx >= labelQueue.size) break
                    val prod = labelQueue[idx++]
                    val left = marginX + c * (labelW + gapX)
                    val top = marginY + r * (labelH + gapY)
                    drawLabelOnCanvas(
                        canvas = canvas,
                        bounds = RectF(left, top, left + labelW, top + labelH),
                        product = prod,
                        storeName = storeName,
                        config = config
                    )
                }
            }
            document.finishPage(page)
        }

        val outDir = File(context.getExternalFilesDir(null), "barcodes")
        outDir.mkdirs()
        val safeName = fileBaseName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(42)
        val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        val pdfFile = File(outDir, "${safeName}_${ts}.pdf")

        return try {
            FileOutputStream(pdfFile).use { stream ->
                document.writeTo(stream)
            }
            document.close()
            pdfFile
        } catch (e: Exception) {
            e.printStackTrace()
            document.close()
            null
        }
    }

    fun copyPdfToDownloads(context: Context, sourceFile: File): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ZoKas_Barcode")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    "Downloads/ZoKas_Barcode/${sourceFile.name}"
                } else null
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ZoKas_Barcode")
                dir.mkdirs()
                val dst = File(dir, sourceFile.name)
                sourceFile.copyTo(dst, overwrite = true)
                dst.absolutePath
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun saveSingleJpgToGallery(context: Context, product: ProductEntity, storeName: String, config: BarcodeStudioConfig): Boolean {
        return try {
            val ratio = (config.activeLabelW / config.activeLabelH).coerceIn(0.6f, 3.2f)
            val wPx = 960
            val hPx = (wPx / ratio).roundToInt().coerceIn(300, 960)
            val bmp = renderLabelBitmap(product, storeName, config, wPx, hPx)
            val fileName = "Barcode_${product.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24)}_${System.currentTimeMillis()}.jpg"
            val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ZoKas_Barcode")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 96, out)
                    }
                    true
                } else false
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "ZoKas_Barcode")
                dir.mkdirs()
                FileOutputStream(File(dir, fileName)).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 96, out)
                }
                true
            }
            bmp.recycle()
            saved
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun sharePdfFile(context: Context, pdfFile: File) {
        try {
            val authority = "${context.packageName}.fileprovider"
            val uri: Uri = FileProvider.getUriForFile(context, authority, pdfFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "Label Barcode Siap Print (${pdfFile.name})")
                clipData = ClipData.newRawUri("BarcodePDF", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Cetak / Bagikan PDF Barcode...")
                .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membagikan PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    suspend fun printThermalLabels(
        context: Context,
        settingsManager: SettingsManager,
        labelQueue: List<ProductEntity>,
        storeName: String,
        config: BarcodeStudioConfig
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val mac = settingsManager.printerMacAddress
        if (mac.isNullOrBlank()) {
            return@withContext false to "Printer Bluetooth belum diatur di Pengaturan."
        }
        try {
            val printerManager = BluetoothPrinterManager(context)
            val printerCfg = PrinterUpgradePrefs.load(context)
            val targetWidthPx = if (printerCfg.paperSize == PrinterPaperSize.MM_80) 512 else 384
            val ratio = (config.activeLabelW / config.activeLabelH).coerceIn(0.8f, 3.0f)
            val targetHeightPx = (targetWidthPx / ratio).roundToInt().coerceIn(140, 360)

            val out = ByteArrayOutputStream()
            out.write(EscPosCommands.INIT)

            val maxThermalCount = labelQueue.take(30)
            maxThermalCount.forEach { prod ->
                val bmp = renderLabelBitmap(prod, storeName, config, targetWidthPx, targetHeightPx)
                out.write(EscPosCommands.ALIGN_CENTER)
                out.write(EscPosCommands.printImage(bmp))
                out.write(byteArrayOf(0x0A, 0x0A))
                bmp.recycle()
            }
            val feed = printerCfg.feedLines.coerceIn(2, 6)
            out.write(byteArrayOf(0x1B, 0x64, feed.toByte()))
            if (printerCfg.autoCutPaper) {
                out.write(EscPosCommands.CUT_PAPER)
            }
            val ok = printerManager.printData(mac, out.toByteArray())
            if (ok) true to "Berhasil mengirim ${maxThermalCount.size} label ke printer!"
            else false to "Gagal mengirim data ke printer ($mac)."
        } catch (e: Exception) {
            false to "Error cetak thermal: ${e.message}"
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeLabelStudioDialog(
    products: List<ProductEntity>,
    singleProduct: ProductEntity? = null,
    storeName: String,
    settingsManager: SettingsManager,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(BarcodeStudioPrefs.load(context)) }
    var selectedPaperCat by remember { mutableStateOf(config.paperPreset.category) }
    var copyMode by remember {
        mutableStateOf(
            if (singleProduct != null) BarcodeBatchCopyMode.FILL_ONE_PAGE
            else BarcodeBatchCopyMode.ONE_PER_PRODUCT
        )
    }
    var fixedCopyCount by remember { mutableStateOf(if (singleProduct != null) 12 else 1) }
    var isProcessing by remember { mutableStateOf(false) }

    // Input teks untuk Mode Kustom
    var cPageWText by remember { mutableStateOf(config.customPageW.toInt().toString()) }
    var cPageHText by remember { mutableStateOf(config.customPageH.toInt().toString()) }
    var cLabelWText by remember { mutableStateOf(config.customLabelW.toInt().toString()) }
    var cLabelHText by remember { mutableStateOf(config.customLabelH.toInt().toString()) }
    var cColsText by remember { mutableStateOf(config.customCols.toString()) }
    var cRowsText by remember { mutableStateOf(config.customRows.toString()) }
    var cMarginXText by remember { mutableStateOf(config.customMarginX.toInt().toString()) }
    var cMarginYText by remember { mutableStateOf(config.customMarginY.toInt().toString()) }
    var cGapXText by remember { mutableStateOf(config.customGapX.toInt().toString()) }
    var cGapYText by remember { mutableStateOf(config.customGapY.toInt().toString()) }

    fun updateConfig(next: BarcodeStudioConfig) {
        config = next
        BarcodeStudioPrefs.save(context, next)
    }

    val eligibleProducts = remember(products, singleProduct, config.onlyProductsWithBarcode) {
        if (singleProduct != null) {
            listOf(singleProduct)
        } else {
            val base = products.filter { !it.isService }
            if (config.onlyProductsWithBarcode) base.filter { BarcodeLabelRenderer.hasBarcodeOrSku(it) }
            else base
        }
    }

    val labelQueue = remember(eligibleProducts, copyMode, fixedCopyCount, config.labelsPerPage) {
        val list = mutableListOf<ProductEntity>()
        when (copyMode) {
            BarcodeBatchCopyMode.ONE_PER_PRODUCT -> list.addAll(eligibleProducts)
            BarcodeBatchCopyMode.BY_STOCK -> {
                eligibleProducts.forEach { prod ->
                    val qty = prod.stock.coerceIn(1, 100)
                    repeat(qty) { list.add(prod) }
                }
            }
            BarcodeBatchCopyMode.FIXED_COUNT -> {
                val n = fixedCopyCount.coerceIn(1, 200)
                eligibleProducts.forEach { prod ->
                    repeat(n) { list.add(prod) }
                }
            }
            BarcodeBatchCopyMode.FILL_ONE_PAGE -> {
                if (eligibleProducts.isNotEmpty()) {
                    val target = config.labelsPerPage.coerceAtLeast(1)
                    var i = 0
                    while (list.size < target) {
                        list.add(eligibleProducts[i % eligibleProducts.size])
                        i++
                    }
                }
            }
        }
        list
    }

    val previewProduct = remember(eligibleProducts, singleProduct, products) {
        singleProduct ?: eligibleProducts.firstOrNull() ?: products.firstOrNull()
    }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, previewProduct, config, storeName) {
        value = withContext(Dispatchers.Default) {
            previewProduct?.let { prod ->
                val ratio = (config.activeLabelW / config.activeLabelH).coerceIn(0.8f, 3.0f)
                val wPx = 680
                val hPx = (wPx / ratio).roundToInt().coerceIn(220, 480)
                BarcodeLabelRenderer.renderLabelBitmap(prod, storeName, config, wPx, hPx)
            }
        }
    }

    val totalPages = remember(labelQueue.size, config.labelsPerPage) {
        if (labelQueue.isEmpty()) 0 else ((labelQueue.size + config.labelsPerPage - 1) / config.labelsPerPage)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (singleProduct != null) "Studio Label Barcode" else "Cetak / Download Barcode Massal",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${eligibleProducts.size} produk • ${labelQueue.size} label • $totalPages halaman",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Tutup", fontWeight = FontWeight.Bold)
                    }
                }

                // Body Scrollable
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Live Preview Kartu Label
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Pratinjau Label (${config.activeLabelW.toInt()}x${config.activeLabelH.toInt()} mm • ${config.template.title})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap!!.asImageBitmap(),
                                    contentDescription = "Preview Label Barcode",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 95.dp, max = 165.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Text(
                                    text = "Tidak ada produk ber-barcode yang cocok.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(vertical = 20.dp)
                                )
                            }
                        }
                    }

                    // 2. Pilihan Model / Template Barcode
                    Text("1. Model Label Barcode", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BarcodeLabelTemplate.entries.forEach { tpl ->
                            val active = config.template == tpl
                            FilterChip(
                                selected = active,
                                onClick = { updateConfig(config.copy(template = tpl)) },
                                label = {
                                    Text(
                                        text = tpl.title,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                    Text(config.template.subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    // 3. Elemen yang Ditampilkan
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = config.showPrice,
                            onClick = { updateConfig(config.copy(showPrice = !config.showPrice)) },
                            label = { Text("Harga", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = config.showStoreName,
                            onClick = { updateConfig(config.copy(showStoreName = !config.showStoreName)) },
                            label = { Text("Nama Toko", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = config.showExpiry,
                            onClick = { updateConfig(config.copy(showExpiry = !config.showExpiry)) },
                            label = { Text("Exp. Date", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = config.showCutBorder,
                            onClick = { updateConfig(config.copy(showCutBorder = !config.showCutBorder)) },
                            label = { Text("Garis Potong", fontSize = 11.sp) }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 4. Pilihan Jenis & Ukuran Kertas Stiker
                    Text("2. Jenis & Ukuran Kertas Stiker", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BarcodePaperCategory.entries.forEach { cat ->
                            val active = selectedPaperCat == cat
                            FilterChip(
                                selected = active,
                                onClick = {
                                    selectedPaperCat = cat
                                    val firstInCat = BarcodePaperPreset.entries.first { it.category == cat }
                                    updateConfig(config.copy(paperPreset = firstInCat, showCutBorder = firstInCat.defaultCutLines))
                                },
                                label = { Text(cat.label, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
                            )
                        }
                    }

                    val presetsInCategory = remember(selectedPaperCat) {
                        BarcodePaperPreset.entries.filter { it.category == selectedPaperCat }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetsInCategory.forEach { preset ->
                            val active = config.paperPreset == preset
                            OutlinedButton(
                                onClick = {
                                    updateConfig(config.copy(paperPreset = preset, showCutBorder = preset.defaultCutLines))
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                                    contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    Text(preset.title, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(preset.desc, fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }

                    // Input Kustom jika memilih Kustom
                    if (config.paperPreset == BarcodePaperPreset.CUSTOM) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Pengaturan Ukuran Kustom (satuan mm)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = cPageWText,
                                        onValueChange = { v ->
                                            cPageWText = v.filter { it.isDigit() }
                                            cPageWText.toFloatOrNull()?.let { updateConfig(config.copy(customPageW = it)) }
                                        },
                                        label = { Text("Lebar Kertas", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cPageHText,
                                        onValueChange = { v ->
                                            cPageHText = v.filter { it.isDigit() }
                                            cPageHText.toFloatOrNull()?.let { updateConfig(config.copy(customPageH = it)) }
                                        },
                                        label = { Text("Tinggi Kertas", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = cLabelWText,
                                        onValueChange = { v ->
                                            cLabelWText = v.filter { it.isDigit() }
                                            cLabelWText.toFloatOrNull()?.let { updateConfig(config.copy(customLabelW = it)) }
                                        },
                                        label = { Text("Lebar Label", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cLabelHText,
                                        onValueChange = { v ->
                                            cLabelHText = v.filter { it.isDigit() }
                                            cLabelHText.toFloatOrNull()?.let { updateConfig(config.copy(customLabelH = it)) }
                                        },
                                        label = { Text("Tinggi Label", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = cColsText,
                                        onValueChange = { v ->
                                            cColsText = v.filter { it.isDigit() }
                                            cColsText.toIntOrNull()?.let { updateConfig(config.copy(customCols = it)) }
                                        },
                                        label = { Text("Kolom", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cRowsText,
                                        onValueChange = { v ->
                                            cRowsText = v.filter { it.isDigit() }
                                            cRowsText.toIntOrNull()?.let { updateConfig(config.copy(customRows = it)) }
                                        },
                                        label = { Text("Baris", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = cMarginXText,
                                        onValueChange = { v ->
                                            cMarginXText = v.filter { it.isDigit() }
                                            cMarginXText.toFloatOrNull()?.let { updateConfig(config.copy(customMarginX = it)) }
                                        },
                                        label = { Text("Margin X", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cMarginYText,
                                        onValueChange = { v ->
                                            cMarginYText = v.filter { it.isDigit() }
                                            cMarginYText.toFloatOrNull()?.let { updateConfig(config.copy(customMarginY = it)) }
                                        },
                                        label = { Text("Margin Y", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cGapXText,
                                        onValueChange = { v ->
                                            cGapXText = v.filter { it.isDigit() }
                                            cGapXText.toFloatOrNull()?.let { updateConfig(config.copy(customGapX = it)) }
                                        },
                                        label = { Text("Jarak X", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = cGapYText,
                                        onValueChange = { v ->
                                            cGapYText = v.filter { it.isDigit() }
                                            cGapYText.toFloatOrNull()?.let { updateConfig(config.copy(customGapY = it)) }
                                        },
                                        label = { Text("Jarak Y", fontSize = 10.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 5. Jumlah Cetak & Filter Massal
                    Text("3. Jumlah Label yang Dicetak", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    if (singleProduct == null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { updateConfig(config.copy(onlyProductsWithBarcode = !config.onlyProductsWithBarcode)) },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Hanya produk yang punya barcode/SKU", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Matikan jika ingin menyertakan semua produk (kode otomatis)", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = config.onlyProductsWithBarcode,
                                onCheckedChange = { updateConfig(config.copy(onlyProductsWithBarcode = it)) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BarcodeBatchCopyMode.entries.forEach { m ->
                            val active = copyMode == m
                            FilterChip(
                                selected = active,
                                onClick = { copyMode = m },
                                label = { Text(m.label, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal) }
                            )
                        }
                    }

                    if (copyMode == BarcodeBatchCopyMode.FIXED_COUNT) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Jumlah copy per produk: $fixedCopyCount label", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { fixedCopyCount = (fixedCopyCount - 1).coerceAtLeast(1) },
                                    modifier = Modifier.size(34.dp),
                                    contentPadding = PaddingValues(0.dp),
                                    shape = RoundedCornerShape(6.dp)
                                ) { Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                OutlinedButton(
                                    onClick = { fixedCopyCount = (fixedCopyCount + 1).coerceAtMost(200) },
                                    modifier = Modifier.size(34.dp),
                                    contentPadding = PaddingValues(0.dp),
                                    shape = RoundedCornerShape(6.dp)
                                ) { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                }

                // Bottom Action Bar
                Surface(
                    tonalElevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (labelQueue.isEmpty() || isProcessing) return@Button
                                    isProcessing = true
                                    scope.launch {
                                        val fileName = if (singleProduct != null) "Barcode_${singleProduct.name}" else "Batch_Barcode_${config.paperPreset.key}"
                                        val pdf = withContext(Dispatchers.IO) {
                                            BarcodeLabelRenderer.generateBatchPdf(context, labelQueue, storeName, config, fileName)
                                        }
                                        val savedPath = if (pdf != null) {
                                            withContext(Dispatchers.IO) { BarcodeLabelRenderer.copyPdfToDownloads(context, pdf) }
                                        } else null
                                        isProcessing = false
                                        if (savedPath != null) {
                                            Toast.makeText(context, "PDF tersimpan di $savedPath", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(context, "Gagal menyimpan PDF barcode.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = labelQueue.isNotEmpty() && !isProcessing,
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isProcessing) "Memproses..." else "Download PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (labelQueue.isEmpty() || isProcessing) return@OutlinedButton
                                    isProcessing = true
                                    scope.launch {
                                        val fileName = if (singleProduct != null) "Barcode_${singleProduct.name}" else "Batch_Barcode_${config.paperPreset.key}"
                                        val pdf = withContext(Dispatchers.IO) {
                                            BarcodeLabelRenderer.generateBatchPdf(context, labelQueue, storeName, config, fileName)
                                        }
                                        isProcessing = false
                                        if (pdf != null) {
                                            BarcodeLabelRenderer.sharePdfFile(context, pdf)
                                        } else {
                                            Toast.makeText(context, "Gagal membuat PDF.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                enabled = labelQueue.isNotEmpty() && !isProcessing,
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Bagikan / Print", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val target = previewProduct ?: return@OutlinedButton
                                    isProcessing = true
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            BarcodeLabelRenderer.saveSingleJpgToGallery(context, target, storeName, config)
                                        }
                                        isProcessing = false
                                        Toast.makeText(
                                            context,
                                            if (ok) "Gambar JPG label tersimpan di Galeri (Pictures/ZoKas_Barcode)" else "Gagal menyimpan JPG.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                enabled = previewProduct != null && !isProcessing,
                                modifier = Modifier.weight(1f).height(38.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Simpan JPG", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    if (labelQueue.isEmpty() || isProcessing) return@Button
                                    isProcessing = true
                                    scope.launch {
                                        val (_, msg) = BarcodeLabelRenderer.printThermalLabels(
                                            context = context,
                                            settingsManager = settingsManager,
                                            labelQueue = labelQueue,
                                            storeName = storeName,
                                            config = config
                                        )
                                        isProcessing = false
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                },
                                enabled = labelQueue.isNotEmpty() && !isProcessing,
                                modifier = Modifier.weight(1f).height(38.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cetak Thermal", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
