package com.shiti.quiz.cloud.webdav

import org.json.JSONObject

/** manifest 仅补充已列出的备份信息，不能提供新的远端读写目标。 */
internal object WebDavBackupMetadata {
    const val MAX_ENTRIES = 500

    fun indexManifests(manifests: Sequence<ByteArray>): Map<String, JSONObject> = buildMap {
        manifests.forEach { bytes ->
            val root = parse(bytes)
            val entries = root?.optJSONArray("backups") ?: return@forEach
            if (entries.length() > MAX_ENTRIES) return@forEach
            for (index in 0 until entries.length()) {
                val entry = entries.optJSONObject(index) ?: continue
                val name = entry.optString("fileName")
                if (WebDavPaths.isBackup(name)) put(name, entry)
            }
        }
    }

    fun parse(bytes: ByteArray?): JSONObject? = bytes?.let {
        runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull()
    }

    fun resolve(resource: WebDavResource, sidecar: JSONObject?, legacy: JSONObject?): WebDavBackupEntry {
        val indexed = sidecar?.let { WebDavBackupEntry.fromMetadataJson(it, resource) }
            ?: legacy?.let { WebDavBackupEntry.fromMetadataJson(it, resource) }
        val fallback = WebDavPaths.fallbackEntry(resource)
        return if (indexed != null && (fallback.sha256 == null || WebDavPaths.equalSha256(fallback.sha256, indexed.sha256!!))) indexed else fallback
    }
}
