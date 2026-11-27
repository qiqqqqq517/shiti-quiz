package com.shiti.quiz.importer.parser

/** Platform PDF implementations share the same offline extraction and size policy. */
internal expect object PdfTextExtractor {
    fun extract(bytes: ByteArray): String
}
