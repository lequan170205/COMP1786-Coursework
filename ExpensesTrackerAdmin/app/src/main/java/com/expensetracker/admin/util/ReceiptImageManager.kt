package com.expensetracker.admin.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages receipt image files in the app's internal storage.
 * Files are stored in filesDir/receipts/ and accessed via FileProvider
 * (so CameraX can write to them and other components can read them).
 */
@Singleton
class ReceiptImageManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val receiptsDir: File
        get() = File(context.filesDir, RECEIPTS_DIR).apply { mkdirs() }

    /**
     * Creates a new JPEG file in internal storage and returns both the File
     * and the content:// Uri needed for CameraX output.
     *
     * @return Pair(first=File for writing, second=content Uri for CameraX)
     */
    fun createImageFile(): Pair<File, Uri> {
        val fileName = "receipt_${UUID.randomUUID()}.jpg"
        val file = File(receiptsDir, fileName)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return file to uri
    }

    /**
     * Returns the absolute path string for a given Uri.
     */
    fun getPathFromUri(uri: Uri): String? {
        // The file was created by us, so we can derive the path from the Uri authority
        val fileName = uri.lastPathSegment ?: return null
        val file = File(receiptsDir, fileName)
        return if (file.exists()) file.absolutePath else null
    }

    /**
     * Deletes the receipt image at the given absolute path.
     * @return true if deleted or didn't exist; false on error.
     */
    fun deleteReceipt(path: String): Boolean {
        return try {
            File(path).delete()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks whether a receipt image exists at the given path.
     */
    fun fileExists(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return File(path).exists()
    }

    companion object {
        private const val RECEIPTS_DIR = "receipts"
    }
}
