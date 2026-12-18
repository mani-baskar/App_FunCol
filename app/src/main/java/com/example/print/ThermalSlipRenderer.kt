package com.example.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.format.IndianFormatters
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.pow

enum class DitherMode(val label: String) {
    THRESHOLD("Threshold"),
    ORDERED("Ordered 4×4"),
    FLOYD_STEINBERG("Floyd–Steinberg"),
    ATKINSON("Atkinson (Portrait)")
}

data class SlipRenderSpec(
    val eventName: String,
    val humanEventId: String,
    val receiptNumber: String,
    val guestName: String,
    val town: String,
    val confirmedAmountPaise: Long,
    val nonMoneySummary: String,
    val templateType: String, // SERIAL_ONLY, KEEPSAKE, ACKNOWLEDGEMENT
    val coupleNames: String,
    val dateLine: String,
    val wishTamil: String,
    val wishEnglish: String,
    val showAmount: Boolean,
    val showQr: Boolean,
    val isCopy: Boolean,
    val photoPath: String? = null,
    val ditherMode: DitherMode = DitherMode.ATKINSON,
    val brightness: Float = 0.05f,
    val contrast: Float = 1.05f,
    val gamma: Float = 1.0f,
    val blackThreshold: Int = 135,
    val widthDots: Int = 384
) {
    companion object {
        fun fromSnapshotJson(json: String): SlipRenderSpec {
            val o = JSONObject(json)
            val mode = runCatching { DitherMode.valueOf(o.optString("ditherMode", "ATKINSON")) }
                .getOrDefault(DitherMode.ATKINSON)
            return SlipRenderSpec(
                eventName = o.optString("eventName", "FunCol Event"),
                humanEventId = o.optString("humanEventId", ""),
                receiptNumber = o.optString("receiptNumber", "A-0001"),
                guestName = o.optString("guestName", "Guest"),
                town = o.optString("town", ""),
                confirmedAmountPaise = o.optLong("confirmedAmountPaise", 0L),
                nonMoneySummary = o.optString("nonMoneySummary", ""),
                templateType = o.optString("templateType", "KEEPSAKE"),
                coupleNames = o.optString("coupleNames", "Kavya & Arjun"),
                dateLine = o.optString("dateLine", "18 Dec 2026"),
                wishTamil = o.optString("wishTamil", "உங்கள் அன்புக்கும் வாழ்த்துகளுக்கும் நன்றி!"),
                wishEnglish = o.optString("wishEnglish", "With love from our family"),
                showAmount = o.optBoolean("showAmount", false),
                showQr = o.optBoolean("showQr", false),
                isCopy = o.optBoolean("isCopy", false),
                photoPath = o.optString("photoPath").ifBlank { null },
                ditherMode = mode,
                brightness = o.optDouble("brightness", 0.05).toFloat(),
                contrast = o.optDouble("contrast", 1.05).toFloat(),
                gamma = o.optDouble("gamma", 1.0).toFloat(),
                blackThreshold = o.optInt("blackThreshold", 135)
            )
        }
    }
}

/**
 * Renders exact 384-dot wide 58mm monochrome thermal slips with separate photo dithering
 * and crisp shaped Tamil/English typography, plus calibration strips and ESC/POS GS v 0 encoding.
 */
object ThermalSlipRenderer {

    fun renderSlipBitmap(context: Context, spec: SlipRenderSpec): Bitmap {
        val width = spec.widthDots.coerceIn(256, 576)
        val tamilTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.noto_sans_tamil)
        }.getOrNull() ?: Typeface.DEFAULT

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 26f
            typeface = Typeface.create(tamilTypeface, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 20f
            typeface = tamilTypeface
            textAlign = Paint.Align.LEFT
        }
        val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 21f
            typeface = Typeface.create(tamilTypeface, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val serialPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (spec.templateType == "SERIAL_ONLY") 56f else 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }

        // Compute dynamic height
        val photoHeight = if (spec.templateType == "KEEPSAKE") 180 else 0
        val estimatedHeight = when (spec.templateType) {
            "SERIAL_ONLY" -> 210
            "KEEPSAKE" -> photoHeight + 290
            else -> 360
        }

        val bitmap = Bitmap.createBitmap(width, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        var y = 20f
        if (spec.isCopy) {
            val copyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            canvas.drawRect(16f, y - 16f, width - 16f, y + 8f, linePaint)
            canvas.drawText("*** COPY · REPRINT ***", width / 2f, y + 2f, copyPaint)
            y += 28f
        }

        when (spec.templateType) {
            "SERIAL_ONLY" -> {
                val initials = spec.eventName.split(" ")
                    .filter { it.isNotBlank() }
                    .take(3)
                    .joinToString("") { it.first().uppercase() }
                canvas.drawText(initials, width / 2f, y + 18f, boldBodyPaint)
                y += 42f
                canvas.drawLine(24f, y, width - 24f, y, linePaint)
                y += 66f
                canvas.drawText(spec.receiptNumber, width / 2f, y, serialPaint)
                y += 28f
                canvas.drawLine(24f, y, width - 24f, y, linePaint)
                y += 24f
                canvas.drawText("FunCol · Private Serial Slip", width / 2f, y, boldBodyPaint.apply { textSize = 16f })
            }

            "KEEPSAKE" -> {
                val photoBmp = loadAndDitherPortrait(spec, width - 64, photoHeight)
                if (photoBmp != null) {
                    canvas.drawBitmap(photoBmp, 32f, y, null)
                } else {
                    // Draw a clean ornamental celebration medallion when no photo is picked
                    drawCelebrationMedallion(canvas, width / 2f, y + photoHeight / 2f, 66f)
                }
                y += photoHeight + 26f
                y = drawWrappedCentered(canvas, "${spec.coupleNames} · ${spec.dateLine}", titlePaint.apply { textSize = 22f }, width - 24, y)
                y += 10f
                y = drawWrappedCentered(canvas, spec.wishTamil, boldBodyPaint.apply { textSize = 19f }, width - 24, y)
                y += 8f
                y = drawWrappedCentered(canvas, "${spec.wishEnglish} · ${spec.receiptNumber}", bodyPaint.apply { textAlign = Paint.Align.CENTER; textSize = 17f }, width - 24, y)
                y += 12f
                canvas.drawLine(28f, y, width - 28f, y, linePaint)
            }

            else -> { // ACKNOWLEDGEMENT
                y = drawWrappedCentered(canvas, spec.eventName, titlePaint.apply { textSize = 21f }, width - 24, y)
                y += 8f
                canvas.drawText("${spec.dateLine}  |  ${spec.receiptNumber}", width / 2f, y + 16f, boldBodyPaint.apply { textSize = 18f })
                y += 28f
                canvas.drawLine(18f, y, width - 18f, y, linePaint)
                y += 24f
                bodyPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("Guest: ${spec.guestName}", 20f, y, bodyPaint)
                y += 26f
                if (spec.town.isNotBlank()) {
                    canvas.drawText("Town: ${spec.town}", 20f, y, bodyPaint)
                    y += 26f
                }
                if (spec.showAmount && spec.confirmedAmountPaise > 0L) {
                    canvas.drawText(
                        "Confirmed: ${IndianFormatters.formatRupees(spec.confirmedAmountPaise)}",
                        20f,
                        y,
                        boldBodyPaint.apply { textAlign = Paint.Align.LEFT; textSize = 21f }
                    )
                    y += 28f
                }
                if (spec.nonMoneySummary.isNotBlank()) {
                    canvas.drawText("Items: ${spec.nonMoneySummary}", 20f, y, bodyPaint)
                    y += 26f
                }
                canvas.drawLine(18f, y, width - 18f, y, linePaint)
                y += 26f
                y = drawWrappedCentered(canvas, spec.wishTamil, boldBodyPaint.apply { textAlign = Paint.Align.CENTER; textSize = 17f }, width - 24, y)
                y += 6f
                y = drawWrappedCentered(canvas, spec.wishEnglish, bodyPaint.apply { textAlign = Paint.Align.CENTER; textSize = 16f }, width - 24, y)
            }
        }

        val finalHeight = (y.toInt() + 28).coerceIn(180, estimatedHeight)
        return Bitmap.createBitmap(bitmap, 0, 0, width, finalHeight)
    }

    /**
     * Calibration strip per spec §7: 10%, 25%, 50%, 75% tonal patterns, fine lines, and gradient face test
     * to diagnose dark patches in light tones on 58mm thermal paper.
     */
    fun renderCalibrationStrip(widthDots: Int = 384, mode: DitherMode = DitherMode.ATKINSON): Bitmap {
        val height = 220
        val bmp = Bitmap.createBitmap(widthDots, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 16f
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        canvas.drawText("FunCol 58mm Calibration (${widthDots}d · ${mode.label})", 12f, 22f, textPaint)

        // 4 tone blocks: 10%, 25%, 50%, 75% greyscale -> dithered to exact monochrome dots
        val tones = listOf(0.90f to "10%", 0.75f to "25%", 0.50f to "50%", 0.25f to "75%")
        val blockW = (widthDots - 40) / 4
        tones.forEachIndexed { idx, (lum, label) ->
            val rawTone = Bitmap.createBitmap(blockW - 8, 60, Bitmap.Config.ARGB_8888)
            val v = (lum * 255).toInt().coerceIn(0, 255)
            rawTone.eraseColor(Color.rgb(v, v, v))
            val dithered = ditherToMonochrome(rawTone, mode, 0f, 1f, 1f, 128)
            val left = 20 + idx * blockW
            canvas.drawBitmap(dithered, left.toFloat(), 36f, null)
            canvas.drawText(label, left + 12f, 114f, textPaint)
        }

        // Fine line resolution check (1px, 2px, 3px)
        val linePaint = Paint().apply { color = Color.BLACK }
        linePaint.strokeWidth = 1f
        canvas.drawLine(20f, 134f, widthDots - 20f, 134f, linePaint)
        linePaint.strokeWidth = 2f
        canvas.drawLine(20f, 144f, widthDots - 20f, 144f, linePaint)
        linePaint.strokeWidth = 3f
        canvas.drawLine(20f, 156f, widthDots - 20f, 156f, linePaint)

        // Smooth skin-tone highlight gradient strip (detects light-tone dark patches)
        val gradW = widthDots - 40
        val gradRaw = Bitmap.createBitmap(gradW, 34, Bitmap.Config.ARGB_8888)
        for (x in 0 until gradW) {
            val l = (245 - (x * 160 / gradW)).coerceIn(60, 250)
            val c = Color.rgb(l, l, l)
            for (y in 0 until 34) gradRaw.setPixel(x, y, c)
        }
        val gradDithered = ditherToMonochrome(gradRaw, mode, 0f, 1f, 1f, 132)
        canvas.drawBitmap(gradDithered, 20f, 170f, null)
        return bmp
    }

    private fun loadAndDitherPortrait(spec: SlipRenderSpec, targetW: Int, targetH: Int): Bitmap? {
        val path = spec.photoPath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        val scaled = centerCropScale(decoded, targetW, targetH)
        return ditherToMonochrome(
            source = scaled,
            mode = spec.ditherMode,
            brightness = spec.brightness,
            contrast = spec.contrast,
            gamma = spec.gamma,
            threshold = spec.blackThreshold
        )
    }

    private fun centerCropScale(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scale = maxOf(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val dw = src.width * scale
        val dh = src.height * scale
        val left = (targetW - dw) / 2f
        val top = (targetH - dh) / 2f
        canvas.drawBitmap(src, null, RectF(left, top, left + dw, top + dh), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun ditherToMonochrome(
        source: Bitmap,
        mode: DitherMode,
        brightness: Float,
        contrast: Float,
        gamma: Float,
        threshold: Int
    ): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val lum = FloatArray(w * h)
        val safeGamma = gamma.coerceIn(0.4f, 2.5f)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            var v = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            v = v.coerceIn(0f, 1f).pow(1f / safeGamma)
            v = ((v - 0.5f) * contrast + 0.5f + brightness).coerceIn(0f, 1f)
            lum[i] = v * 255f
        }

        val outPixels = IntArray(w * h)
        val thresh = threshold.coerceIn(40, 220).toFloat()

        when (mode) {
            DitherMode.THRESHOLD -> {
                for (i in lum.indices) {
                    outPixels[i] = if (lum[i] < thresh) Color.BLACK else Color.WHITE
                }
            }

            DitherMode.ORDERED -> {
                val bayer = arrayOf(
                    intArrayOf(0, 8, 2, 10),
                    intArrayOf(12, 4, 14, 6),
                    intArrayOf(3, 11, 1, 9),
                    intArrayOf(15, 7, 13, 5)
                )
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val idx = y * w + x
                        val matrixVal = (bayer[y and 3][x and 3] + 0.5f) * (255f / 16f)
                        val adjThresh = (matrixVal + (thresh - 128f))
                        outPixels[idx] = if (lum[idx] < adjThresh) Color.BLACK else Color.WHITE
                    }
                }
            }

            DitherMode.FLOYD_STEINBERG -> {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val idx = y * w + x
                        val old = lum[idx]
                        val next = if (old < thresh) 0f else 255f
                        outPixels[idx] = if (next == 0f) Color.BLACK else Color.WHITE
                        val err = old - next
                        if (x + 1 < w) lum[idx + 1] += err * 7f / 16f
                        if (y + 1 < h) {
                            if (x - 1 >= 0) lum[idx + w - 1] += err * 3f / 16f
                            lum[idx + w] += err * 5f / 16f
                            if (x + 1 < w) lum[idx + w + 1] += err * 1f / 16f
                        }
                    }
                }
            }

            DitherMode.ATKINSON -> {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val idx = y * w + x
                        val old = lum[idx]
                        val next = if (old < thresh) 0f else 255f
                        outPixels[idx] = if (next == 0f) Color.BLACK else Color.WHITE
                        val err = (old - next) / 8f
                        if (x + 1 < w) lum[idx + 1] += err
                        if (x + 2 < w) lum[idx + 2] += err
                        if (y + 1 < h) {
                            if (x - 1 >= 0) lum[idx + w - 1] += err
                            lum[idx + w] += err
                            if (x + 1 < w) lum[idx + w + 1] += err
                        }
                        if (y + 2 < h) {
                            lum[idx + 2 * w] += err
                        }
                    }
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(outPixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Converts a 1-bit monochrome Bitmap into ESC/POS GS v 0 raster graphics bytes ready for a 58mm thermal printer.
     */
    fun encodeEscPosRaster(bitmap: Bitmap, feedLines: Int = 4): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val bytesPerRow = (w + 7) / 8
        val out = ByteArrayOutputStream()
        // ESC @ (Initialize printer)
        out.write(byteArrayOf(0x1B, 0x40))
        // GS v 0 m xL xH yL yH
        out.write(
            byteArrayOf(
                0x1D, 0x76, 0x30, 0x00,
                (bytesPerRow and 0xFF).toByte(),
                ((bytesPerRow shr 8) and 0xFF).toByte(),
                (h and 0xFF).toByte(),
                ((h shr 8) and 0xFF).toByte()
            )
        )
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (byteX in 0 until bytesPerRow) {
                var b = 0
                for (bit in 0 until 8) {
                    val x = byteX * 8 + bit
                    if (x < w) {
                        val c = pixels[y * w + x]
                        val lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
                        if (lum < 128) {
                            b = b or (1 shl (7 - bit))
                        }
                    }
                }
                out.write(b)
            }
        }
        // Feed lines after receipt
        repeat(feedLines.coerceIn(1, 8)) { out.write(0x0A) }
        return out.toByteArray()
    }

    private fun drawWrappedCentered(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        maxWidth: Int,
        startY: Float
    ): Float {
        if (text.isBlank()) return startY
        val centeredPaint = TextPaint(paint).apply { textAlign = Paint.Align.LEFT }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, centeredPaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(2f, 1.05f)
            .build()
        canvas.save()
        canvas.translate((canvas.width - maxWidth) / 2f, startY)
        layout.draw(canvas)
        canvas.restore()
        return startY + layout.height
    }

    private fun drawCelebrationMedallion(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawCircle(cx, cy, radius, stroke)
        canvas.drawCircle(cx, cy, radius - 9f, stroke.apply { strokeWidth = 1.5f })
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f
            typeface = Typeface.SERIF
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        val bounds = Rect()
        text.getTextBounds("★", 0, 1, bounds)
        canvas.drawText("★", cx, cy + bounds.height() / 2f, text)
    }
}
