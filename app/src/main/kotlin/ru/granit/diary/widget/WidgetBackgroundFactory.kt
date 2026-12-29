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

    fun modifier(
        context: Context,
        opacityPercent: Int,
        darkTheme: Boolean,
        cornerRadiusDp: Float = 20f,
    ): GlanceModifier {
        val safeOpacity = opacityPercent.coerceIn(50, 100)
        val density = context.resources.displayMetrics.density
        val widthPx = (160f * density).roundToInt().coerceAtLeast(160)
        val heightPx = (160f * density).roundToInt().coerceAtLeast(160)
        val radiusPx = cornerRadiusDp * density
        val alpha = ((safeOpacity / 100f) * 255f).roundToInt().coerceIn(0, 255)
        val baseColor = if (darkTheme) {
            android.graphics.Color.argb(alpha, 24, 28, 36)
        } else {
            android.graphics.Color.argb(alpha, 248, 250, 252)
        }
        val bitmap = createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor }
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radiusPx, radiusPx, paint)
        return GlanceModifier.background(ImageProvider(bitmap))
    }
}
