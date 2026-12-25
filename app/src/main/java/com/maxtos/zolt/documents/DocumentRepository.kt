package com.maxtos.zolt.documents

import android.content.Context
import android.net.Uri
import com.maxtos.zolt.data.DocumentChunkEntity
import com.maxtos.zolt.data.DocumentDao
import com.maxtos.zolt.data.DocumentEntity
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class IndexedDocument(val id: String, val name: String, val chunks: Int)

class DocumentRepository(private val context: Context, private val dao: DocumentDao) {
    suspend fun importDocument(uri: Uri, displayName: String, mimeType: String): IndexedDocument =
        withContext(Dispatchers.IO) {
            val extension = displayName.substringAfterLast('.', "").lowercase()
            require(extension in setOf("pdf", "txt", "md", "csv", "json", "xml", "html", "htm", "docx", "rtf")) {
                "Supported files: PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML and RTF."
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_FILE_BYTES) { "File is larger than the 25 MB import limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            } ?: error("Unable to read the selected file.")
            require(bytes.isNotEmpty()) { "The selected file is empty." }
            val extracted = DocumentContentExtractor.extract(context, displayName, bytes)
                .replace("\u0000", "").trim()
            require(extracted.isNotBlank()) { "No searchable text was extracted from this file. Scanned PDFs need OCR, which is not included yet." }
            require(extracted.length <= MAX_TEXT_CHARS) { "Extracted text exceeds the safe indexing limit." }
            val id = UUID.randomUUID().toString()
            val chunks = extracted.chunked(CHUNK_SIZE).mapIndexed { index, text ->
                DocumentChunkEntity(documentId = id, chunkIndex = index, content = text)
            }
            try {
                dao.saveDocument(DocumentEntity(id, displayName.take(240), mimeType.take(120), characterCount = extracted.length))
                dao.insertChunks(chunks)
            } catch (failure: Exception) {
                runCatching { dao.deleteChunks(id) }
                runCatching { dao.deleteDocument(id) }
                throw failure
            }
            IndexedDocument(id, displayName, chunks.size)
        }

    suspend fun list(): List<DocumentEntity> = dao.getDocuments()

    suspend fun delete(id: String) {
        dao.deleteChunks(id)
        dao.deleteDocument(id)
    }

    suspend fun relevantContext(query: String, maxCharacters: Int = 7000): String =
        withContext(Dispatchers.IO) {
            val terms = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.length >= 3 }.distinct().take(16)
            if (terms.isEmpty()) return@withContext ""
            val documents = dao.getDocuments().associateBy { it.id }
            val matches = linkedMapOf<Long, Pair<DocumentChunkEntity, Int>>()
            terms.forEach { term ->
                dao.searchChunks(term, 40).forEach { chunk ->
                    val previous = matches[chunk.id]
                    matches[chunk.id] = chunk to ((previous?.second ?: 0) + 1)
                }
            }
            val ranked = matches.values.sortedByDescending { it.second }.take(5)
            val builder = StringBuilder()
            ranked.forEach { (chunk, _) ->
                val doc = documents[chunk.documentId] ?: return@forEach
                val part = "\n[Document: ${doc.displayName}, section ${chunk.chunkIndex + 1}]\n${chunk.content}\n"
                if (builder.length + part.length <= maxCharacters) builder.append(part)
            }
            builder.toString()
        }

    companion object {
        private const val MAX_FILE_BYTES = 25 * 1024 * 1024
        private const val MAX_TEXT_CHARS = 1_000_000
        private const val CHUNK_SIZE = 1800
    }
}
