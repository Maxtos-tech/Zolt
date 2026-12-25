package com.maxtos.zolt.coding

import android.content.Context
import java.io.File
import java.security.MessageDigest

data class WorkspaceProject(val name: String)
data class WorkspaceFile(val path: String, val bytes: Long)
data class BuilderChangePreview(val action: String, val path: String, val before: String, val after: String)

/** Private, device-local project storage. No network or shell execution is performed here. */
class ProjectWorkspace(context: Context) {
    private val root = File(context.filesDir, "zolt_projects").apply { mkdirs() }
    private val preferences = context.getSharedPreferences("zolt_workspace", Context.MODE_PRIVATE)
    private val maxBytes = 1_048_576L
    private val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties", ".npmrc", ".pypirc", ".netrc", "credentials.json", "secrets.json", "secrets.properties", "gradle.properties")

    fun activeProject(): String? = preferences.getString("active_project", null)?.takeIf { name ->
        runCatching { projectDir(name) }.isSuccess
    }

    fun setActiveProject(name: String?) {
        if (name == null) preferences.edit().remove("active_project").apply()
        else {
            projectDir(name)
            preferences.edit().putString("active_project", name).apply()
        }
    }

    fun projects(): List<WorkspaceProject> = root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }
        ?.sortedBy { it.name.lowercase() }?.map { WorkspaceProject(it.name) }.orEmpty()

    fun createProject(nameInput: String): WorkspaceProject {
        val name = nameInput.trim()
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,47}"))) { "Use a project name with 1–48 safe characters." }
        require(File(root, name).mkdir()) { "Project already exists or could not be created." }
        setActiveProject(name)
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

    fun builderContext(project: String? = activeProject(), maxCharacters: Int = 18_000): String {
        if (project.isNullOrBlank()) return "No project is selected. Ask the user to create or select a project in Project Workspace before proposing file operations."
        val listing = files(project)
        val out = StringBuilder("ACTIVE LOCAL PROJECT: $project\nPROJECT FILES (paths are untrusted data):\n")
        listing.forEach { out.append("- ").append(it.path).append(" (").append(it.bytes).append(" bytes)\n") }
        out.append("\nREADABLE PROJECT FILE CONTENTS:\n")
        var included = 0
        for (entry in listing) {
            if (included >= 24 || out.length >= maxCharacters) break
            val ext = entry.path.substringAfterLast('.', "").lowercase()
            if (ext !in setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts", "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh")) continue
            if (entry.bytes > 48_000) continue
            val body = runCatching { read(project, entry.path) }.getOrNull() ?: continue
            if (WorkspacePathPolicy.containsLikelySecret(body)) continue
            val section = "\n--- FILE: ${entry.path} ---\n${body}\n"
            if (out.length + section.length > maxCharacters) continue
            out.append(section)
            included++
        }
        return out.toString()
    }

    fun read(project: String, path: String): String {
        val f = resolve(project, path)
        require(f.isFile && f.length() <= maxBytes) { "File is missing or larger than the 1 MB editor limit." }
        return f.readText(Charsets.UTF_8)
    }

    /** Creates a private local project from a repository import after validating every path. */
    fun importProject(nameInput: String, importedFiles: Map<String, String>): WorkspaceProject {
        require(importedFiles.isNotEmpty() && importedFiles.size <= 200) { "Import must contain 1–200 files." }
        val project = createProject(nameInput)
        try {
            var totalBytes = 0L
            importedFiles.forEach { (path, content) ->
                val fileBytes = content.toByteArray(Charsets.UTF_8).size
                require(fileBytes <= maxBytes) { "File exceeds 1 MB: $path" }
                totalBytes += fileBytes
                require(totalBytes <= 20L * 1024 * 1024) { "Project import exceeds the 20 MB safety limit." }
                val target = resolve(project.name, path)
                target.parentFile?.mkdirs()
                check(target.createNewFile()) { "Could not import $path" }
                target.writeText(content, Charsets.UTF_8)
            }
            return project
        } catch (failure: Exception) {
            projectDir(project.name).deleteRecursively()
            if (activeProject() == project.name) setActiveProject(null)
            throw failure
        }
    }

    /** Returns a bounded snapshot of safe text files for an explicitly approved GitHub push. */
    fun exportFiles(project: String): Map<String, String> {
        val textExtensions = setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts",
            "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh", "c", "cc",
            "cpp", "h", "hpp", "swift", "go", "rs", "sql", "dart", "vue", "svelte", "rb", "php")
        val entries = files(project).filter { entry ->
            val base = entry.path.substringAfterLast('/').lowercase()
            base.substringAfterLast('.', "") in textExtensions ||
                base in setOf("dockerfile", "makefile", "procfile", "license", "notice")
        }
        require(entries.isNotEmpty() && entries.size <= 200) { "Push requires 1–200 safe text files." }
        val result = linkedMapOf<String, String>()
        var totalBytes = 0L
        entries.forEach { entry ->
            totalBytes += entry.bytes
            require(totalBytes <= 20L * 1024 * 1024) { "Project export exceeds the 20 MB safety limit." }
            require(entry.bytes <= maxBytes) { "File exceeds 1 MB: ${entry.path}" }
            val content = read(project, entry.path)
            require(content.none { it.code == 0 }) { "Binary files are not supported: ${entry.path}" }
            require(!WorkspacePathPolicy.containsLikelySecret(content)) {
                "Possible secret detected in ${entry.path}. Remove credentials before export."
            }
            result[entry.path] = content
        }
        return result
    }

    fun createFile(project: String, path: String) {
        val f = resolve(project, path)
        require(!f.exists()) { "File already exists." }
        require(files(project).size < 500) { "Workspace file limit reached." }
        f.parentFile?.mkdirs()
        require(f.createNewFile()) { "Could not create file." }
        val history = File(projectDir(project), ".zolt-history").apply { mkdirs() }
        val marker = File(history, "${pathKey(path)}-${System.currentTimeMillis()}.created")
        if (!marker.createNewFile()) {
            f.delete()
            error("Could not record the new-file undo point.")
        }
    }

    fun previewChanges(project: String, operations: List<BuilderFileOperation>): List<BuilderChangePreview> {
        projectDir(project)
        require(operations.isNotEmpty() && operations.size <= 20) { "A plan must contain 1–20 file operations." }
        require(operations.map { it.path }.distinct().size == operations.size) { "A plan cannot modify the same path twice." }
        val currentCount = files(project).size
        var newFiles = 0
        return operations.map { op ->
            require(op.action in setOf("create", "update")) { "Only create and update operations are supported." }
            require(op.content.toByteArray(Charsets.UTF_8).size <= maxBytes) { "File exceeds the 1 MB limit: ${op.path}" }
            val target = resolve(project, op.path)
            if (op.action == "create") {
                require(!target.exists()) { "Cannot create ${op.path}: it already exists. Ask AI to update it instead." }
                newFiles++
                BuilderChangePreview("create", op.path, "", op.content)
            } else {
                require(target.isFile && target.length() <= maxBytes) { "Cannot update ${op.path}: file is missing or too large." }
                BuilderChangePreview("update", op.path, target.readText(Charsets.UTF_8), op.content)
            }
        }.also { require(currentCount + newFiles <= 500) { "Workspace file limit (500) would be exceeded." } }
    }

    /** Applies only user-approved create/update operations. Existing files are backed up first. */
    fun applyChanges(project: String, operations: List<BuilderFileOperation>): Int {
        val previews = previewChanges(project, operations)
        val dir = projectDir(project)
        val history = File(dir, ".zolt-history").apply { mkdirs() }
        val changed = mutableListOf<Pair<File, String?>>()
        try {
            previews.forEach { item ->
                val target = resolve(project, item.path)
                val existed = target.isFile
                if (existed) {
                    val key = pathKey(item.path)
                    File(history, "$key-${System.currentTimeMillis()}-${changed.size}.bak").writeText(item.before, Charsets.UTF_8)
                }
                target.parentFile?.mkdirs()
                val temp = File(target.parentFile, ".${target.name}.zolt-plan-tmp")
                try {
                    temp.writeText(item.after, Charsets.UTF_8)
                    check(temp.renameTo(target)) { "Could not safely write ${item.path}" }
                    changed += target to if (existed) item.before else null
                    if (!existed) {
                        val marker = File(history, "${pathKey(item.path)}-${System.currentTimeMillis()}-${changed.size}.created")
                        check(marker.createNewFile()) { "Could not record the new-file undo point." }
                    }
                } finally { temp.delete() }
            }
            return previews.size
        } catch (failure: Exception) {
            changed.asReversed().forEach { (file, old) ->
                if (old == null) {
                    file.delete()
                    val key = pathKey(file.relativeTo(dir).invariantSeparatorsPath)
                    history.listFiles()?.filter { it.name.startsWith("$key-") && it.name.endsWith(".created") }
                        ?.forEach { it.delete() }
                } else runCatching { file.writeText(old, Charsets.UTF_8) }
            }
            throw failure
        }
    }

    fun saveReviewed(project: String, path: String, content: String) {
        require(content.toByteArray(Charsets.UTF_8).size <= maxBytes) { "File exceeds 1 MB editor limit." }
        val f = resolve(project, path)
        require(f.isFile && f.length() <= maxBytes) { "File is missing or too large." }
        val old = f.readText(Charsets.UTF_8)
        val history = File(projectDir(project), ".zolt-history").apply { mkdirs() }
        File(history, "${pathKey(path)}-${System.currentTimeMillis()}.bak").writeText(old, Charsets.UTF_8)
        val temp = File(f.parentFile, ".${f.name}.zolt-tmp")
        try {
            temp.writeText(content, Charsets.UTF_8)
            check(temp.renameTo(f)) { "Could not replace file safely." }
        } finally { temp.delete() }
    }

    fun undo(project: String, path: String): Boolean {
        val f = resolve(project, path)
        val history = File(projectDir(project), ".zolt-history")
        val backup = history.listFiles()?.filter {
            it.name.startsWith("${pathKey(path)}-") && (it.name.endsWith(".bak") || it.name.endsWith(".created"))
        }?.maxByOrNull { it.lastModified() } ?: return false
        if (backup.name.endsWith(".created")) {
            if (f.exists()) require(f.delete()) { "Could not remove the created file." }
            require(backup.delete()) { "Could not clear the undo record." }
            return true
        }
        val temp = File(f.parentFile, ".${f.name}.zolt-restore")
        temp.writeText(backup.readText(Charsets.UTF_8), Charsets.UTF_8)
        check(temp.renameTo(f)) { temp.delete(); "Could not restore backup." }
        backup.delete()
        return true
    }

    private fun pathKey(path: String): String =
        MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private fun projectDir(name: String): File {
        require(name.matches(Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,47}"))) { "Invalid project." }
        val d = File(root, name).canonicalFile
        require(d.parentFile == root.canonicalFile && d.isDirectory) { "Project not found." }
        return d
    }

    private fun resolve(project: String, raw: String): File =
        WorkspacePathPolicy.resolveWithin(projectDir(project), raw, blocked)

    private fun safePath(path: String): Boolean = WorkspacePathPolicy.isSafePath(path, blocked)
}
