package com.shiti.quiz.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DesktopPlatformServicesTest {
    @Test fun credentialsAreProtectedAndOrdinarySettingsSurviveReopening() {
        val directory = Files.createTempDirectory("shiti-platform-").toFile()
        try {
            val platform = DesktopPlatformServices(directory)
            platform.saveSetting("webdav.base", "https://example.com/dav/")
            platform.saveSecret("webdav.password", "private-test-password")
            val reopened = DesktopPlatformServices(directory)
            assertEquals("private-test-password", reopened.loadSecret("webdav.password"))
            assertEquals("https://example.com/dav/", reopened.loadSetting("webdav.base"))
            directory.walkTopDown().filter { it.isFile }.forEach { assertFalse(it.readText().contains("private-test-password")) }
            reopened.saveSecret("webdav.password", null)
            assertEquals(null, reopened.loadSecret("webdav.password"))
        } finally { directory.walkBottomUp().forEach { it.delete() } }
    }

    @Test fun importedImagesStayUnderApplicationAssets() {
        val directory = Files.createTempDirectory("shiti-platform-image-").toFile()
        try {
            val platform = DesktopPlatformServices(directory)
            assertFailsWith<IllegalArgumentException> { platform.saveImage("../../escape.png", 1, byteArrayOf(1)) }
            assertEquals(null, platform.decodeImage("../outside.png"))
        } finally { directory.walkBottomUp().forEach { it.delete() } }
    }
}
