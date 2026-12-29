package com.example.protocol

import com.example.security.PluginSecurityManager
import org.json.JSONArray
import org.json.JSONObject

data class SchemaDiffReport(
    val oldHash: String,
    val newHash: String,
    val hasChanges: Boolean,
    val isBreaking: Boolean,
    val addedFields: List<String>,
    val removedFields: List<String>,
    val changedTypes: List<String>,
    val summary: String,
)

/**
 * Tracks JSON Schema versions via SHA-256 hashes and detects breaking parameter drift.
 */
object SchemaDiffEngine {
    fun hashSchema(schemaJson: String): String {
        val canonical = runCatching { JSONObject(schemaJson.ifBlank { "{}" }).toString() }
            .getOrDefault(schemaJson.trim())
        return PluginSecurityManager.sha256Hex(canonical).take(12)
    }

    fun diffSchemas(oldSchemaJson: String, newSchemaJson: String): SchemaDiffReport {
        val oldHash = hashSchema(oldSchemaJson)
        val newHash = hashSchema(newSchemaJson)
        if (oldHash == newHash) {
            return SchemaDiffReport(oldHash, newHash, false, false, emptyList(), emptyList(), emptyList(), "No schema changes")
        }

        val oldProps = extractProps(oldSchemaJson)
        val newProps = extractProps(newSchemaJson)

        val added = newProps.keys.filter { it !in oldProps.keys }.sorted()
        val removed = oldProps.keys.filter { it !in newProps.keys }.sorted()
        val typeChanges = oldProps.keys.intersect(newProps.keys)
            .filter { oldProps[it] != newProps[it] }
            .map { "$it: ${oldProps[it]} → ${newProps[it]}" }
            .sorted()

        val breaking = removed.isNotEmpty() || typeChanges.isNotEmpty()
        val summaryParts = buildList {
            if (removed.isNotEmpty()) add("Removed: ${removed.joinToString()}")
            if (typeChanges.isNotEmpty()) add("Type changed: ${typeChanges.joinToString()}")
            if (added.isNotEmpty()) add("Added: ${added.joinToString()}")
            if (isEmpty()) add("Schema metadata updated")
        }
        return SchemaDiffReport(
            oldHash = oldHash,
            newHash = newHash,
            hasChanges = true,
            isBreaking = breaking,
            addedFields = added,
            removedFields = removed,
            changedTypes = typeChanges,
            summary = summaryParts.joinToString(" · "),
        )
    }

    fun appendHistory(existingHistoryJson: String, hash: String, schemaJson: String): String {
        val arr = runCatching { JSONArray(existingHistoryJson.ifBlank { "[]" }) }.getOrDefault(JSONArray())
        val entry = JSONObject().apply {
            put("hash", hash)
            put("timestampMs", System.currentTimeMillis())
            put("schema", schemaJson.take(2000))
        }
        val next = JSONArray()
        next.put(entry)
        val limit = minOf(arr.length(), 4)
        for (i in 0 until limit) next.put(arr.get(i))
        return next.toString()
    }

    private fun extractProps(schemaJson: String): Map<String, String> = runCatching {
        val obj = JSONObject(schemaJson.ifBlank { "{}" })
        val props = obj.optJSONObject("properties") ?: return emptyMap()
        buildMap {
            props.keys().forEach { key ->
                val type = props.optJSONObject(key)?.optString("type", "any") ?: "any"
                put(key, type)
            }
        }
    }.getOrDefault(emptyMap())
}
