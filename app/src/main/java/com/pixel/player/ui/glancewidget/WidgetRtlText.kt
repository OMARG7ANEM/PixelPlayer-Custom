package com.pixel.player.ui.glancewidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.ContentScale
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.pixel.player.R
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Returns true if [text] contains any right-to-left script character (Arabic, Persian, Urdu,
 * Hebrew, Syriac, Thaana, NKo, or Arabic Presentation Forms).
 */
internal fun containsRtlScript(text: String): Boolean {
    for (index in text.indices) {
        val dir = Character.getDirectionality(text[index])
        if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
            dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
        ) {
            return true
        }
    }
    return false
}

/**
 * Renders widget text with crisp Arabic/RTL shaping, proper BiDi direction, unclipped diacritics
 * (tashkeel), and zero word hyphenation.
 *
 * Pure LTR text uses native Glance [Text] directly; text containing Arabic/RTL scripts is rendered
 * inside PixelPlayer's process with AOSP Noto Naskh Arabic + [StaticLayout] and cached in an LRU
 * cache so OEM launcher variable fonts (e.g. HyperOS MiSans) cannot corrupt Arabic strokes or
 * force left-aligned broken hyphenation.
 */
@Composable
internal fun WidgetText(
    text: String,
    maxWidthDp: Dp,
    fontSize: TextUnit,
    color: ColorProvider,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    modifier: GlanceModifier = GlanceModifier
) {
    if (!containsRtlScript(text) || maxWidthDp <= 0.dp) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = fontWeight,
                color = color
            ),
            maxLines = maxLines,
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    val isBold = fontWeight == FontWeight.Bold || fontWeight == FontWeight.Medium
    val colorArgb = color.getColor(context).toArgb()
    // Reserve a modest safety inset so launcher cell padding or density rounding never clips
    // the leading right-hand Arabic glyph on phones.
    val safeMaxWidthPx = ((maxWidthDp.value - 10f).coerceAtLeast(32f) * density).roundToInt()
    val bitmap = WidgetRtlTextCache.render(
        context = context,
        text = text,
        maxWidthPx = safeMaxWidthPx,
        fontSizeSp = fontSize.value,
        colorArgb = colorArgb,
        bold = isBold,
        maxLines = maxLines.coerceAtLeast(1)
    )

    if (bitmap != null) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = text,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .width((bitmap.width / density).dp)
                .height((bitmap.height / density).dp)
        )
    } else {
        Text(
            text = text,
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = fontWeight,
                color = color
            ),
            maxLines = maxLines,
            modifier = modifier
        )
    }
}

private object WidgetRtlTextCache {
    private const val CACHE_BYTES = 2 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    @Volatile
    private var regularTypeface: Typeface? = null

    @Volatile
    private var boldTypeface: Typeface? = null

    private val regularArabicCandidates = listOf(
        "/system/fonts/NotoNaskhArabicUI-Regular.ttf",
        "/system/fonts/NotoNaskhArabic-Regular.ttf",
        "/system/fonts/NotoSansArabic-Regular.ttf"
    )

    private val boldArabicCandidates = listOf(
        "/system/fonts/NotoNaskhArabicUI-Bold.ttf",
        "/system/fonts/NotoNaskhArabic-Bold.ttf",
        "/system/fonts/NotoSansArabic-Bold.ttf"
    )

    fun render(
        context: Context,
        text: String,
        maxWidthPx: Int,
        fontSizeSp: Float,
        colorArgb: Int,
        bold: Boolean,
        maxLines: Int
    ): Bitmap? {
        val metrics = context.resources.displayMetrics
        val fontSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSizeSp, metrics)
        val key = "$text|$maxWidthPx|${fontSizePx.roundToInt()}|$colorArgb|$bold|$maxLines"
        cache.get(key)?.let { return it }

        val typeface = resolveTypeface(context, bold)
        val paint = TextPaint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        ).apply {
            this.color = colorArgb
            this.textSize = fontSizePx
            this.typeface = typeface
            this.isFakeBoldText = bold && !typeface.isBold
        }

        return runCatching {
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, maxWidthPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setLineSpacing(0f, 1.08f)
                .setIncludePad(true)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setMaxLines(maxLines)
                .build()

            val padH = (3f * metrics.density).roundToInt().coerceAtLeast(3)
            val padV = (2f * metrics.density).roundToInt().coerceAtLeast(2)

            // Crop tightly to the actual rendered glyph bounds rather than padding out to
            // maxWidthPx. That prevents RTL text from floating far away from album art on wide
            // tablets AND guarantees zero right-edge glyph cropping on compact phone widths.
            var minLeft = Float.MAX_VALUE
            var maxRight = 0f
            for (line in 0 until layout.lineCount) {
                val left = layout.getLineLeft(line)
                val right = layout.getLineRight(line)
                if (left < minLeft) minLeft = left
                if (right > maxRight) maxRight = right
            }
            if (minLeft == Float.MAX_VALUE || maxRight <= minLeft) {
                minLeft = 0f
                maxRight = maxWidthPx.toFloat()
            }
            val contentWidth = ceil((maxRight - minLeft).coerceAtLeast(1f))
                .toInt()
                .coerceAtMost(maxWidthPx)
            val width = (contentWidth + padH * 2).coerceAtLeast(1)
            val height = (layout.height + padV * 2).coerceAtLeast(1)
            val bitmap = createBitmap(width, height)
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.translate(-minLeft + padH.toFloat(), padV.toFloat())
            layout.draw(canvas)
            canvas.restore()
            cache.put(key, bitmap)
            bitmap
        }.getOrNull()
    }

    private fun resolveTypeface(context: Context, bold: Boolean): Typeface {
        val existing = if (bold) boldTypeface else regularTypeface
        if (existing != null) return existing

        val built = buildCleanArabicTypeface(context, bold)
        if (bold) boldTypeface = built else regularTypeface = built
        return built
    }

    private fun buildCleanArabicTypeface(context: Context, bold: Boolean): Typeface {
        val arabicFile = (if (bold) boldArabicCandidates else regularArabicCandidates)
            .map(::File)
            .firstOrNull { it.isFile && it.canRead() }
            ?: regularArabicCandidates.map(::File).firstOrNull { it.isFile && it.canRead() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && arabicFile != null) {
            runCatching {
                val arabicFont = Font.Builder(arabicFile).build()
                val arabicFamily = FontFamily.Builder(arabicFont).build()

                val primaryFamily = runCatching {
                    val weight = if (bold) 700 else 400
                    val primaryFont = Font.Builder(context.resources, R.font.gflex_variable)
                        .setFontVariationSettings("'wght' $weight, 'ROND' 100")
                        .build()
                    FontFamily.Builder(primaryFont).build()
                }.getOrNull()

                val builder = if (primaryFamily != null) {
                    Typeface.CustomFallbackBuilder(primaryFamily)
                        .addCustomFallback(arabicFamily)
                } else {
                    Typeface.CustomFallbackBuilder(arabicFamily)
                }
                return builder
                    .setSystemFallback("sans-serif")
                    .build()
            }
        }

        if (arabicFile != null) {
            runCatching {
                val base = Typeface.createFromFile(arabicFile)
                return if (bold) Typeface.create(base, Typeface.BOLD) else base
            }
        }

        return Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
}
