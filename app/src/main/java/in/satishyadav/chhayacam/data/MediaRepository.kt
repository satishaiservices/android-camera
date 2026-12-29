package `in`.satishyadav.chhayacam.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import `in`.satishyadav.chhayacam.camera.MediaExifMetadata
import `in`.satishyadav.chhayacam.camera.MediaItem
import `in`.satishyadav.chhayacam.camera.WatermarkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class LastMedia(
    val uri: Uri,
    val isVideo: Boolean,
    val thumbnail: Bitmap?
)

/**
 * Scoped-storage MediaStore + EXIF + offline Watermark/Document/Panorama helper (API 29+).
 * Requires zero storage permissions to create and read ChhayaCam's own media.
 */
class MediaRepository(private val context: Context) {

    fun createPhotoContentValues(suffix: String = ""): ContentValues {
        val name = "Chhaya_${timestamp()}$suffix"
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, PHOTOS_RELATIVE_PATH)
        }
    }

    fun createRawContentValues(suffix: String = ""): ContentValues {
        val name = "Chhaya_${timestamp()}$suffix.dng"
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.Images.Media.RELATIVE_PATH, PHOTOS_RELATIVE_PATH)
        }
    }

    fun createVideoContentValues(): ContentValues {
        val name = "Chhaya_${timestamp()}"
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, VIDEOS_RELATIVE_PATH)
        }
    }

    suspend fun loadThumbnail(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.loadThumbnail(uri, Size(256, 256), null)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadFullBitmap(uri: Uri, maxDim: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@withContext null

            val rotation = readExifRotationDegrees(uri)
            if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            } else {
                decoded
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadLatestMedia(): LastMedia? = withContext(Dispatchers.IO) {
        val all = loadAllRecentMedia()
        val chosen = all.firstOrNull() ?: return@withContext null
        val thumb = try {
            context.contentResolver.loadThumbnail(chosen.uri, Size(256, 256), null)
        } catch (_: Exception) {
            null
        }
        LastMedia(uri = chosen.uri, isVideo = chosen.isVideo, thumbnail = thumb)
    }

    suspend fun loadAllRecentMedia(limit: Int = 60): List<MediaItem> = withContext(Dispatchers.IO) {
        val photos = queryAll(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PHOTOS_RELATIVE_PATH, false)
        val videos = queryAll(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, VIDEOS_RELATIVE_PATH, true)
        (photos + videos)
            .sortedByDescending { it.dateAddedSec }
            .take(limit)
    }

    suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.delete(uri, null, null) > 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun readExifMetadata(item: MediaItem): MediaExifMetadata = withContext(Dispatchers.IO) {
        var iso = "—"
        var shutter = "—"
        var aperture = "—"
        var lens = "—"
        var resolution = "—"
        var dateTime = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US)
            .format(Date(item.dateAddedSec * 1000L))
        var locationStr: String? = null

        if (!item.isVideo) {
            try {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let {
                        iso = "ISO $it"
                    }
                    exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0.0 }?.let { exp ->
                        shutter = if (exp >= 1.0) {
                            String.format(Locale.US, "%.1fs", exp)
                        } else {
                            "1/${(1.0 / exp).roundToInt().coerceAtLeast(1)}s"
                        }
                    }
                    exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0).takeIf { it > 0.0 }?.let { f ->
                        aperture = String.format(Locale.US, "f/%.1f", f)
                    }
                    val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    lens = buildString {
                        if (focal > 0.0) append(String.format(Locale.US, "%.1fmm", focal))
                        if (!model.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(model)
                        }
                        if (isEmpty()) append("—")
                    }
                    val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                    if (w > 0 && h > 0) resolution = "${w}×${h}"
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { dateTime = it }
                    val latLong = exif.latLong
                    if (latLong != null) {
                        locationStr = String.format(Locale.US, "%.4f, %.4f", latLong[0], latLong[1])
                    }
                }
            } catch (_: Exception) {
            }
        }

        MediaExifMetadata(
            fileName = item.displayName,
            resolution = resolution,
            fileSizeLabel = formatBytes(item.sizeBytes),
            iso = iso,
            shutterSpeed = shutter,
            aperture = aperture,
            lens = lens,
            dateTime = dateTime,
            location = locationStr
        )
    }

    /**
     * Stamps custom watermark text cleanly into the BOTTOM-LEFT corner of a saved JPEG photo.
     * Leaves RAW/DNG files untouched by design.
     */
    suspend fun applyBottomLeftWatermark(
        uri: Uri,
        settings: WatermarkSettings
    ) = withContext(Dispatchers.IO) {
        if (!settings.enabled) return@withContext
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
        val dateText = SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US).format(Date())
        val stamp = settings.buildStampLine(dateText, deviceName)
        if (stamp.isBlank()) return@withContext

        try {
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext

            val rotation = readExifRotationDegrees(uri)
            val oriented = if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                    if (it !== bitmap) bitmap.recycle()
                }
            } else {
                bitmap
            }

            val mutable = oriented.copy(Bitmap.Config.ARGB_8888, true)
            if (oriented !== mutable) oriented.recycle()

            val canvas = Canvas(mutable)
            val baseSize = (mutable.width.coerceAtMost(mutable.height) * 0.028f).coerceAtLeast(22f)
            val padding = baseSize * 1.15f

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(145, 28, 22, 19)
                textSize = baseSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 245, 239, 230) // Soft Latte Cream
                textSize = baseSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            val x = padding
            val y = mutable.height - padding
            canvas.drawText(stamp, x + 2f, y + 2f, shadowPaint)
            canvas.drawText(stamp, x, y, textPaint)

            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                mutable.compress(Bitmap.CompressFormat.JPEG, 100, out)
            }
            mutable.recycle()
        } catch (_: Exception) {
            // Never delete or corrupt the original photo on watermark failure.
        }
    }

    /**
     * Applies a crisp high-contrast monochrome enhancement for offline Document Scanner mode.
     */
    suspend fun enhanceDocumentPhoto(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            val bitmap = loadFullBitmap(uri, maxDim = 2400) ?: return@withContext
            val enhanced = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(enhanced)
            val bw = ColorMatrix().apply { setSaturation(0f) }
            val contrast = 1.45f
            val shift = (-0.5f * contrast + 0.5f) * 255f
            val cm = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, shift,
                    0f, contrast, 0f, 0f, shift,
                    0f, 0f, contrast, 0f, shift,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            bw.postConcat(cm)
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(bw) }
            canvas.drawBitmap(bitmap, 0f, 0f, paint)
            bitmap.recycle()

            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                enhanced.compress(Bitmap.CompressFormat.JPEG, 96, out)
            }
            enhanced.recycle()
        } catch (_: Exception) {
        }
    }

    /**
     * Stitches multiple captured frames into a clean horizontal panorama saved to DCIM/ChhayaCam/.
     */
    suspend fun savePanoramaStrip(frameUris: List<Uri>): Uri? = withContext(Dispatchers.IO) {
        if (frameUris.size < 2) return@withContext frameUris.firstOrNull()
        val bitmaps = frameUris.mapNotNull { loadFullBitmap(it, maxDim = 1080) }
        if (bitmaps.size < 2) return@withContext null

        val targetHeight = bitmaps.minOf { it.height }
        val scaled = bitmaps.map { bmp ->
            if (bmp.height == targetHeight) bmp
            else {
                val ratio = targetHeight.toFloat() / bmp.height.toFloat()
                Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).roundToInt(), targetHeight, true)
                    .also { bmp.recycle() }
            }
        }
        val overlapFraction = 0.18f
        val totalWidth = scaled.first().width + scaled.drop(1).sumOf {
            (it.width * (1f - overlapFraction)).roundToInt()
        }
        val result = Bitmap.createBitmap(totalWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        var drawX = 0f
        scaled.forEachIndexed { idx, bmp ->
            canvas.drawBitmap(bmp, drawX, 0f, null)
            drawX += if (idx == 0) bmp.width * (1f - overlapFraction)
            else bmp.width * (1f - overlapFraction)
            bmp.recycle()
        }

        val values = createPhotoContentValues("_PANO")
        val outUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (outUri != null) {
            context.contentResolver.openOutputStream(outUri)?.use { out ->
                result.compress(Bitmap.CompressFormat.JPEG, 96, out)
            }
        }
        result.recycle()
        outUri
    }

    private fun readExifRotationDegrees(uri: Uri): Float = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    } catch (_: Exception) {
        0f
    }

    private fun queryAll(collection: Uri, relativePath: String, isVideo: Boolean): List<MediaItem> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$relativePath%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        val items = mutableListOf<MediaItem>()

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    items.add(
                        MediaItem(
                            uri = ContentUris.withAppendedId(collection, id),
                            isVideo = isVideo,
                            displayName = cursor.getString(nameCol) ?: "ChhayaMedia",
                            dateAddedSec = cursor.getLong(dateCol),
                            sizeBytes = cursor.getLong(sizeCol)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return items
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> "—"
        bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
        else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    companion object {
        const val PHOTOS_RELATIVE_PATH = "DCIM/ChhayaCam"
        const val VIDEOS_RELATIVE_PATH = "Movies/ChhayaCam"
    }
}
