package com.maxtos.zolt.documents

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser

object DocumentContentExtractor {
    fun extract(context: Context, name: String, bytes: ByteArray): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> extractPdf(context, bytes)
            "docx" -> extractDocx(bytes)
            "html", "htm" -> bytes.toString(Charsets.UTF_8)
                .replace(Regex("(?is)<(script|style).*?>.*?</\\1>"), " ")
                .replace(Regex("(?s)<[^>]+>"), " ")
                .replace("&nbsp;", " ").replace("&amp;", "&")
            "rtf" -> bytes.toString(Charsets.UTF_8)
                .replace(Regex("\\\\'[0-9a-fA-F]{2}"), " ")
                .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), " ")
                .replace(Regex("[{}]"), " ")
            else -> bytes.toString(Charsets.UTF_8)
        }
    }

    private fun extractPdf(context: Context, bytes: ByteArray): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        val file = File.createTempFile("zolt-import-", ".pdf", context.cacheDir)
        return try {
            file.writeBytes(bytes)
            PDDocument.load(file).use { document ->
                require(!document.isEncrypted) { "Password-protected PDFs are not supported." }
                require(document.numberOfPages in 1..MAX_PDF_PAGES) {
                    "PDF exceeds the $MAX_PDF_PAGES page extraction limit."
                }
                val output = StringBuilder()
                val boundedWriter = object : java.io.Writer() {
                    override fun write(chars: CharArray, offset: Int, length: Int) {
                        require(output.length + length <= MAX_PDF_TEXT_CHARS) {
                            "PDF extracted text exceeds the safe document limit."
                        }
                        output.append(chars, offset, length)
                    }
                    override fun flush() = Unit
                    override fun close() = Unit
                }
                PDFTextStripper().apply {
                    startPage = 1
                    endPage = document.numberOfPages
                }.writeText(document, boundedWriter)
                output.toString()
            }
        } finally {
            file.delete()
        }
    }

    private fun extractDocx(bytes: ByteArray): String {
        var documentXml: ByteArray? = null
        var entryCount = 0
        var expandedBytes = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val buffer = ByteArray(8192)
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_DOCX_ENTRIES) { "DOCX contains too many ZIP entries." }
                if (!entry.isDirectory) {
                    val isMainDocument = entry.name == "word/document.xml"
                    require(!isMainDocument || documentXml == null) { "DOCX contains duplicate main document entries." }
                    val output = if (isMainDocument) ByteArrayOutputStream() else null
                    var entryBytes = 0L
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        expandedBytes += count
                        require(expandedBytes <= MAX_DOCX_EXPANDED_BYTES) {
                            "DOCX expands beyond the 50 MB safety limit."
                        }
                        if (isMainDocument) {
                            require(entryBytes <= MAX_DOCX_XML_BYTES) {
                                "DOCX document XML exceeds the 10 MB extraction limit."
                            }
                            output!!.write(buffer, 0, count)
                        }
                    }
                    if (isMainDocument) documentXml = output!!.toByteArray()
                }
                zip.closeEntry()
            }
        }
        val xml = documentXml ?: error("This DOCX file has no main document content.")
        val parser = android.util.Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xml), "UTF-8")
        val result = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "t") {
                result.append(parser.nextText()).append(' ')
                require(result.length <= MAX_DOCX_TEXT_CHARS) {
                    "DOCX extracted text exceeds the safe document limit."
                }
            }
            event = parser.next()
        }
        return result.toString()
    }

    private const val MAX_PDF_PAGES = 500
    private const val MAX_PDF_TEXT_CHARS = 1_000_000
    private const val MAX_DOCX_ENTRIES = 1000
    private const val MAX_DOCX_EXPANDED_BYTES = 50L * 1024 * 1024
    private const val MAX_DOCX_XML_BYTES = 10L * 1024 * 1024
    private const val MAX_DOCX_TEXT_CHARS = 1_000_000
}
