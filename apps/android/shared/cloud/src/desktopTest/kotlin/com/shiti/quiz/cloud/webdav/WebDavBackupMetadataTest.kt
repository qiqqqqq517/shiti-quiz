package com.shiti.quiz.cloud.webdav

import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebDavBackupMetadataTest {
    @Test fun legacyManifestMakesOlderPhoneBackupsVerifiable() {
        val resource = WebDavResource("shiti-quiz-backup-old-android.zip", false, 123, 1000)
        val legacy = WebDavBackupMetadata.indexManifests(sequenceOf(JSONObject().put("backups", JSONArray().put(metadata(resource, "a".repeat(64)))).toString().toByteArray()))
        val resolved = WebDavBackupMetadata.resolve(resource, null, legacy[resource.fileName])
        assertTrue(resolved.integrityAvailable)
        assertEquals("a".repeat(64), resolved.sha256)
        assertEquals("android", resolved.source)
    }

    @Test fun metadataCannotOverrideTheDigestInAnImmutableFileName() {
        val digest = "a".repeat(64)
        val resource = WebDavResource(WebDavPaths.newBackupName(WebDavBackupSource.WINDOWS, 1_800_000_000_000, "0.1.0", digest), false, 123, 1000)
        val resolved = WebDavBackupMetadata.resolve(resource, metadata(resource, "b".repeat(64)), null)
        assertEquals(digest, resolved.sha256)
        assertEquals("windows", resolved.source)
    }

    @Test fun malformedOrUnsafeManifestEntriesNeverBecomeDownloadTargets() {
        val manifest = JSONObject().put("backups", JSONArray().put(JSONObject().put("fileName", "../shiti-quiz-backup-escape.zip"))).toString().toByteArray()
        val index = WebDavBackupMetadata.indexManifests(sequenceOf("invalid json".toByteArray(), manifest))
        assertTrue(index.isEmpty())
    }

    @Test fun mismatchedSizesDoNotSupplyIntegrityForOldBackups() {
        val resource = WebDavResource("shiti-quiz-backup-old-android.zip", false, 123, 1000)
        val resolved = WebDavBackupMetadata.resolve(resource, null, metadata(resource, "a".repeat(64)).put("size", 456))
        assertFalse(resolved.integrityAvailable)
    }

    private fun metadata(resource: WebDavResource, digest: String) = JSONObject().put("fileName", resource.fileName)
        .put("size", resource.sizeBytes).put("sha256", digest).put("source", "android").put("createdAt", 1000)
}
