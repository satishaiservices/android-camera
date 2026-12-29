package `in`.satishyadav.chhayacam.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * 100% offline QR & barcode analyzer powered by ZXing Core.
 * Properly strips Y-plane rowStride padding and handles sensor rotation (90°/270°)
 * so real devices decode reliably without stalling the camera stream.
 */
class QrCodeAnalyzer(
    private val isEnabled: () -> Boolean,
    private val onDecoded: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.POSSIBLE_FORMATS to listOf(
                    BarcodeFormat.QR_CODE,
                    BarcodeFormat.DATA_MATRIX,
                    BarcodeFormat.AZTEC,
                    BarcodeFormat.EAN_13,
                    BarcodeFormat.EAN_8,
                    BarcodeFormat.UPC_A,
                    BarcodeFormat.CODE_128,
                    BarcodeFormat.CODE_39
                )
            )
        )
    }
    private var lastScanMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (!isEnabled()) return
            val now = System.currentTimeMillis()
            if (now - lastScanMs < SCAN_INTERVAL_MS) return
            lastScanMs = now

            val yPlane = image.planes.firstOrNull() ?: return
            val width = image.width
            val height = image.height
            val yData = extractTightYPlane(
                buffer = yPlane.buffer,
                width = width,
                height = height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride
            )

            val rotation = image.imageInfo.rotationDegrees
            val decoded = if (rotation == 90 || rotation == 270) {
                val rotated = rotateLuminance90CW(yData, width, height)
                tryDecode(rotated, height, width) ?: tryDecode(yData, width, height)
            } else {
                tryDecode(yData, width, height) ?: run {
                    val rotated = rotateLuminance90CW(yData, width, height)
                    tryDecode(rotated, height, width)
                }
            }

            if (!decoded.isNullOrBlank()) {
                onDecoded(decoded)
            }
        } catch (_: Exception) {
            // Safely ignore unreadable frames.
        } finally {
            reader.reset()
            image.close()
        }
    }

    private fun tryDecode(data: ByteArray, width: Int, height: Int): String? {
        return try {
            val source = PlanarYUVLuminanceSource(
                data,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            reader.decodeWithState(bitmap)?.text
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTightYPlane(
        buffer: java.nio.ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): ByteArray {
        val output = ByteArray(width * height)
        val duplicate = buffer.duplicate()
        val limit = duplicate.limit()
        var outIndex = 0

        if (pixelStride == 1 && rowStride == width && limit >= width * height) {
            duplicate.rewind()
            duplicate.get(output, 0, width * height)
            return output
        }

        for (y in 0 until height) {
            val rowOffset = y * rowStride
            if (pixelStride == 1 && rowOffset + width <= limit) {
                duplicate.position(rowOffset)
                duplicate.get(output, outIndex, width)
                outIndex += width
            } else {
                for (x in 0 until width) {
                    val idx = rowOffset + x * pixelStride
                    output[outIndex++] = if (idx in 0 until limit) duplicate.get(idx) else 0
                }
            }
        }
        return output
    }

    private fun rotateLuminance90CW(src: ByteArray, width: Int, height: Int): ByteArray {
        val dst = ByteArray(src.size)
        for (y in 0 until height) {
            val rowBase = y * width
            for (x in 0 until width) {
                dst[x * height + (height - 1 - y)] = src[rowBase + x]
            }
        }
        return dst
    }

    private companion object {
        const val SCAN_INTERVAL_MS = 180L
    }
}
