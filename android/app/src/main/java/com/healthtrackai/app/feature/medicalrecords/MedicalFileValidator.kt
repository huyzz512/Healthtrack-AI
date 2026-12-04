package com.healthtrackai.app.feature.medicalrecords

import java.util.Locale

data class MedicalFileFormat(
    val displayName: String,
    val contentType: String,
    val extension: String,
)

class MedicalFileValidationException(
    val code: String,
    override val message: String,
) : IllegalArgumentException(message)

object MedicalFileValidator {
    const val MAX_FILE_BYTES = 10_000_000L

    fun resolveFormat(displayName: String, declaredMimeType: String?): MedicalFileFormat {
        val basename = displayName.trim()
        val codePoints = basename.codePointCount(0, basename.length)
        if (basename.isBlank() ||
            codePoints !in 1..255 ||
            basename.contains('/') ||
            basename.contains('\\') ||
            containsControlCharacter(basename)
        ) {
            invalid("Tên tệp không hợp lệ. Hãy chọn lại tệp.")
        }

        val extension = basename.substringAfterLast('.', missingDelimiterValue = "")
            .lowercase(Locale.ROOT)
        val expectedMime = when (extension) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            else -> unsupported()
        }
        val declared = declaredMimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        val normalizedDeclared = if (declared == "image/jpg") "image/jpeg" else declared
        if (normalizedDeclared.isNotEmpty() &&
            normalizedDeclared != "application/octet-stream" &&
            normalizedDeclared != expectedMime
        ) {
            unsupported()
        }

        return MedicalFileFormat(
            displayName = basename,
            contentType = expectedMime,
            extension = extension,
        )
    }

    fun validateSize(sizeBytes: Long) {
        if (sizeBytes < 0L) invalid("Không đọc được kích thước tệp.")
        if (sizeBytes == 0L) invalid("Tệp rỗng không được chấp nhận.")
        if (sizeBytes > MAX_FILE_BYTES) {
            throw MedicalFileValidationException("FILE_TOO_LARGE", "Tệp vượt quá giới hạn 10.000.000 byte.")
        }
    }

    fun validateSignature(format: MedicalFileFormat, sizeBytes: Long, signature: ByteArray) {
        validateSize(sizeBytes)
        val valid = when (format.contentType) {
            "application/pdf" -> signature.startsWith(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D))
            "image/jpeg" -> signature.startsWith(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            "image/png" -> signature.startsWith(
                byteArrayOf(
                    0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                ),
            )
            else -> false
        }
        if (!valid) unsupported()
    }

    fun formatForContentType(contentType: String): MedicalFileFormat = when (contentType.substringBefore(';').trim().lowercase(Locale.ROOT)) {
        "application/pdf" -> MedicalFileFormat("medical-document.pdf", "application/pdf", "pdf")
        "image/jpeg" -> MedicalFileFormat("medical-document.jpg", "image/jpeg", "jpg")
        "image/png" -> MedicalFileFormat("medical-document.png", "image/png", "png")
        else -> unsupported()
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun containsControlCharacter(value: String): Boolean {
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            if (Character.isISOControl(codePoint)) return true
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun invalid(message: String): Nothing =
        throw MedicalFileValidationException("VALIDATION_FAILED", message)

    private fun unsupported(): Nothing =
        throw MedicalFileValidationException(
            "FILE_TYPE_UNSUPPORTED",
            "Chỉ hỗ trợ tệp PDF, JPG, JPEG hoặc PNG đúng định dạng.",
        )
}
