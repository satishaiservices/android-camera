package `in`.satishyadav.chhayacam.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LastMedia(
    val uri: Uri,
    val isVideo: Boolean,
    val thumbnail: Bitmap?
)

/**
 * Scoped-storage MediaStore helper (API 29+).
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

    suspend fun loadLatestMedia(): LastMedia? = withContext(Dispatchers.IO) {
        val latestPhoto = queryLatest(
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            relativePath = PHOTOS_RELATIVE_PATH,
            isVideo = false
        )
        val latestVideo = queryLatest(
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            relativePath = VIDEOS_RELATIVE_PATH,
            isVideo = true
        )

        val chosen = listOfNotNull(latestPhoto, latestVideo).maxByOrNull { it.dateAdded }
            ?: return@withContext null

        val thumb = try {
            context.contentResolver.loadThumbnail(chosen.uri, Size(256, 256), null)
        } catch (_: Exception) {
            null
        }

        LastMedia(uri = chosen.uri, isVideo = chosen.isVideo, thumbnail = thumb)
    }

    private data class MediaEntry(val uri: Uri, val dateAdded: Long, val isVideo: Boolean)

    private fun queryLatest(collection: Uri, relativePath: String, isVideo: Boolean): MediaEntry? {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("$relativePath%")
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"

        return try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    val dateAdded = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED))
                    MediaEntry(
                        uri = ContentUris.withAppendedId(collection, id),
                        dateAdded = dateAdded,
                        isVideo = isVideo
                    )
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    companion object {
        const val PHOTOS_RELATIVE_PATH = "DCIM/ChhayaCam"
        const val VIDEOS_RELATIVE_PATH = "Movies/ChhayaCam"
    }
}
