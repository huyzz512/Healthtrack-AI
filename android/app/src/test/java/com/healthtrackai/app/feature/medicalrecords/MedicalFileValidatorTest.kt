package com.healthtrackai.app.feature.medicalrecords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicalFileValidatorTest {
    @Test
    fun acceptsCanonicalPdfAndImageMimeTypes() {
        assertEquals(
            "application/pdf",
            MedicalFileValidator.resolveFormat("report.pdf", "application/pdf").contentType,
        )
        assertEquals(
            "image/jpeg",
            MedicalFileValidator.resolveFormat("image.jpeg", "image/jpeg").contentType,
        )
        assertEquals(
            "image/png",
            MedicalFileValidator.resolveFormat("scan.png", "image/png").contentType,
        )
    }

    @Test
    fun rejectsMismatchedMimeAndPathSeparators() {
        assertFailure("FILE_TYPE_UNSUPPORTED") {
            MedicalFileValidator.resolveFormat("report.pdf", "image/png")
        }
        assertFailure("VALIDATION_FAILED") {
            MedicalFileValidator.resolveFormat("folder/report.pdf", "application/pdf")
        }
        assertFailure("VALIDATION_FAILED") {
            MedicalFileValidator.resolveFormat("folder\\report.pdf", "application/pdf")
        }
    }

    @Test
    fun enforcesDecimalTenMegabyteLimit() {
        MedicalFileValidator.validateSize(MedicalFileValidator.MAX_FILE_BYTES)

        assertFailure("FILE_TOO_LARGE") {
            MedicalFileValidator.validateSize(MedicalFileValidator.MAX_FILE_BYTES + 1)
        }
    }

    @Test
    fun validatesActualFileSignatures() {
        val pdf = MedicalFileValidator.resolveFormat("record.pdf", "application/pdf")
        MedicalFileValidator.validateSignature(pdf, 5, byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D))

        assertFailure("FILE_TYPE_UNSUPPORTED") {
            MedicalFileValidator.validateSignature(pdf, 5, byteArrayOf(1, 2, 3, 4, 5))
        }
    }

    private fun assertFailure(expectedCode: String, action: () -> Unit) {
        val failure = try {
            action()
            error("Expected medical file validation to fail")
        } catch (failure: MedicalFileValidationException) {
            failure
        }
        assertEquals(expectedCode, failure.code)
        assertTrue(failure.message.isNotBlank())
    }
}
