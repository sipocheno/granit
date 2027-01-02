package ru.granit.diary.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.background
import kotlin.math.roundToInt

/**
 * Генерирует закруглённый Bitmap фона с заданной непрозрачностью (50..100%)
 * для Glance-виджетов, поскольку системный ColorProvider не поддерживает
 * произвольную альфу для динамической палитры виджета.
 */
internal object WidgetBackgroundFactory {
    private const val MAX_CACHE_ENTRIES = 16

    private data class CacheKey(
        val opacityPercent: Int,
        val darkTheme: Boolean,
        val cornerRadiusDp: Float,
        val density: Float,
    )

    private val cache = object : LinkedHashMap<CacheKey, Bitmap>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, Bitmap>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun modifier(
        context: Context,
        opacityPercent: Int,
        darkTheme: Boolean,
        cornerRadiusDp: Float = 20f,
    ): GlanceModifier {
        val safeOpacity = opacityPercent.coerceIn(50, 100)
        val density = context.resources.displayMetrics.density
        val key = CacheKey(safeOpacity, darkTheme, cornerRadiusDp, density)
        val bitmap = synchronized(cache) {
            cache[key] ?: run {
                val widthPx = (160f * density).roundToInt().coerceAtLeast(160)
                val heightPx = (160f * density).roundToInt().coerceAtLeast(160)
                val radiusPx = cornerRadiusDp * density
                val alpha = ((safeOpacity / 100f) * 255f).roundToInt().coerceIn(0, 255)
                val baseColor = if (darkTheme) {
                    android.graphics.Color.argb(alpha, 24, 28, 36)
                } else {
                    android.graphics.Color.argb(alpha, 248, 250, 252)
                }
                createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
                    canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radiusPx, radiusPx, paint)
                    cache[key] = bmp
                }
            }
        }
        return GlanceModifier.background(ImageProvider(bitmap))
    }
}
