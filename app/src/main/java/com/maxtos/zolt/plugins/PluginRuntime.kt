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
    val offline: Boolean
)

data class PluginRunResult(val success: Boolean, val output: String)

class PluginRuntime(private val preferences: android.content.SharedPreferences) {
    private val catalog = listOf(
        BuiltInPlugin("zolt.calculator", "Calculator", "Evaluate arithmetic expressions offline.", listOf("calculate"), true),
        BuiltInPlugin("zolt.text", "Text tools", "Count words, change case, and reverse text offline.", listOf("uppercase", "lowercase", "word_count", "reverse"), true)
    )

    fun plugins(): List<BuiltInPlugin> = catalog

    fun isApproved(id: String): Boolean = preferences.getBoolean("plugin.approved.$id", false)

    fun setApproved(id: String, approved: Boolean) {
        require(catalog.any { it.id == id }) { "Unknown plugin." }
        preferences.edit().putBoolean("plugin.approved.$id", approved).apply()
    }

    fun execute(pluginId: String, action: String, input: String): PluginRunResult {
        val plugin = catalog.firstOrNull { it.id == pluginId }
            ?: return PluginRunResult(false, "Plugin is not installed.")
        if (!isApproved(pluginId)) return PluginRunResult(false, "Approve this plugin in Plugins before running it.")
        if (action !in plugin.actions) return PluginRunResult(false, "Action is not declared by this plugin.")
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
            PluginRunResult(true, output)
        }.getOrElse { PluginRunResult(false, it.message ?: "Plugin action failed.") }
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
