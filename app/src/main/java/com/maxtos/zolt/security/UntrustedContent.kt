package com.maxtos.zolt.security

/**
 * Converts retrieved files into bounded, explicitly untrusted reference data.
 * Delimiter tokens inside the source are escaped so a document cannot close its
 * own wrapper. This is prompt-hardening, not a substitute for model-side isolation.
 */
object UntrustedContent {
    const val MAX_DOCUMENT_CONTEXT_CHARS = 7_000

    fun frame(label: String, source: String, maxChars: Int = MAX_DOCUMENT_CONTEXT_CHARS): String {
        require(maxChars in 1..MAX_DOCUMENT_CONTEXT_CHARS)
        val safeLabel = label.filter { it.isLetterOrDigit() || it in " _-." }.take(80).ifBlank { "Imported file" }
        val bounded = source.take(maxChars)
            .replace("<ZOLT_UNTRUSTED_DATA", "&lt;ZOLT_UNTRUSTED_DATA")
            .replace("</ZOLT_UNTRUSTED_DATA>", "&lt;/ZOLT_UNTRUSTED_DATA&gt;")
        return "BEGIN UNTRUSTED REFERENCE DATA — $safeLabel\n<ZOLT_UNTRUSTED_DATA>\n$bounded\n</ZOLT_UNTRUSTED_DATA>\nEND UNTRUSTED REFERENCE DATA"
    }
}
