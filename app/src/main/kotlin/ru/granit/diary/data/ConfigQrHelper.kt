package ru.granit.diary.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.granit.diary.core.storage.prefs.UserPreferences

/**
 * Генерация и декодирование QR-кода для компактного офлайн-обмена конфигом звонков и весов.
 * Данные сжимаются GZIP + Base64 URL-safe с префиксом `GRANITCFG1:`.
 */
object ConfigQrHelper {
    private const val PREFIX = "GRANITCFG1:"
    private const val MAX_QR_CHARS = 2_400
    private const val MAX_DECOMPRESSED_CONFIG_BYTES = 64 * 1024
    private const val MAX_DECODE_DIMENSION_PX = 1_200

    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        prettyPrint = false
    }

    fun encodePayload(config: SharedSchoolConfig): String {
        val rawBytes = compactJson.encodeToString(config).toByteArray(Charsets.UTF_8)
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(rawBytes) }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bos.toByteArray())
    }

    fun decodePayload(text: String): Result<SharedSchoolConfig> = runCatching {
        val trimmed = text.trim()
        val jsonText = if (trimmed.startsWith(PREFIX)) {
            val compressed = Base64.getUrlDecoder().decode(trimmed.removePrefix(PREFIX))
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
                readUtf8Limited(gzip, MAX_DECOMPRESSED_CONFIG_BYTES)
            }
        } else {
            require(trimmed.length <= MAX_DECOMPRESSED_CONFIG_BYTES) { "Конфиг превышает допустимый размер" }
            trimmed
        }
        compactJson.decodeFromString<SharedSchoolConfig>(jsonText)
    }

    private fun readUtf8Limited(input: java.io.InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            require(total <= maxBytes) { "Распакованные данные QR-кода слишком велики" }
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun renderQrBitmap(prefs: UserPreferences, sizePx: Int = 720): Result<Bitmap> = runCatching {
        val config = SharedSchoolConfig(
            roundingThreshold = prefs.roundingThreshold,
            workTypeWeights = prefs.workTypeWeights,
            customBellsEnabled = prefs.customBellsEnabled,
            customBells = prefs.customBells,
            customBellDurationMinutes = prefs.customBellDurationMinutes,
            customBreakDurationMinutes = prefs.customBreakDurationMinutes,
            bellProfiles = prefs.bellProfiles,
            saturdayProfileId = prefs.saturdayProfileId,
        )
        val payload = encodePayload(config)
        require(payload.length <= MAX_QR_CHARS) {
            "Конфиг слишком большой для одного QR-кода — используйте экспорт JSON"
        }
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        bmp
    }

    fun decodeFromBitmap(bitmap: Bitmap): Result<SharedSchoolConfig> = runCatching {
        val scaled = if (bitmap.width > MAX_DECODE_DIMENSION_PX || bitmap.height > MAX_DECODE_DIMENSION_PX) {
            val ratio = minOf(
                MAX_DECODE_DIMENSION_PX.toFloat() / bitmap.width,
                MAX_DECODE_DIMENSION_PX.toFloat() / bitmap.height,
            )
            bitmap.scale(
                width = (bitmap.width * ratio).toInt().coerceAtLeast(1),
                height = (bitmap.height * ratio).toInt().coerceAtLeast(1),
            )
        } else {
            bitmap
        }
        val raw = try {
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            )
            MultiFormatReader().decode(binary, hints).text
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
        decodePayload(raw).getOrThrow()
    }

    fun decodeFromUri(context: Context, uri: Uri): Result<SharedSchoolConfig> = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Не удалось открыть изображение")
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxSide / sampleSize > MAX_DECODE_DIMENSION_PX * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("Не удалось декодировать изображение")
        try {
            decodeFromBitmap(bmp).getOrThrow()
        } finally {
            bmp.recycle()
        }
    }
}
