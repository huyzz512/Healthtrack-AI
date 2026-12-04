package com.healthtrackai.app.feature.medicalrecords

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.WorkerThread
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class StagedMedicalFile(
    val file: File,
    val originalName: String,
    val contentType: String,
    val sizeBytes: Long,
)

data class CachedMedicalFile(
    val file: File,
    val contentType: String,
)

interface MedicalRecordsCache {
    suspend fun cacheDownload(
        recordId: String,
        input: InputStream,
        contentType: String,
        declaredLength: Long?,
    ): CachedMedicalFile

    fun clearAll()
    fun deleteStagedFile(stagedFile: StagedMedicalFile)
    fun deleteRecordCache(recordId: String)
}

@Singleton
class MedicalRecordsFileCache @Inject constructor(
    @ApplicationContext private val context: Context,
) : MedicalRecordsCache {
    suspend fun stageUpload(contentResolver: ContentResolver, uri: Uri): StagedMedicalFile =
        withContext(Dispatchers.IO) {
            val metadata = readMetadata(contentResolver, uri)
            val format = MedicalFileValidator.resolveFormat(metadata.displayName, metadata.contentType)
            metadata.sizeBytes?.let(MedicalFileValidator::validateSize)

            val stagingDirectory = File(cacheDirectory(), "staging")
            if (!stagingDirectory.exists() && !stagingDirectory.mkdirs()) {
                throw MedicalFileAccessException("Không thể chuẩn bị vùng lưu tạm riêng của ứng dụng.")
            }
            val stagedFile = File(stagingDirectory, "${UUID.randomUUID()}.upload")
            var completed = false
            try {
                val input = contentResolver.openInputStream(uri)
                    ?: throw MedicalFileAccessException("Không đọc được tệp đã chọn. Hãy chọn lại tệp.")
                var bytesCopied = 0L
                input.use { source ->
                    FileOutputStream(stagedFile).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = source.read(buffer)
                            if (count < 0) break
                            bytesCopied += count
                            if (bytesCopied > MedicalFileValidator.MAX_FILE_BYTES) {
                                throw MedicalFileValidationException(
                                    "FILE_TOO_LARGE",
                                    "Tệp vượt quá giới hạn 10.000.000 byte.",
                                )
                            }
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
                val signature = readSignature(stagedFile)
                MedicalFileValidator.validateSignature(format, bytesCopied, signature)
                completed = true
                StagedMedicalFile(stagedFile, format.displayName, format.contentType, bytesCopied)
            } catch (failure: MedicalFileValidationException) {
                throw failure
            } catch (failure: MedicalFileAccessException) {
                throw failure
            } catch (failure: SecurityException) {
                throw MedicalFileAccessException("Quyền đọc tệp đã hết hạn. Hãy chọn lại tệp.", failure)
            } catch (failure: IOException) {
                throw MedicalFileAccessException("Không đọc được tệp đã chọn. Hãy chọn lại tệp.", failure)
            } finally {
                if (!completed) stagedFile.delete()
            }
        }

    override suspend fun cacheDownload(
        recordId: String,
        input: InputStream,
        contentType: String,
        declaredLength: Long?,
    ): CachedMedicalFile = withContext(Dispatchers.IO) {
        val format = MedicalFileValidator.formatForContentType(contentType)
        declaredLength?.takeIf { it >= 0L }?.let(MedicalFileValidator::validateSize)
        val recordDirectory = File(File(cacheDirectory(), DOWNLOAD_DIRECTORY_NAME), requireRecordId(recordId))
        if (!recordDirectory.exists() && !recordDirectory.mkdirs()) {
            throw MedicalFileAccessException("Không thể chuẩn bị bộ nhớ riêng để mở tệp.")
        }
        val downloadedFile = File(recordDirectory, "${UUID.randomUUID()}.${format.extension}")
        var completed = false
        try {
            var bytesCopied = 0L
            input.use { source ->
                FileOutputStream(downloadedFile).use { output ->
                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        bytesCopied += count
                        if (bytesCopied > MedicalFileValidator.MAX_FILE_BYTES) {
                            throw MedicalFileValidationException(
                                "FILE_TOO_LARGE",
                                "Tệp tải về vượt quá giới hạn cho phép.",
                            )
                        }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            MedicalFileValidator.validateSignature(format, bytesCopied, readSignature(downloadedFile))
            completed = true
            CachedMedicalFile(downloadedFile, format.contentType)
        } catch (failure: MedicalFileValidationException) {
            throw failure
        } catch (failure: IOException) {
            throw MedicalFileAccessException("Không thể lưu tệp vào bộ nhớ riêng của ứng dụng.", failure)
        } finally {
            if (!completed) downloadedFile.delete()
        }
    }

    @WorkerThread
    override fun clearAll() {
        val directory = cacheDirectory()
        if (directory.exists() && !directory.deleteRecursively()) {
            throw IOException("Medical document private cache cleanup failed.")
        }
    }

    @WorkerThread
    override fun deleteStagedFile(stagedFile: StagedMedicalFile) {
        deleteOwnedFile(stagedFile.file)
    }

    @WorkerThread
    override fun deleteRecordCache(recordId: String) {
        val recordDirectory = File(File(cacheDirectory(), DOWNLOAD_DIRECTORY_NAME), requireRecordId(recordId))
        if (recordDirectory.exists() && !recordDirectory.deleteRecursively()) {
            throw IOException("Medical document cache cleanup failed.")
        }
    }

    private fun readMetadata(contentResolver: ContentResolver, uri: Uri): SelectedMetadata {
        var displayName: String? = null
        var sizeBytes: Long? = null
        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0) {
                        val size = cursor.getLong(sizeIndex)
                        if (!cursor.isNull(sizeIndex) && size >= 0L) sizeBytes = size
                    }
                }
            }
            return SelectedMetadata(
                displayName = displayName ?: throw MedicalFileValidationException(
                    "VALIDATION_FAILED",
                    "Không xác định được tên tệp. Hãy chọn lại tệp.",
                ),
                contentType = contentResolver.getType(uri),
                sizeBytes = sizeBytes,
            )
        } catch (failure: MedicalFileValidationException) {
            throw failure
        } catch (failure: SecurityException) {
            throw MedicalFileAccessException("Quyền đọc tệp đã hết hạn. Hãy chọn lại tệp.", failure)
        } catch (failure: IOException) {
            throw MedicalFileAccessException("Không đọc được thông tin tệp đã chọn.", failure)
        }
    }

    private fun readSignature(file: File): ByteArray =
        FileInputStream(file).use { input ->
            val signature = ByteArray(SIGNATURE_BYTES)
            var offset = 0
            while (offset < signature.size) {
                val count = input.read(signature, offset, signature.size - offset)
                if (count < 0) break
                offset += count
            }
            signature.copyOf(offset)
        }

    private fun cacheDirectory(): File = File(context.cacheDir, CACHE_DIRECTORY_NAME)

    private fun deleteOwnedFile(file: File) {
        val root = cacheDirectory().canonicalFile
        val target = file.canonicalFile
        if (!target.toPath().startsWith(root.toPath())) {
            throw IOException("Medical document cache path is outside the private cache.")
        }
        if (target.exists() && !target.delete()) {
            throw IOException("Medical document staged-file cleanup failed.")
        }
    }

    private fun requireRecordId(recordId: String): String {
        val parsed = runCatching { UUID.fromString(recordId) }.getOrNull()
        if (parsed == null || parsed.toString() != recordId.lowercase()) {
            throw IllegalArgumentException("Invalid medical document ID.")
        }
        return recordId
    }

    private data class SelectedMetadata(
        val displayName: String,
        val contentType: String?,
        val sizeBytes: Long?,
    )

    private companion object {
        const val CACHE_DIRECTORY_NAME = "healthtrack-medical-records"
        const val DOWNLOAD_DIRECTORY_NAME = "downloads"
        const val COPY_BUFFER_SIZE = 8 * 1024
        const val SIGNATURE_BYTES = 8
    }
}

class MedicalFileAccessException(
    override val message: String,
    cause: Throwable? = null,
) : IOException(message, cause)
