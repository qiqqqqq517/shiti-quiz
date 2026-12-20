package com.shiti.quiz.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuestionImageDecodeTest {
    @Test
    fun largeImageIsSampledToThePixelBudget() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 8000,
            sourceHeight = 6000,
            targetWidthPx = 1080,
            targetHeightPx = 1920,
            maxPixels = 2_000_000L
        )

        assertEquals(8, sample)
    }

    @Test
    fun smallImageIsNotDownsampled() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 200,
            sourceHeight = 100,
            targetWidthPx = 1080,
            targetHeightPx = 1920,
            maxPixels = 2_000_000L
        )

        assertEquals(1, sample)
    }

    @Test
    fun extremeWideScanIsSampledByTheFittingDimension() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 6000,
            sourceHeight = 1,
            targetWidthPx = 600,
            targetHeightPx = 400,
            maxPixels = 2_000_000L
        )

        assertEquals(8, sample)
        assertTrue(6000 / sample >= 600)
        assertTrue(
            ((6000 + sample - 1) / sample).toLong() *
                ((1 + sample - 1) / sample) <= 2_000_000L
        )
    }

    @Test
    fun extremeTallScanIsSampledByTheFittingDimension() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 1,
            sourceHeight = 6000,
            targetWidthPx = 600,
            targetHeightPx = 400,
            maxPixels = 2_000_000L
        )

        assertEquals(8, sample)
        assertTrue(6000 / sample >= 400)
    }

    @Test
    fun pixelBudgetUsesCeilingDimensions() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 6001,
            sourceHeight = 4001,
            targetWidthPx = 600,
            targetHeightPx = 400,
            maxPixels = 100_000L
        )

        val width = (6001 + sample - 1) / sample
        val height = (4001 + sample - 1) / sample
        assertTrue(width.toLong() * height <= 100_000L)
    }

    @Test
    fun extremeImageStaysUnderThePixelBudget() {
        val sample = calculateQuestionImageSampleSize(
            sourceWidth = 20_000,
            sourceHeight = 20_000,
            targetWidthPx = 1080,
            targetHeightPx = 1920,
            maxPixels = 2_000_000L
        )
        val width = (20_000 + sample - 1) / sample
        val height = (20_000 + sample - 1) / sample

        assertEquals(16, sample)
        assertTrue(width.toLong() * height <= 2_000_000L)
    }

    @Test
    fun missingFileReturnsFailureInsteadOfThrowing() {
        val missing = File.createTempFile("missing-question-image-", ".png")
        missing.delete()
        val result = QuestionImageDecoder.decodeFile(
            path = missing.absolutePath,
            targetWidthPx = 800,
            targetHeightPx = 600,
            maxPixels = 2_000_000L
        )

        assertTrue(result is QuestionImageDecodeResult.Failure)
    }

    @Test
    fun corruptFileReturnsFailure() {
        val file = File.createTempFile("corrupt-question-image-", ".png")
        try {
            file.writeText("not a png")
            val result = QuestionImageDecoder.decodeFile(
                path = file.absolutePath,
                targetWidthPx = 800,
                targetHeightPx = 600,
                maxPixels = 2_000_000L
            )

            assertTrue(result is QuestionImageDecodeResult.Failure)
        } finally {
            file.delete()
        }
    }

    @Test
    fun validImageDecodesSuccessfully() {
        val file = File.createTempFile("question-image-", ".png")
        try {
            file.writeBytes(KNOWN_4X3_PNG_BYTES)
            val result = QuestionImageDecoder.decodeFile(
                path = file.absolutePath,
                targetWidthPx = 800,
                targetHeightPx = 600,
                maxPixels = 2_000_000L
            )

            val bitmap = (result as QuestionImageDecodeResult.Success).bitmap
            assertEquals(4, bitmap.width)
            assertEquals(3, bitmap.height)
            bitmap.recycle()
        } finally {
            file.delete()
        }
    }

    private companion object {
        val KNOWN_4X3_PNG_BYTES: ByteArray = hexToByteArray(
            "89504e470d0a1a0a0000000d49484452000000040000000308020000003b963991" +
                "0000001049444154789c63f8cfc000470c383900f5310bf5357bfb8200000000" +
                "49454e44ae426082"
        )

        fun hexToByteArray(hex: String): ByteArray {
            require(hex.length % 2 == 0) { "hex length must be even" }
            return ByteArray(hex.length / 2) { index ->
                hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
            }
        }
    }
}
