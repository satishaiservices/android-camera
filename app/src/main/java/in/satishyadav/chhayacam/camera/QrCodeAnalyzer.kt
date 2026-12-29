package `in`.satishyadav.chhayacam.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * 100% offline QR & barcode analyzer powered by ZXing Core (zero Play Services, zero tracking).
 */
class QrCodeAnalyzer(
    private val isEnabled: () -> Boolean,
    private val onDecoded: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader()
    private var lastScanMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (!isEnabled()) return
            val now = System.currentTimeMillis()
            if (now - lastScanMs < SCAN_INTERVAL_MS) return
            lastScanMs = now

            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)

            val source = PlanarYUVLuminanceSource(
                data,
                image.width,
                image.height,
                0,
                0,
                image.width,
                image.height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = reader.decodeWithState(bitmap)
            val text = result?.text
            if (!text.isNullOrBlank()) {
                onDecoded(text)
            }
        } catch (_: Exception) {
            // No QR code found in this frame.
        } finally {
            reader.reset()
            image.close()
        }
    }

    private companion object {
        const val SCAN_INTERVAL_MS = 220L
    }
}
