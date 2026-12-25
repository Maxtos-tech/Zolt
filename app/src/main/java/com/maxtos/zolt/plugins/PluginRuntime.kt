package com.maxtos.zolt.plugins

/**
 * Zolt's safe plugin host.
 *
 * Plugins are declarative capabilities, not downloaded executable APKs, scripts,
 * shell commands, or arbitrary JVM code. Every action is resolved through this
 * allow-listed host registry and requires an explicit per-plugin approval.
 */
data class BuiltInPlugin(
    val id: String,
    val name: String,
    val description: String,
    val actions: List<String>,
    val offline: Boolean,
    val requestedCapabilities: Set<ZoltCapability> = emptySet()
)

data class PluginRunResult(val success: Boolean, val output: String)
data class PluginAuditEvent(val timestamp: Long, val pluginId: String, val action: String, val outcome: String)

class PluginRuntime(\n    private val preferences: android.content.SharedPreferences,\n    private val permissionStore: PluginPermissionStore? = null\n) {
    private val catalog = listOf(
        BuiltInPlugin("zolt.calculator", "Calculator", "Evaluate arithmetic expressions offline.", listOf("calculate"), true),
        BuiltInPlugin("zolt.text", "Text tools", "Count words, change case, and reverse text offline.", listOf("uppercase", "lowercase", "word_count", "reverse"), true)
    )

    fun plugins(): List<BuiltInPlugin> = catalog

    fun isApproved(id: String): Boolean = preferences.getBoolean("plugin.approved.$id", false)

    fun setApproved(id: String, approved: Boolean) {
        require(catalog.any { it.id == id }) { "Unknown plugin." }
        preferences.edit().putBoolean("plugin.approved.$id", approved).apply()
        recordAudit(id, "permission", if (approved) "approved by user" else "revoked by user")
    }

    fun auditEvents(): List<PluginAuditEvent> = runCatching {
        val array = org.json.JSONArray(preferences.getString("plugin.audit", "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            PluginAuditEvent(item.optLong("timestamp"), item.optString("pluginId"), item.optString("action"), item.optString("outcome"))
        }
    }.getOrDefault(emptyList())

    @Synchronized
    private fun recordAudit(pluginId: String, action: String, outcome: String) {
        val events = org.json.JSONArray()
        auditEvents().takeLast(99).forEach { event ->
            events.put(org.json.JSONObject().put("timestamp", event.timestamp).put("pluginId", event.pluginId).put("action", event.action).put("outcome", event.outcome))
        }
        events.put(org.json.JSONObject().put("timestamp", System.currentTimeMillis()).put("pluginId", pluginId).put("action", action).put("outcome", outcome.take(300)))
        preferences.edit().putString("plugin.audit", events.toString()).apply()
    }

    fun execute(pluginId: String, action: String, input: String): PluginRunResult {
        val plugin = catalog.firstOrNull { it.id == pluginId }
            ?: return PluginRunResult(false, "Plugin is not installed.")
        if (!isApproved(pluginId)) {
            recordAudit(pluginId, action, "denied: plugin not approved")
            return PluginRunResult(false, "Approve this plugin in Plugins before running it.")
        }
        if (action !in plugin.actions) {
            recordAudit(pluginId, action, "denied: action not allow-listed")
            return PluginRunResult(false, "Action is not declared by this plugin.")
        }
        val missingCapability = plugin.requestedCapabilities.firstOrNull {
            permissionStore?.isGranted(pluginId, it) != true
        }
        if (missingCapability != null) {
            recordAudit(pluginId, action, "denied: missing capability ${missingCapability.name}")
            return PluginRunResult(false, "Permission required: ${missingCapability.label}. Grant it in Security & permissions.")
        }
        if (input.length > 10_000) {
            recordAudit(pluginId, action, "denied: input limit exceeded")
            return PluginRunResult(false, "Plugin input exceeds the 10,000 character safety limit.")
        }
        return runCatching {
            val output = when (pluginId) {
                "zolt.calculator" -> calculate(input)
                "zolt.text" -> when (action) {
                    "uppercase" -> input.uppercase()
                    "lowercase" -> input.lowercase()
                    "word_count" -> input.trim().split(Regex("\\s+")).count { it.isNotBlank() }.toString()
                    "reverse" -> input.reversed()
                    else -> error("Unsupported text action.")
                }
                else -> error("No host implementation exists for this plugin.")
            }
            recordAudit(pluginId, action, "completed")
            PluginRunResult(true, output.take(10_000))
        }.getOrElse {
            recordAudit(pluginId, action, "failed: " + (it.message ?: "unknown error"))
            PluginRunResult(false, it.message ?: "Plugin action failed.")
        }
    }

    // Small recursive-descent parser: arithmetic only; no eval, reflection, or scripting.
    private fun calculate(source: String): String {
        val parser = ArithmeticParser(source)
        val value = parser.parse()
        require(value.isFinite()) { "Result is not finite." }
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    private class ArithmeticParser(private val source: String) {
        private var index = 0
        fun parse(): Double {
            require(source.length in 1..200) { "Enter an expression of 1–200 characters." }
            val result = expression()
            spaces()
            require(index == source.length) { "Unsupported character at position ${index + 1}." }
            return result
        }
        private fun expression(): Double {
            var value = term()
            while (true) {
                spaces()
                value = when (peek()) {
                    '+' -> { index++; value + term() }
                    '-' -> { index++; value - term() }
                    else -> return value
                }
            }
        }
        private fun term(): Double {
            var value = factor()
            while (true) {
                spaces()
                value = when (peek()) {
                    '*' -> { index++; value * factor() }
                    '/' -> { index++; val divisor = factor(); require(divisor != 0.0) { "Division by zero." }; value / divisor }
                    '%' -> { index++; val divisor = factor(); require(divisor != 0.0) { "Division by zero." }; value % divisor }
                    else -> return value
                }
            }
        }
        private fun factor(): Double {
            spaces()
            if (peek() == '+') { index++; return factor() }
            if (peek() == '-') { index++; return -factor() }
            if (peek() == '(') {
                index++
                val value = expression()
                spaces()
                require(peek() == ')') { "Missing closing parenthesis." }
                index++
                return value
            }
            val start = index
            while (peek()?.let { it.isDigit() || it == '.' } == true) index++
            require(index > start) { "Expected a number at position ${index + 1}." }
            return source.substring(start, index).toDouble()
        }
        private fun spaces() { while (peek()?.isWhitespace() == true) index++ }
        private fun peek(): Char? = source.getOrNull(index)
    }
}


/** Tool bridge exposed to compatible on-device models. Each call is still permission-gated. */
class ZoltOfflineTools(private val runtime: PluginRuntime) : com.google.ai.edge.litertlm.ToolSet {
    @com.google.ai.edge.litertlm.Tool(description = "Evaluate a basic arithmetic expression using the approved offline calculator plugin.")
    fun calculate(@com.google.ai.edge.litertlm.ToolParam(description = "Arithmetic expression using numbers, parentheses, +, -, *, / or %.") expression: String): String =
        runtime.execute("zolt.calculator", "calculate", expression).output

    @com.google.ai.edge.litertlm.Tool(description = "Transform text using the approved offline text tools plugin.")
    fun transformText(
        @com.google.ai.edge.litertlm.ToolParam(description = "One of uppercase, lowercase, word_count, reverse.") action: String,
        @com.google.ai.edge.litertlm.ToolParam(description = "Text to transform.") text: String
    ): String {
        if (action !in listOf("uppercase", "lowercase", "word_count", "reverse")) return "Unsupported action."
        return runtime.execute("zolt.text", action, text).output
    }
}
