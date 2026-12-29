package `in`.satishyadav.chhayacam.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.random.Random

/**
 * Pre-compiles and caches all 15 film & color grading ColorMatrix objects once at startup
 * so filter selection and JPEG saving perform zero matrix allocation overhead.
 */
object FilmFilterBitmapProcessor {

    private val cachedMatrices: Map<FilmFilter, ColorMatrix> by lazy {
        FilmFilter.entries.associateWith { buildColorMatrix(it) }
    }

    private val cachedPaints: Map<FilmFilter, Paint> by lazy {
        cachedMatrices.mapValues { (_, matrix) ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
        }
    }

    val cachedFilterCount: Int
        get() = cachedMatrices.size

    fun apply(source: Bitmap, filter: FilmFilter): Bitmap {
        if (filter == FilmFilter.ORIGINAL) return source

        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = cachedPaints[filter] ?: return source
        canvas.drawBitmap(source, 0f, 0f, paint)

        val grainStrength = when (filter) {
            FilmFilter.GRAIN_FILM -> 16
            FilmFilter.OLD_FILM_BW -> 14
            FilmFilter.OLD_FILM -> 12
            FilmFilter.VINTAGE_BW -> 10
            else -> 0
        }
        if (grainStrength > 0) {
            applySubtleGrain(result, grainStrength)
        }
        return result
    }

    private fun buildColorMatrix(filter: FilmFilter): ColorMatrix = when (filter) {
        FilmFilter.ORIGINAL -> ColorMatrix()

        FilmFilter.BW_MONO -> ColorMatrix().apply { setSaturation(0f) }

        FilmFilter.HIGH_CONTRAST_BW -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(contrastMatrix(1.42f, 0f))
        }

        FilmFilter.SEPIA -> ColorMatrix(
            floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )

        FilmFilter.VINTAGE_FILM -> ColorMatrix().apply {
            setSaturation(0.72f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.06f, 0f, 0f, 0f, 8f,
                        0f, 0.98f, 0f, 0f, 5f,
                        0f, 0f, 0.86f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            postConcat(contrastMatrix(0.92f, 0f))
        }

        FilmFilter.OLD_FILM -> ColorMatrix().apply {
            setSaturation(0.62f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.05f, 0f, 0f, 0f, 15f,
                        0f, 0.96f, 0f, 0f, 10f,
                        0f, 0f, 0.80f, 0f, 2f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            postConcat(contrastMatrix(0.88f, 6f))
        }

        FilmFilter.GRAIN_FILM -> ColorMatrix().apply {
            setSaturation(0.88f)
            postConcat(contrastMatrix(1.06f, 0f))
        }

        FilmFilter.WARM_CINEMA -> ColorMatrix().apply {
            postConcat(contrastMatrix(1.12f, 0f))
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.09f, 0f, 0f, 0f, 0f,
                        0f, 1.01f, 0f, 0f, 0f,
                        0f, 0f, 0.88f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        FilmFilter.COOL_TEAL -> ColorMatrix().apply {
            postConcat(contrastMatrix(1.14f, 0f))
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0f, 0f, 0f, 0f,
                        0f, 1.03f, 0f, 0f, 6f,
                        0f, 0f, 1.07f, 0f, 10f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        FilmFilter.VIVID -> ColorMatrix().apply {
            setSaturation(1.38f)
            postConcat(contrastMatrix(1.12f, 0f))
        }

        FilmFilter.MATTE_FADE -> ColorMatrix().apply {
            setSaturation(0.80f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        0.82f, 0f, 0f, 0f, 20f,
                        0f, 0.82f, 0f, 0f, 19f,
                        0f, 0f, 0.82f, 0f, 18f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        FilmFilter.RETRO_WARM -> ColorMatrix().apply {
            setSaturation(0.84f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.12f, 0f, 0f, 0f, 5f,
                        0f, 0.99f, 0f, 0f, 2f,
                        0f, 0f, 0.80f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            postConcat(contrastMatrix(1.04f, 0f))
        }

        FilmFilter.EMERALD_MOODY -> ColorMatrix().apply {
            setSaturation(0.78f)
            postConcat(contrastMatrix(1.16f, 0f))
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        0.88f, 0f, 0f, 0f, -2f,
                        0f, 1.04f, 0f, 0f, 5f,
                        0f, 0f, 0.94f, 0f, 2f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        FilmFilter.OLD_FILM_BW -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        0.84f, 0f, 0f, 0f, 22f,
                        0f, 0.82f, 0f, 0f, 20f,
                        0f, 0f, 0.77f, 0f, 18f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        FilmFilter.VINTAGE_BW -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(contrastMatrix(1.18f, 5f))
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1.01f, 0f, 0f, 0f, 0f,
                        0f, 1.00f, 0f, 0f, 0f,
                        0f, 0f, 0.96f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    private fun contrastMatrix(contrast: Float, brightnessOffset: Float): ColorMatrix {
        val translate = (-0.5f * contrast + 0.5f) * 255f + brightnessOffset
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    private fun applySubtleGrain(bitmap: Bitmap, strength: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        val rng = Random(42)
        for (y in 0 until h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                val n = rng.nextInt(-strength, strength + 1)
                val r = ((p ushr 16 and 0xFF) + n).coerceIn(0, 255)
                val g = ((p ushr 8 and 0xFF) + n).coerceIn(0, 255)
                val b = ((p and 0xFF) + n).coerceIn(0, 255)
                row[x] = (p and -0x1000000) or (r shl 16) or (g shl 8) or b
            }
            bitmap.setPixels(row, 0, w, 0, y, w, 1)
        }
    }
}
