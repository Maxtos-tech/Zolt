package com.maxtos.zolt.coding

import org.json.JSONObject

data class BuilderFileOperation(val action: String, val path: String, val content: String)
data class BuilderPlan(val summary: String, val operations: List<BuilderFileOperation>)
data class ParsedBuilderResponse(val displayText: String, val plan: BuilderPlan)

object BuilderProtocol {
    fun parse(response: String): ParsedBuilderResponse? {
        val markerStart = response.indexOf("<ZOLT_PLAN>")
        if (markerStart < 0) return null
        val jsonStart = response.indexOf('{', markerStart)
        val markerEnd = response.indexOf("</ZOLT_PLAN>", markerStart)
        if (jsonStart < 0 || markerEnd <= jsonStart) return null
        val json = runCatching { JSONObject(response.substring(jsonStart, markerEnd).trim()) }.getOrNull() ?: return null
        val array = json.optJSONArray("operations") ?: return null
        if (array.length() !in 1..20) return null
        val operations = mutableListOf<BuilderFileOperation>()
        val seen = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: return null
            val action = item.optString("action").lowercase()
            val path = item.optString("path").trim()
            val content = item.optString("content")
            if (action !in setOf("create", "update")) return null
            if (path.isBlank() || path.length > 240 || !seen.add(path)) return null
            if (content.toByteArray(Charsets.UTF_8).size > 1_048_576) return null
            operations += BuilderFileOperation(action, path, content)
        }
        val summary = json.optString("summary", "AI-generated project changes").take(500)
        val display = (response.substring(0, markerStart) +
            response.substring(markerEnd + "</ZOLT_PLAN>".length)).trim()
        return ParsedBuilderResponse(display, BuilderPlan(summary, operations))
    }
}
