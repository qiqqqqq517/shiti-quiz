package com.shiti.quiz.importer.parser

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

/** Only the application context is kept by the bundled PDF resource loader. */
object AndroidPdfTextSupport {
    fun initialize(context: Context) {
        PDFBoxResourceLoader.init(context.applicationContext)
    }
}

internal actual object PdfTextExtractor {
    actual fun extract(bytes: ByteArray): String {
        PdfImportPolicy.validateInput(bytes)
        return PDDocument.load(bytes).use { document ->
            PdfImportPolicy.validateDocument(document.numberOfPages, document.currentAccessPermission.canExtractContent())
            val writer = PdfTextWriter()
            PDFTextStripper().apply { sortByPosition = true }.writeText(document, writer)
            writer.toString()
        }
    }
}
