package `in`.satishyadav.chhayacam.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.abs

/**
 * Lightweight, throttled (~8 fps) YUV_420_888 analyzer powering:
 *  - Optional live RGB / Luminance histogram overlay
 *  - Optional Sobel-edge Focus Peaking overlay
 *
 * Always closes ImageProxy safely so older Android 10 devices never stall or overheat.
 */
class FrameAnalyzer(
    private val isHistogramEnabled: () -> Boolean,
    private val isFocusPeakingEnabled: () -> Boolean,
    private val onHistogram: (HistogramData) -> Unit,
    private val onFocusPeaking: (Bitmap?) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastProcessedMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val needHistogram = isHistogramEnabled()
            val needPeaking = isFocusPeakingEnabled()
            if (!needHistogram && !needPeaking) return

            val now = System.currentTimeMillis()
            if (now - lastProcessedMs < MIN_FRAME_INTERVAL_MS) return
            lastProcessedMs = now

            val planes = image.planes
            if (planes.size < 3) return

            if (needHistogram) {
                onHistogram(computeHistogram(image))
            }
            if (needPeaking) {
                onFocusPeaking(computeFocusPeaking(image))
            }
        } catch (_: Exception) {
            // Never allow analysis edge cases on vendor YUV strides to crash the camera pipeline.
        } finally {
            image.close()
        }
    }

    private fun computeHistogram(image: ImageProxy): HistogramData {
        val bins = HISTOGRAM_BINS
        val lumCounts = IntArray(bins)
        val rCounts = IntArray(bins)
        val gCounts = IntArray(bins)
        val bCounts = IntArray(bins)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val width = image.width
        val height = image.height
        val step = 6

        var maxVal = 1
        var yRow = 0
        while (yRow < height) {
            val yRowOffset = yRow * yPlane.rowStride
            val uvRowOffset = (yRow / 2) * uPlane.rowStride
            val vRowOffset = (yRow / 2) * vPlane.rowStride

            var x = 0
            while (x < width) {
                val yIdx = yRowOffset + x * yPlane.pixelStride
                val uIdx = uvRowOffset + (x / 2) * uPlane.pixelStride
                val vIdx = vRowOffset + (x / 2) * vPlane.pixelStride

                if (yIdx < yBuf.limit() && uIdx < uBuf.limit() && vIdx < vBuf.limit()) {
                    val yVal = yBuf.get(yIdx).toInt() and 0xFF
                    val uVal = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                    val vVal = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                    val rVal = (yVal + (1.402f * vVal).toInt()).coerceIn(0, 255)
                    val gVal = (yVal - (0.344f * uVal).toInt() - (0.714f * vVal).toInt()).coerceIn(0, 255)
                    val bVal = (yVal + (1.772f * uVal).toInt()).coerceIn(0, 255)

                    val lb = (yVal * bins) / 256
                    val rb = (rVal * bins) / 256
                    val gb = (gVal * bins) / 256
                    val bb = (bVal * bins) / 256

                    val lc = ++lumCounts[lb]
                    val rc = ++rCounts[rb]
                    val gc = ++gCounts[gb]
                    val bc = ++bCounts[bb]
                    if (lc > maxVal) maxVal = lc
                    if (rc > maxVal) maxVal = rc
                    if (gc > maxVal) maxVal = gc
                    if (bc > maxVal) maxVal = bc
                }
                x += step
            }
            yRow += step
        }

        val denom = maxVal.toFloat()
        return HistogramData(
            luminance = FloatArray(bins) { lumCounts[it] / denom },
            red = FloatArray(bins) { rCounts[it] / denom },
            green = FloatArray(bins) { gCounts[it] / denom },
            blue = FloatArray(bins) { bCounts[it] / denom }
        )
    }

    private fun computeFocusPeaking(image: ImageProxy): Bitmap {
        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val srcW = image.width
        val srcH = image.height
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride

        val outW = 128
        val outH = 96
        val pixels = IntArray(outW * outH)
        val peakColor = Color.argb(215, 245, 214, 152) // Soft warm Coffee-gold edge highlight

        val stepX = (srcW / outW).coerceAtLeast(1)
        val stepY = (srcH / outH).coerceAtLeast(1)

        fun lumAt(px: Int, py: Int): Int {
            val idx = py * rowStride + px * pixelStride
            return if (idx in 0 until yBuf.limit()) yBuf.get(idx).toInt() and 0xFF else 0
        }

        for (oy in 1 until outH - 1) {
            val sy = oy * stepY
            if (sy <= 0 || sy >= srcH - 1) continue
            for (ox in 1 until outW - 1) {
                val sx = ox * stepX
                if (sx <= 0 || sx >= srcW - 1) continue

                val gx = abs(lumAt(sx + 1, sy) - lumAt(sx - 1, sy))
                val gy = abs(lumAt(sx, sy + 1) - lumAt(sx, sy - 1))
                val mag = gx + gy
                if (mag > PEAKING_THRESHOLD) {
                    pixels[oy * outW + ox] = peakColor
                }
            }
        }

        val rawBitmap = Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
        val rotation = image.imageInfo.rotationDegrees
        return if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, false)
            rawBitmap.recycle()
            rotated
        } else {
            rawBitmap
        }
    }

    private companion object {
        const val MIN_FRAME_INTERVAL_MS = 125L
        const val HISTOGRAM_BINS = 32
        const val PEAKING_THRESHOLD = 46
    }
}
