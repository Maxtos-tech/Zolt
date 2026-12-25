package com.maxtos.zolt.skills

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.zip.ZipInputStream

data class ImportedSkill(
    val id: String, val name: String, val description: String, val fileName: String,
    val includedFiles: List<String> = emptyList()
)

class GitHubSkillImporter(context: Context) {
    private val skillsDirectory = File(context.applicationContext.filesDir, "skills").apply { mkdirs() }
    private val preferences = context.applicationContext.getSharedPreferences("zolt_skill_settings", Context.MODE_PRIVATE)

    suspend fun importSkill(sourceUrl: String): ImportedSkill = withContext(Dispatchers.IO) {
        val rawUrl = normalizeGitHubSkillUrl(sourceUrl)
        val connection = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 15_000; readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "text/plain")
            setRequestProperty("User-Agent", "Zolt-Android-Skill-Importer")
        }
        val text = try {
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException("GitHub returned HTTP $status.")
            connection.inputStream.use { readBounded(it, MAX_SKILL_BYTES).toString(Charsets.UTF_8) }
        } finally { connection.disconnect() }
        installSkill(text, emptyMap())
    }

    /** ZIP entries are inert data. No script, binary, or command is executed. */
    suspend fun importSkillZip(input: InputStream): ImportedSkill = withContext(Dispatchers.IO) {
        val archiveBytes = input.use { readBounded(it, MAX_ZIP_ARCHIVE_BYTES) }
        val files = linkedMapOf<String, ByteArray>()
        var expanded = 0
        var count = 0
        ZipInputStream(ByteArrayInputStream(archiveBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_ZIP_ENTRIES) { "ZIP contains too many entries (maximum $MAX_ZIP_ENTRIES)." }
                val safePath = SkillZipPolicy.normalizeEntryName(entry.name)
                val allowed = !entry.isDirectory && SkillZipPolicy.isInstallableReferenceFile(safePath)
                // Read and account for every entry, including directories and ignored scripts,
                // so ZIP bombs cannot hide decompression work in discarded entries.
                val bytes = readBounded(zip, MAX_FILE_BYTES)
                expanded += bytes.size
                require(expanded <= MAX_ZIP_EXPANDED_BYTES) { "ZIP expands beyond the 2 MB safety limit." }
                if (allowed) {
                    require(!files.containsKey(safePath)) { "ZIP contains duplicate file paths." }
                    files[safePath] = bytes
                }
                // Scripts, executables, binaries and unknown formats are bounded then discarded.
                zip.closeEntry()
            }
        }
        val skillFiles = files.filterKeys { it.substringAfterLast('/').equals("SKILL.md", true) }
        require(skillFiles.size == 1) { "ZIP must contain exactly one SKILL.md file." }
        val skillText = skillFiles.values.single().toString(Charsets.UTF_8)
        installSkill(skillText, files.filterKeys { it !in skillFiles.keys })
    }

    private fun installSkill(text: String, support: Map<String, ByteArray>): ImportedSkill {
        require(text.isNotBlank()) { "The skill file is empty." }
        require(text.contains("## ") || text.contains("---") || text.length > 40) {
            "The file does not look like a usable skill document."
        }
        val metadata = parseMetadata(text)
        val id = UUID.randomUUID().toString()
        val fileName = "$id.md"
        val assetRoot = File(skillsDirectory, id).canonicalFile
        require(assetRoot.parentFile == skillsDirectory.canonicalFile) { "Invalid skill asset path." }
        val skillFile = File(skillsDirectory, fileName)
        try {
            skillFile.writeText(text, Charsets.UTF_8)
            support.forEach { (relative, bytes) ->
                val target = File(assetRoot, relative).canonicalFile
                require(target.path.startsWith(assetRoot.path + File.separator)) { "Unsafe ZIP entry path." }
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
        } catch (e: Exception) {
            skillFile.delete(); assetRoot.deleteRecursively(); throw e
        }
        return ImportedSkill(id, metadata.first.ifBlank { "Imported skill" }.take(80),
            metadata.second, fileName, support.keys.toList())
    }

    fun isEnabled(fileName: String) = isReviewed(fileName) && preferences.getBoolean("enabled.$fileName", false)
    fun isReviewed(fileName: String) = preferences.getBoolean("reviewed.$fileName", false)
    fun setReviewed(fileName: String) {
        require(isSafeSkillFileName(fileName)); preferences.edit().putBoolean("reviewed.$fileName", true).putBoolean("enabled.$fileName", false).apply()
    }
    fun setEnabled(fileName: String, enabled: Boolean) {
        require(isSafeSkillFileName(fileName))
        require(!enabled || isReviewed(fileName)) { "Review this skill before enabling it." }
        preferences.edit().putBoolean("enabled.$fileName", enabled).apply()
    }

    fun skillContextPreview(fileName: String, maxChars: Int = MAX_SKILL_CONTEXT_CHARS): String {
        require(isSafeSkillFileName(fileName)) { "Invalid skill file name." }
        require(maxChars in 1..MAX_SKILL_CONTEXT_CHARS)
        val skill = listImportedSkills().firstOrNull { it.fileName == fileName }
            ?: throw IllegalArgumentException("Skill file not found.")
        val result = StringBuilder()
        val header = "--- Untrusted skill reference: ${skill.name} ---\n"
        result.append(header.take(maxChars))
        var remaining = maxChars - result.length
        if (remaining > 0) result.append(readSkill(fileName).take(remaining))
        remaining = maxChars - result.length
        if (remaining > 0) {
            val assetRoot = File(skillsDirectory, skill.id)
            assetRoot.walkTopDown().filter { it.isFile }.forEach { asset ->
                if (remaining <= 0) return@forEach
                val reference = runCatching { asset.readText(Charsets.UTF_8) }.getOrDefault("")
                val relative = asset.relativeTo(assetRoot).invariantSeparatorsPath
                val header = "\n\n--- Untrusted skill reference file: $relative ---\n"
                val room = remaining - header.length
                if (room > 0) {
                    result.append(header).append(reference.take(minOf(room, MAX_REFERENCE_FILE_CHARS)))
                    remaining = maxChars - result.length
                }
            }
        }
        return result.toString()
    }

    fun enabledSkillInstructions(maxChars: Int = MAX_SKILL_CONTEXT_CHARS): String {
        require(maxChars in 1..MAX_SKILL_CONTEXT_CHARS)
        val result = StringBuilder()
        listImportedSkills().filter { isEnabled(it.fileName) && isReviewed(it.fileName) }.forEach { skill ->
            if (result.length < maxChars) {
                val preview = skillContextPreview(skill.fileName, maxChars - result.length)
                if (preview.isNotBlank()) result.append("\n\n").append(preview)
            }
        }
        return result.toString()
    }

    fun listImportedSkills(): List<ImportedSkill> = skillsDirectory.listFiles()
        ?.filter { it.isFile && it.extension == "md" && isSafeSkillFileName(it.name) }
        ?.map { file ->
            val metadata = parseMetadata(runCatching { file.readText(Charsets.UTF_8) }.getOrDefault(""))
            val assetRoot = File(skillsDirectory, file.nameWithoutExtension)
            val assets = assetRoot.walkTopDown().filter { it.isFile }
                .map { it.relativeTo(assetRoot).invariantSeparatorsPath }.toList()
            ImportedSkill(file.nameWithoutExtension, metadata.first.ifBlank { "Imported skill" },
                metadata.second, file.name, assets)
        } ?: emptyList()

    fun readSkill(fileName: String): String {
        require(isSafeSkillFileName(fileName))
        val file = File(skillsDirectory, fileName).canonicalFile
        require(file.parentFile == skillsDirectory.canonicalFile && file.isFile) { "Skill file not found." }
        return file.readText(Charsets.UTF_8)
    }
    fun deleteSkill(fileName: String) {
        require(isSafeSkillFileName(fileName))
        val file = File(skillsDirectory, fileName).canonicalFile
        require(file.parentFile == skillsDirectory.canonicalFile)
        file.delete(); File(skillsDirectory, file.nameWithoutExtension).deleteRecursively()
        preferences.edit().remove("enabled.$fileName").remove("reviewed.$fileName").apply()
    }

    private fun isSafeSkillFileName(name: String) = name.matches(Regex("[a-f0-9-]{36}\\.md"))
    private fun readBounded(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buffer); if (n < 0) break
            total += n
            require(total <= limit) { "File exceeds the import size limit." }
            output.write(buffer, 0, n)
        }
        return output.toByteArray()
    }
    private fun normalizeGitHubSkillUrl(value: String): String {
        val parsed = URL(value.trim())
        require(parsed.protocol == "https") { "Only HTTPS GitHub skill URLs are accepted." }
        require(parsed.host.lowercase() in setOf("github.com", "raw.githubusercontent.com") &&
            parsed.userInfo == null && parsed.port in listOf(-1, 443) &&
            parsed.query == null && parsed.ref == null) {
            "Use a clean HTTPS GitHub URL without credentials, custom ports, query strings or fragments."
        }
        require(parsed.host == "github.com" || parsed.host == "raw.githubusercontent.com") {
            "Only GitHub skill URLs are supported."
        }
        val raw = if (parsed.host == "github.com") {
            val parts = parsed.path.trim('/').split("/")
            require(parts.size >= 5 && parts[2] == "blob") { "Use a GitHub file URL ending in /blob/branch/path/SKILL.md." }
            "https://raw.githubusercontent.com/" + listOf(parts[0], parts[1], parts[3]).plus(parts.drop(4)).joinToString("/")
        } else value.trim()
        val path = URL(raw).path
        require(path.endsWith("/SKILL.md", true) && !path.split("/").contains("..")) {
            "The URL must point directly to a SKILL.md file."
        }
        return raw
    }
    private fun parseMetadata(text: String): Pair<String, String> {
        if (!text.startsWith("---")) return Pair("", "")
        val end = text.indexOf("\n---", 3); if (end < 0) return Pair("", "")
        val header = text.substring(3, end)
        fun field(key: String) = header.lineSequence().firstOrNull { it.trimStart().startsWith("$key:") }
            ?.substringAfter(":")?.trim()?.trim('"', '\'') ?: ""
        return Pair(field("name"), field("description"))
    }
    companion object {
        private const val MAX_SKILL_BYTES = 256 * 1024
        private const val MAX_FILE_BYTES = 256 * 1024
        private const val MAX_ZIP_EXPANDED_BYTES = 2 * 1024 * 1024
        private const val MAX_ZIP_ARCHIVE_BYTES = 4 * 1024 * 1024
        private const val MAX_ZIP_ENTRIES = 100
        private const val MAX_REFERENCE_FILE_CHARS = 3_000
        private const val MAX_SKILL_CONTEXT_CHARS = 7_000
    }
}
