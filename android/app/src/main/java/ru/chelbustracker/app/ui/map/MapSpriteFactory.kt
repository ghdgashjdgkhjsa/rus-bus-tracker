package ru.chelbustracker.app.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

enum class PoiCategory(val spriteId: String, val colorInt: Int, val labelRu: String) {
    FOOD("poi_food", 0xFFEA580C.toInt(), "Кафе / Еда"),
    SCHOOL("poi_school", 0xFF4F46E5.toInt(), "Образование"),
    BANK("poi_bank", 0xFF059669.toInt(), "Банк / Банкомат"),
    HEALTH("poi_health", 0xFFE11D48.toInt(), "Аптека / Медицина"),
    SHOP("poi_shop", 0xFF9333EA.toInt(), "Магазин / ТЦ"),
    LEISURE("poi_leisure", 0xFF15803D.toInt(), "Отдых / Парк"),
    AUTO("poi_auto", 0xFF0284C7.toInt(), "Авто / АЗС"),
    GENERIC("poi_generic", 0xFF64748B.toInt(), "Место");

    companion object {
        fun fromOsmTag(subclass: String?, osmClass: String?): PoiCategory {
            val tag = (subclass?.takeIf { it.isNotBlank() } ?: osmClass).orEmpty().lowercase()
            return when (tag) {
                "cafe", "restaurant", "fast_food", "bar", "pub", "bakery", "ice_cream", "food_court", "coffee" -> FOOD
                "school", "university", "college", "kindergarten", "library" -> SCHOOL
                "bank", "atm", "bureau_de_change" -> BANK
                "hospital", "clinic", "pharmacy", "doctors", "dentist", "veterinary" -> HEALTH
                "grocery", "supermarket", "shop", "mall", "convenience", "clothes", "clothing_store",
                "department_store", "electronics", "hardware", "bookshop", "florist", "furniture",
                "beauty", "hairdresser", "marketplace", "shoes", "sports" -> SHOP
                "park", "stadium", "playground", "cinema", "theatre", "museum", "attraction",
                "fitness_centre", "swimming_pool", "zoo", "garden", "monument", "theme_park", "lodging", "hotel" -> LEISURE
                "fuel", "parking", "car_repair", "car_wash", "car" -> AUTO
                else -> when (osmClass.orEmpty().lowercase()) {
                    "restaurant", "fast_food", "cafe", "bar" -> FOOD
                    "school", "college", "library" -> SCHOOL
                    "bank" -> BANK
                    "hospital", "pharmacy" -> HEALTH
                    "grocery", "shop", "clothing_store", "alcohol_shop" -> SHOP
                    "park", "stadium", "museum", "theatre", "cinema", "attraction", "lodging" -> LEISURE
                    "fuel", "car" -> AUTO
                    else -> GENERIC
                }
            }
        }
    }
}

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

    /**
     * Generates a crisp 22dp colored circle POI icon with a white vector glyph inside.
     */
    fun createPoiIconBitmap(category: PoiCategory, density: Float): Bitmap {
        val diameter = 22f * density
        val pad = 3f * density
        val size = ceil(diameter + pad * 2f).toInt().coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = size / 2f
        val cy = size / 2f
        val r = diameter / 2f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x38000000
        }
        canvas.drawCircle(cx, cy + 1.2f * density, r, shadowPaint)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = category.colorInt
        }
        canvas.drawCircle(cx, cy, r, bgPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
            color = Color.WHITE
        }
        canvas.drawCircle(cx, cy, r - 0.75f * density, ringPaint)

        val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        val whiteStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 1.4f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        when (category) {
            PoiCategory.FOOD -> {
                // Coffee cup + handle + saucer
                val cup = RectF(cx - 4.2f * density, cy - 2.6f * density, cx + 2.8f * density, cy + 3.4f * density)
                canvas.drawRoundRect(cup, 1.2f * density, 1.2f * density, whiteFill)
                canvas.drawArc(
                    RectF(cx + 1.5f * density, cy - 1.6f * density, cx + 5.0f * density, cy + 2.0f * density),
                    -90f, 180f, false, whiteStroke
                )
                canvas.drawLine(cx - 4.6f * density, cy + 4.4f * density, cx + 4.0f * density, cy + 4.4f * density, whiteStroke)
            }
            PoiCategory.SCHOOL -> {
                // Graduation cap diamond + base
                val cap = Path().apply {
                    moveTo(cx, cy - 4.6f * density)
                    lineTo(cx + 6.0f * density, cy - 1.2f * density)
                    lineTo(cx, cy + 2.2f * density)
                    lineTo(cx - 6.0f * density, cy - 1.2f * density)
                    close()
                }
                canvas.drawPath(cap, whiteFill)
                canvas.drawLine(cx - 3.2f * density, cy + 1.2f * density, cx - 3.2f * density, cy + 4.0f * density, whiteStroke)
                canvas.drawLine(cx + 3.2f * density, cy + 1.2f * density, cx + 3.2f * density, cy + 4.0f * density, whiteStroke)
                canvas.drawLine(cx - 3.2f * density, cy + 4.0f * density, cx + 3.2f * density, cy + 4.0f * density, whiteStroke)
            }
            PoiCategory.BANK -> {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textAlign = Paint.Align.CENTER
                    textSize = 12f * density
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val fm = tp.fontMetrics
                canvas.drawText("₽", cx, cy - (fm.ascent + fm.descent) / 2f, tp)
            }
            PoiCategory.HEALTH -> {
                // Medical cross
                val arm = 4.6f * density
                val thick = 1.8f * density
                canvas.drawRoundRect(
                    RectF(cx - thick, cy - arm, cx + thick, cy + arm),
                    0.8f * density, 0.8f * density, whiteFill
                )
                canvas.drawRoundRect(
                    RectF(cx - arm, cy - thick, cx + arm, cy + thick),
                    0.8f * density, 0.8f * density, whiteFill
                )
            }
            PoiCategory.SHOP -> {
                // Shopping bag + handle
                val bag = RectF(cx - 4.4f * density, cy - 1.8f * density, cx + 4.4f * density, cy + 4.8f * density)
                canvas.drawRoundRect(bag, 1.2f * density, 1.2f * density, whiteFill)
                canvas.drawArc(
                    RectF(cx - 2.6f * density, cy - 5.0f * density, cx + 2.6f * density, cy + 0.6f * density),
                    180f, 180f, false, whiteStroke
                )
            }
            PoiCategory.LEISURE -> {
                // 5-point star
                val star = Path()
                val outerR = 5.4f * density
                val innerR = 2.4f * density
                for (i in 0 until 10) {
                    val angle = Math.toRadians((-90 + i * 36).toDouble())
                    val rad = if (i % 2 == 0) outerR else innerR
                    val px = cx + (cos(angle) * rad).toFloat()
                    val py = cy + (sin(angle) * rad).toFloat()
                    if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
                }
                star.close()
                canvas.drawPath(star, whiteFill)
            }
            PoiCategory.AUTO -> {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textAlign = Paint.Align.CENTER
                    textSize = 11.5f * density
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val fm = tp.fontMetrics
                canvas.drawText("P", cx, cy - (fm.ascent + fm.descent) / 2f, tp)
            }
            PoiCategory.GENERIC -> {
                canvas.drawCircle(cx, cy, 3.2f * density, whiteFill)
            }
        }

        return bmp
    }
}
