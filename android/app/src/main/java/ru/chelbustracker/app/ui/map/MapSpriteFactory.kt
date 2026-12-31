package ru.chelbustracker.app.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.ceil

object MapSpriteFactory {

    /**
     * Generates a directional triangle pointer offset above the center of a square bitmap.
     * Rotating this sprite by the vehicle's bearing makes the arrow orbit around the pill badge.
     */
    fun createDirectionArrowBitmap(colorInt: Int, density: Float): Bitmap {
        val sizePx = ceil(52f * density).toInt().coerceAtLeast(48)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f

        val tipY = cy - 22f * density
        val baseY = cy - 11f * density
        val halfBaseW = 6.2f * density

        val path = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx + halfBaseW, baseY)
            lineTo(cx - halfBaseW, baseY)
            close()
        }

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colorInt
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 1.6f * density
            strokeJoin = Paint.Join.ROUND
        }

        canvas.drawPath(path, strokePaint)
        canvas.drawPath(path, fillPaint)
        return bmp
    }

    /**
     * Generates a crisp rounded pill badge containing the route number.
     */
    fun createVehicleBadgeBitmap(
        routeNum: String,
        colorInt: Int,
        isSelected: Boolean,
        density: Float
    ): Bitmap {
        val scale = if (isSelected) 1.18f else 1.0f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 12f * density * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val pad = 4f * density
        val pillH = 22f * density * scale
        val textW = textPaint.measureText(routeNum)
        val pillW = (textW + 13f * density * scale).coerceAtLeast(pillH)

        val bmpW = ceil(pillW + pad * 2f).toInt().coerceAtLeast(32)
        val bmpH = ceil(pillH + pad * 2f).toInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val left = (bmpW - pillW) / 2f
        val top = (bmpH - pillH) / 2f
        val right = left + pillW
        val bottom = top + pillH
        val radius = pillH / 2f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x42000000
        }
        canvas.drawRoundRect(
            RectF(left, top + 1.8f * density, right, bottom + 1.8f * density),
            radius,
            radius,
            shadowPaint
        )

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colorInt
        }
        val rect = RectF(left, top, right, bottom)
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (if (isSelected) 2.6f else 1.8f) * density
            color = if (isSelected) 0xFF0F172A.toInt() else Color.WHITE
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val fm = textPaint.fontMetrics
        val textY = bmpH / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(routeNum, bmpW / 2f, textY, textPaint)
        return bmp
    }
}
