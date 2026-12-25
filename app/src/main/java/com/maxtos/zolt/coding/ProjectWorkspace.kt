package com.maxtos.zolt.coding

import android.content.Context
import java.io.File
import java.security.MessageDigest

data class WorkspaceProject(val name: String)
data class WorkspaceFile(val path: String, val bytes: Long)

/** Private, device-local project storage. No network or shell execution is performed here. */
class ProjectWorkspace(context: Context) {
    private val root = File(context.filesDir, "zolt_projects").apply { mkdirs() }
    private val maxBytes = 1_048_576L
    private val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties")

    fun projects(): List<WorkspaceProject> = root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
        ?.sortedBy { it.name.lowercase() }?.map { WorkspaceProject(it.name) }.orEmpty()

    fun createProject(nameInput: String): WorkspaceProject {
        val name = nameInput.trim()
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,47}"))) { "Use a project name with 1–48 safe characters." }
        require(File(root, name).mkdir()) { "Project already exists or could not be created." }
        return WorkspaceProject(name)
    }

    fun files(project: String): List<WorkspaceFile> {
        val dir = projectDir(project)
        val out = mutableListOf<WorkspaceFile>()
        dir.walkTopDown().onEnter { f -> f == dir || (!f.name.startsWith(".") && f.name !in setOf("build", ".gradle", ".git", ".idea")) }
            .forEach { f -> if (f.isFile && safePath(f.relativeTo(dir).invariantSeparatorsPath)) {
                out += WorkspaceFile(f.relativeTo(dir).invariantSeparatorsPath, f.length())
                require(out.size <= 500) { "Workspace file limit (500) reached." }
            } }
        return out.sortedBy { it.path }
    }

    fun read(project: String, path: String): String {
        val f = resolve(project, path)
        require(f.isFile && f.length() <= maxBytes) { "File is missing or larger than the 1 MB editor limit." }
        return f.readText(Charsets.UTF_8)
    }

    fun createFile(project: String, path: String) {
        val f = resolve(project, path)
        require(!f.exists()) { "File already exists." }
        require(files(project).size < 500) { "Workspace file limit reached." }
        f.parentFile?.mkdirs()
        require(f.createNewFile()) { "Could not create file." }
    }

    fun saveReviewed(project: String, path: String, content: String) {
        require(content.toByteArray(Charsets.UTF_8).size <= maxBytes) { "File exceeds 1 MB editor limit." }
        val f = resolve(project, path)
        require(f.isFile && f.length() <= maxBytes) { "File is missing or too large." }
        val old = f.readText(Charsets.UTF_8)
        val history = File(projectDir(project), ".zolt-history").apply { mkdirs() }
        val key = MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
        File(history, "$key-${System.currentTimeMillis()}.bak").writeText(old, Charsets.UTF_8)
        val temp = File(f.parentFile, ".${f.name}.zolt-tmp")
        try {
            temp.writeText(content, Charsets.UTF_8)
            check(temp.renameTo(f)) { "Could not replace file safely." }
        } finally { temp.delete() }
    }

    fun undo(project: String, path: String): Boolean {
        val f = resolve(project, path)
        val key = MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
        val history = File(projectDir(project), ".zolt-history")
        val backup = history.listFiles()?.filter { it.name.startsWith("$key-") && it.name.endsWith(".bak") }?.maxByOrNull { it.lastModified() } ?: return false
        val temp = File(f.parentFile, ".${f.name}.zolt-restore")
        temp.writeText(backup.readText(Charsets.UTF_8), Charsets.UTF_8)
        check(temp.renameTo(f)) { temp.delete(); "Could not restore backup." }
        backup.delete()
        return true
    }

    private fun projectDir(name: String): File {
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,47}"))) { "Invalid project." }
        val d = File(root, name).canonicalFile
        require(d.parentFile == root.canonicalFile && d.isDirectory) { "Project not found." }
        return d
    }

    private fun resolve(project: String, raw: String): File {
        val path = raw.trim().replace('\\', '/')
        require(path.isNotBlank() && path.length <= 240 && !path.startsWith("/") && !path.contains(":")) { "Use a relative file path." }
        require(path.split('/').none { it.isBlank() || it == "." || it == ".." }) { "Path traversal is blocked." }
        require(safePath(path)) { "Sensitive or generated files are protected." }
        val dir = projectDir(project)
        val f = File(dir, path).canonicalFile
        require(f.path.startsWith(dir.path + File.separator)) { "Path escapes workspace." }
        return f
    }

    private fun safePath(path: String): Boolean {
        val parts = path.split('/')
        return parts.none { p ->
            p in blocked || (p.startsWith(".") && p != ".gitignore") ||
                listOf(".jks", ".keystore", ".p12", ".pem", ".key").any { p.endsWith(it, true) }
        }
    }
}
