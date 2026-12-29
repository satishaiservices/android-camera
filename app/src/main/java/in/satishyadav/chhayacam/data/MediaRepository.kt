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
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import `in`.satishyadav.chhayacam.camera.FilmFilter
import `in`.satishyadav.chhayacam.camera.FilmFilterBitmapProcessor
import `in`.satishyadav.chhayacam.camera.MediaExifMetadata
import `in`.satishyadav.chhayacam.camera.MediaItem
import `in`.satishyadav.chhayacam.camera.MediaPagerHelper
import `in`.satishyadav.chhayacam.camera.SaveFolderPolicy
import `in`.satishyadav.chhayacam.camera.WatermarkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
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
 * Scoped-storage MediaStore + optional SAF custom folder + EXIF + film filter/watermark helper.
 */
class MediaRepository(private val context: Context) {

    fun hasPersistedTreePermission(treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        return try {
            val target = Uri.parse(treeUriString)
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == target && perm.isReadPermission && perm.isWritePermission
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resolveFolder(preferences: AppPreferences): SaveFolderPolicy.ResolvedFolder {
        val uriStr = preferences.customSaveFolderUri
        val hasPerm = hasPersistedTreePermission(uriStr)
        return SaveFolderPolicy.resolve(
            customTreeUri = uriStr,
            customDisplayName = preferences.customSaveFolderName,
            hasPersistedPermission = hasPerm
        )
    }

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

    /**
     * Copies a newly captured MediaStore item into the user's selected SAF custom folder,
     * returning the new document URI (or keeping original MediaStore URI on failure).
     */
    suspend fun moveToCustomFolderIfConfigured(
        sourceUri: Uri,
        mimeType: String,
        extension: String,
        preferences: AppPreferences
    ): Uri = withContext(Dispatchers.IO) {
        val folder = resolveFolder(preferences)
        val treeUriString = folder.treeUriString ?: return@withContext sourceUri
        try {
            val treeUri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val displayName = "Chhaya_${timestamp()}.$extension"
            val destUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                displayName
            ) ?: return@withContext sourceUri

            val copied = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                context.contentResolver.openOutputStream(destUri)?.use { output ->
                    input.copyTo(output)
                    true
                } ?: false
            } ?: false

            if (copied) {
                try {
                    context.contentResolver.delete(sourceUri, null, null)
                } catch (_: Exception) {
                }
                destUri
            } else {
                sourceUri
            }
        } catch (_: Exception) {
            sourceUri
        }
    }

    suspend fun loadThumbnail(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.loadThumbnail(uri, Size(256, 256), null)
        } catch (_: Exception) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } catch (_: Exception) {
                null
            }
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

    suspend fun loadLatestMedia(preferences: AppPreferences? = null): LastMedia? = withContext(Dispatchers.IO) {
        val all = loadAllRecentMedia(preferences = preferences, limit = 1)
        val chosen = all.firstOrNull() ?: return@withContext null
        val thumb = loadThumbnail(chosen.uri)
        LastMedia(uri = chosen.uri, isVideo = MediaPagerHelper.isVideoItem(chosen), thumbnail = thumb)
    }

    suspend fun loadAllRecentMedia(
        preferences: AppPreferences? = null,
        limit: Int = 120
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val photos = queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, PHOTOS_RELATIVE_PATH, false)
        val videos = queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, VIDEOS_RELATIVE_PATH, true)
        val customItems = if (preferences != null) {
            val resolved = resolveFolder(preferences)
            resolved.treeUriString?.let { queryCustomTreeFolder(it) }.orEmpty()
        } else {
            emptyList()
        }

        MediaPagerHelper.sortNewestFirst((photos + videos + customItems).distinctBy { it.uri })
            .take(limit)
    }

    suspend fun deleteMedia(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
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

        if (!MediaPagerHelper.isVideoItem(item)) {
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
     * Applies any selected FilmFilter directly to the saved JPEG photo (100% quality),
     * avoiding the unsupported CameraX PREVIEW | IMAGE_CAPTURE CameraEffect target.
     */
    suspend fun applyFilmFilterToJpeg(uri: Uri, filter: FilmFilter) = withContext(Dispatchers.IO) {
        if (filter == FilmFilter.ORIGINAL) return@withContext
        try {
            val bitmap = loadFullBitmap(uri, maxDim = 4096) ?: return@withContext
            val filtered = FilmFilterBitmapProcessor.apply(bitmap, filter)
            if (filtered !== bitmap) bitmap.recycle()

            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                filtered.compress(Bitmap.CompressFormat.JPEG, 100, out)
            }
            filtered.recycle()
        } catch (_: Exception) {
            // Never lose the original photo on post-process errors.
        }
    }

    /**
     * Stamps custom watermark text cleanly into the BOTTOM-LEFT corner of a saved JPEG photo.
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
            val oriented = loadFullBitmap(uri, maxDim = 4096) ?: return@withContext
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
                color = Color.argb(230, 245, 239, 230)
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
        }
    }

    suspend fun enhanceDocumentPhoto(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            val bitmap = loadFullBitmap(uri, maxDim = 2400) ?: return@withContext
            val enhanced = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(enhanced)
            val bw = ColorMatrix().apply { setSaturation(0f) }
            val contrast = 1.45f
            val shift = (-0.5f * contrast + 0.5f) * 255f
            bw.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, shift,
                        0f, contrast, 0f, 0f, shift,
                        0f, 0f, contrast, 0f, shift,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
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
        scaled.forEach { bmp ->
            canvas.drawBitmap(bmp, drawX, 0f, null)
            drawX += bmp.width * (1f - overlapFraction)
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

    private fun queryCustomTreeFolder(treeUriString: String): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        try {
            val treeUri = Uri.parse(treeUriString)
            val parentId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val mime = cursor.getString(mimeCol) ?: continue
                    val isImage = mime.startsWith("image/")
                    val isVideo = mime.startsWith("video/")
                    if (!isImage && !isVideo) continue
                    val docId = cursor.getString(idCol)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    items.add(
                        MediaItem(
                            uri = docUri,
                            isVideo = isVideo,
                            displayName = cursor.getString(nameCol) ?: "ChhayaMedia",
                            dateAddedSec = cursor.getLong(modCol) / 1000L,
                            sizeBytes = cursor.getLong(sizeCol)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return items
    }

    private fun queryMediaStore(collection: Uri, relativePath: String, isVideo: Boolean): List<MediaItem> {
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
