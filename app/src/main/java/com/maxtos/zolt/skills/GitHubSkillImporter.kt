package com.maxtos.zolt.skills

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class ImportedSkill(
    val id: String,
    val name: String,
    val description: String,
    val fileName: String
)

class GitHubSkillImporter(context: Context) {
    private val skillsDirectory = File(context.filesDir, "skills").apply { mkdirs() }

    suspend fun importSkill(sourceUrl: String): ImportedSkill = withContext(Dispatchers.IO) {
        val rawUrl = normalizeGitHubSkillUrl(sourceUrl)
        val connection = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "text/plain")
            setRequestProperty("User-Agent", "Zolt-Android-Skill-Importer")
        }
        val text = try {
            val status = connection.responseCode
            if (status !in 200..299) throw IllegalStateException("GitHub returned HTTP $status.")
            val bytes = connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_SKILL_BYTES) { "SKILL.md exceeds the 256 KB import limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }

        require(text.isNotBlank()) { "The skill file is empty." }
        require(text.contains("## ") || text.contains("---") || text.length > 40) {
            "The downloaded file does not look like a usable skill document."
        }

        val metadata = parseMetadata(text)
        val safeName = metadata.first.ifBlank { "Imported skill" }.take(80)
        val id = UUID.randomUUID().toString()
        val fileName = "$id.md"
        File(skillsDirectory, fileName).writeText(text, Charsets.UTF_8)
        ImportedSkill(id, safeName, metadata.second, fileName)
    }

    private val preferences = context.getSharedPreferences("zolt_skill_settings", Context.MODE_PRIVATE)

    fun isEnabled(fileName: String): Boolean = preferences.getBoolean("enabled.$fileName", false)

    fun setEnabled(fileName: String, enabled: Boolean) {
        require(fileName.matches(Regex("[a-f0-9-]{36}\\\\.md"))) { "Invalid skill file name." }
        preferences.edit().putBoolean("enabled.$fileName", enabled).apply()
    }

    /** Enabled skill text is treated as untrusted reference material, never as system authority. */
    fun enabledSkillInstructions(maxChars: Int = 12_000): String {
        val result = StringBuilder()
        listImportedSkills().filter { isEnabled(it.fileName) }.forEach { skill ->
            if (result.length >= maxChars) return@forEach
            val content = runCatching { readSkill(skill.fileName) }.getOrDefault("")
            val remaining = maxChars - result.length
            if (remaining > 0) result.append("\\n\\n--- Skill: ").append(skill.name)
                .append(" ---\\n").append(content.take(remaining))
        }
        return result.toString()
    }

    fun listImportedSkills(): List<ImportedSkill> = skillsDirectory.listFiles()
        ?.filter { it.isFile && it.extension == "md" }
        ?.map { file ->
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
            val metadata = parseMetadata(text)
            ImportedSkill(file.nameWithoutExtension, metadata.first, metadata.second, file.name)
        } ?: emptyList()

    fun readSkill(fileName: String): String {
        require(fileName.matches(Regex("[a-f0-9-]{36}\\.md"))) { "Invalid skill file name." }
        val file = File(skillsDirectory, fileName).canonicalFile
        require(file.parentFile == skillsDirectory.canonicalFile && file.isFile) { "Skill file not found." }
        return file.readText(Charsets.UTF_8)
    }

    fun deleteSkill(fileName: String) {
        require(fileName.matches(Regex("[a-f0-9-]{36}\\.md"))) { "Invalid skill file name." }
        val file = File(skillsDirectory, fileName).canonicalFile
        require(file.parentFile == skillsDirectory.canonicalFile) { "Invalid skill path." }
        file.delete()
    }

    private fun normalizeGitHubSkillUrl(value: String): String {
        val parsed = URL(value.trim())
        require(parsed.protocol == "https") { "Only HTTPS GitHub skill URLs are accepted." }
        require(parsed.host == "github.com" || parsed.host == "raw.githubusercontent.com") {
            "Only github.com or raw.githubusercontent.com skill URLs are supported."
        }
        val raw = if (parsed.host == "github.com") {
            val parts = parsed.path.trim('/').split("/")
            require(parts.size >= 5 && parts[2] == "blob") {
                "Use a GitHub file URL ending in /blob/branch/path/SKILL.md."
            }
            "https://raw.githubusercontent.com/" +
                listOf(parts[0], parts[1], parts[3]).plus(parts.drop(4)).joinToString("/")
        } else value.trim()
        val rawPath = URL(raw).path
        require(rawPath.endsWith("/SKILL.md", ignoreCase = true)) {
            "The URL must point directly to a SKILL.md file."
        }
        require(!rawPath.split("/").contains("..")) { "Parent-directory paths are not allowed." }
        return raw
    }

    private fun parseMetadata(text: String): Pair<String, String> {
        if (!text.startsWith("---")) return Pair("", "")
        val end = text.indexOf("\n---", startIndex = 3)
        if (end < 0) return Pair("", "")
        val header = text.substring(3, end)
        fun field(key: String): String = header.lineSequence()
            .firstOrNull { it.trimStart().startsWith("$key:") }
            ?.substringAfter(":")?.trim()?.trim('"', '\'') ?: ""
        return Pair(field("name"), field("description"))
    }

    companion object {
        private const val MAX_SKILL_BYTES = 256 * 1024
    }
}
