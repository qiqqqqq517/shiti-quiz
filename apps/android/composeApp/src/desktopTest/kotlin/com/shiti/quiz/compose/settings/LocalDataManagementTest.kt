package com.shiti.quiz.compose.settings

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalDataManagementTest {
    @Test
    fun removingClearedPicturesOnlyDeletesReferencedFilesInsideTheManagedRoot() {
        val temporary = Files.createTempDirectory("shiti-clear-assets").toFile()
        try {
            val root = File(temporary, "question_assets").apply { mkdirs() }
            val referenced = File(root, "referenced.png").apply { writeText("image") }
            val unreferenced = File(root, "keep.png").apply { writeText("image") }
            val external = File(temporary, "external.png").apply { writeText("image") }
            assertTrue(removeClearedQuestionAssets(root, listOf(referenced.path, external.path, "../external.png")))
            assertFalse(referenced.exists())
            assertTrue(unreferenced.exists())
            assertTrue(external.exists())
        } finally {
            temporary.deleteRecursively()
        }
    }

    @Test
    fun removingMissingPicturesIsIdempotentAndDoesNotRemoveDirectories() {
        val root = Files.createTempDirectory("shiti-clear-assets").toFile()
        try {
            val directory = File(root, "keep-directory").apply { mkdirs() }
            assertTrue(removeClearedQuestionAssets(root, listOf(File(root, "missing.png").path, directory.path)))
            assertTrue(root.isDirectory)
            assertTrue(directory.isDirectory)
        } finally {
            root.deleteRecursively()
        }
    }
}
