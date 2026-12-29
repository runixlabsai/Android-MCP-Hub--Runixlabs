package com.example.protocol

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

enum class DiffKind { SAME, ADDED, REMOVED, CHANGED }

data class JsonDiffLine(
    val path: String,
    val kind: DiffKind,
    val leftValue: String,
    val rightValue: String,
)

/**
 * Lightweight recursive JSON diff utility for comparing canary vs. primary,
 * shadow-mirror frames, or retried traffic log payloads.
 */
object JsonDiffUtil {
    fun diff(leftJson: String, rightJson: String): List<JsonDiffLine> {
        val left = runCatching { JSONTokener(leftJson.ifBlank { "{}" }).nextValue() }.getOrElse { leftJson }
        val right = runCatching { JSONTokener(rightJson.ifBlank { "{}" }).nextValue() }.getOrElse { rightJson }
        val out = mutableListOf<JsonDiffLine>()
        compare("$", left, right, out)
        return out
    }

    private fun compare(path: String, l: Any?, r: Any?, out: MutableList<JsonDiffLine>) {
        when {
            l is JSONObject && r is JSONObject -> {
                val keys = (l.keys().asSequence().toSet() + r.keys().asSequence().toSet()).sorted()
                keys.forEach { k ->
                    val hasL = l.has(k)
                    val hasR = r.has(k)
                    val child = if (path == "$") k else "$path.$k"
                    when {
                        !hasL && hasR -> out.add(JsonDiffLine(child, DiffKind.ADDED, "", r.opt(k)?.toString() ?: "null"))
                        hasL && !hasR -> out.add(JsonDiffLine(child, DiffKind.REMOVED, l.opt(k)?.toString() ?: "null", ""))
                        else -> compare(child, l.opt(k), r.opt(k), out)
                    }
                }
            }
            l is JSONArray && r is JSONArray -> {
                val maxLen = maxOf(l.length(), r.length())
                for (i in 0 until maxLen) {
                    val child = "$path[$i]"
                    when {
                        i >= l.length() -> out.add(JsonDiffLine(child, DiffKind.ADDED, "", r.opt(i)?.toString() ?: "null"))
                        i >= r.length() -> out.add(JsonDiffLine(child, DiffKind.REMOVED, l.opt(i)?.toString() ?: "null", ""))
                        else -> compare(child, l.opt(i), r.opt(i), out)
                    }
                }
            }
            else -> {
                val ls = l?.toString() ?: "null"
                val rs = r?.toString() ?: "null"
                if (ls == rs) out.add(JsonDiffLine(path, DiffKind.SAME, ls, rs))
                else out.add(JsonDiffLine(path, DiffKind.CHANGED, ls, rs))
            }
        }
    }
}
