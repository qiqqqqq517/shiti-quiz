package com.shiti.quiz.compose.platform

import com.shiti.quiz.cloud.webdav.WebDavSettings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CloudWorkspaceTargetTest {
    private val saved = WebDavSettings("https://old.example/dav/", "old-user", "/old/", true)

    @Test fun changingAnyConnectionFieldMarksTheLoadedCloudListStale() {
        assertTrue(webDavTargetChanged(saved, saved.copy(baseUrl = "https://new.example/dav/")))
        assertTrue(webDavTargetChanged(saved, saved.copy(username = "new-user")))
        assertTrue(webDavTargetChanged(saved, saved.copy(remoteDirectory = "/new/")))
    }

    @Test fun passwordAndRememberPreferenceDoNotInvalidateTheSavedTarget() {
        assertFalse(webDavTargetChanged(saved, saved.copy(rememberPassword = false)))
        assertFalse(webDavTargetChanged(saved, saved))
    }
}