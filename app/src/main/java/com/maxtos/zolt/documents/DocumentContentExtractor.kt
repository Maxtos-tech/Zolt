package com.maxtos.zolt.documents

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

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
                PDFTextStripper().getText(document)
            }
        } finally {
            file.delete()
        }
    }

    private fun extractDocx(bytes: ByteArray): String {
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        var documentXml: ByteArray? = null
        zip.use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                if (entry.name == "word/document.xml") {
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 10 * 1024 * 1024) { "DOCX document XML exceeds the 10 MB extraction limit." }
                        output.write(buffer, 0, count)
                    }
                    documentXml = output.toByteArray()
                    break
                }
            }
        }
        val xml = documentXml ?: error("This DOCX file has no main document content.")
        val factory = XMLInputFactory.newFactory().apply {
            setProperty(XMLInputFactory.SUPPORT_DTD, false)
            setProperty("javax.xml.stream.isSupportingExternalEntities", false)
        }
        val reader = factory.createXMLStreamReader(ByteArrayInputStream(xml))
        val result = StringBuilder()
        while (reader.hasNext()) {
            if (reader.next() == XMLStreamConstants.START_ELEMENT && reader.localName == "t") {
                result.append(reader.elementText).append(' ')
            }
        }
        reader.close()
        return result.toString()
    }
}
