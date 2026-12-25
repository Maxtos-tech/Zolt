package com.maxtos.zolt.coding

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GitHubWorkflowInfo(val id: Long, val name: String, val path: String, val state: String)
data class GitHubWorkflowRunInfo(
    val id: Long, val name: String, val status: String, val conclusion: String, val url: String
)
data class GitHubJobInfo(val id: Long, val name: String, val status: String, val conclusion: String)

data class GitHubRepoInfo(
    val fullName: String,
    val name: String,
    val defaultBranch: String,
    val isPrivate: Boolean
)

/**
 * GitHub integration using a user-owned fine-grained token.
 * Tokens are supplied by SecureStore; this class never persists credentials.
 */
class GitHubIntegration(private val token: String) {
    private val apiRoot = "https://api.github.com"

    private fun request(path: String, method: String = "GET", body: JSONObject? = null): JSONObject {
        require(token.isNotBlank()) { "Connect a GitHub token first." }
        val connection = (URL(apiRoot + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Zolt-Android")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException("GitHub API ($code): ${message.ifBlank { "Request failed" }}")
            }
            return if (response.isBlank()) JSONObject() else if (response.trimStart().startsWith("[")) {
                JSONObject().put("_array", JSONArray(response))
            } else JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun segment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun accountLogin(): String = request("/user").getString("login")

    fun repositories(): List<GitHubRepoInfo> {
        val array = request("/user/repos?per_page=50&sort=updated&affiliation=owner%2Ccollaborator%2Corganization")
            .getJSONArray("_array")
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val full = item.optString("full_name")
            if (full.isBlank()) return@mapNotNull null
            GitHubRepoInfo(full, item.optString("name"), item.optString("default_branch", "main"),
                item.optBoolean("private"))
        }
    }

    fun workflows(fullName: String): List<GitHubWorkflowInfo> {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val array = request("/repos/$owner/$repo/actions/workflows?per_page=50").getJSONArray("workflows")
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            GitHubWorkflowInfo(item.optLong("id"), item.optString("name"), item.optString("path"), item.optString("state"))
        }
    }

    /** Dispatches only a workflow that the repository already exposes as workflow_dispatch. */
    fun dispatchWorkflow(fullName: String, workflowId: Long, branch: String) {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        request("/repos/$owner/$repo/actions/workflows/$workflowId/dispatches", "POST",
            JSONObject().put("ref", branch))
    }

    fun workflowRuns(fullName: String, workflowId: Long, branch: String): List<GitHubWorkflowRunInfo> {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val array = request("/repos/$owner/$repo/actions/workflows/$workflowId/runs?branch=${segment(branch)}&per_page=8")
            .getJSONArray("workflow_runs")
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            GitHubWorkflowRunInfo(item.optLong("id"), item.optString("name"), item.optString("status"),
                item.optString("conclusion"), item.optString("html_url"))
        }
    }

    fun workflowJobs(fullName: String, runId: Long): List<GitHubJobInfo> {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val array = request("/repos/$owner/$repo/actions/runs/$runId/jobs?per_page=100").getJSONArray("jobs")
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            GitHubJobInfo(item.optLong("id"), item.optString("name"), item.optString("status"),
                item.optString("conclusion"))
        }
    }

    /** Downloads and extracts bounded text logs from a GitHub Actions job-log ZIP. */
    fun jobLogs(fullName: String, jobId: Long): String {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val connection = (URL("$apiRoot/repos/$owner/$repo/actions/jobs/$jobId/logs").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Zolt-Android")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val error = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("GitHub logs request failed ($code): ${error.take(300)}")
            }
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= 10 * 1024 * 1024) { "Build logs exceed the 10 MB viewing limit." }
                    bytes.write(buffer, 0, count)
                }
            }
            val archive = bytes.toByteArray()
            val output = StringBuilder()
            java.util.zip.ZipInputStream(archive.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && output.length < 100_000) {
                    if (!entry.isDirectory) {
                        val remaining = 100_000 - output.length
                        val buffer = ByteArray(minOf(8192, remaining))
                        while (output.length < 100_000) {
                            val count = zip.read(buffer)
                            if (count <= 0) break
                            output.append(String(buffer, 0, count, Charsets.UTF_8))
                        }
                        output.append("\\n")
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            return output.toString().take(100_000).ifBlank { "No text logs were available for this job." }
        } finally { connection.disconnect() }
    }

    /** Imports readable source/config files only; hidden and sensitive paths are skipped. */
    fun importRepository(fullName: String, branch: String): Map<String, String> {
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val branchInfo = request("/repos/$owner/$repo/branches/${branch.split('/').joinToString("/") { segment(it) }}")
        val commitSha = branchInfo.getJSONObject("commit").getString("sha")
        val treeResponse = request("/repos/$owner/$repo/git/trees/$commitSha?recursive=1")
        require(!treeResponse.optBoolean("truncated")) { "This repository is too large for a complete import. Try a smaller repository." }
        val tree = treeResponse.getJSONArray("tree")
        val selected = mutableListOf<Pair<String, String>>()
        for (i in 0 until tree.length()) {
            val item = tree.optJSONObject(i) ?: continue
            val path = item.optString("path")
            if (item.optString("type") != "blob" || path.isBlank() || !isImportable(path)) continue
            if (item.optLong("size", 0L) > 1_048_576L) continue
            selected += path to item.optString("sha")
            if (selected.size >= 200) break
        }
        val result = linkedMapOf<String, String>()
        selected.forEach { (path, sha) ->
            val blob = request("/repos/${segment(fullName.substringBefore('/'))}/${segment(fullName.substringAfter('/'))}/git/blobs/$sha")
            if (blob.optString("encoding") == "base64") {
                val bytes = Base64.decode(blob.getString("content").replace("\n", ""), Base64.DEFAULT)
                if (bytes.size <= 1_048_576 && bytes.none { it == 0.toByte() }) {
                    result[path] = String(bytes, Charsets.UTF_8)
                }
            }
        }
        require(result.isNotEmpty()) { "No importable text files were found in this repository." }
        return result
    }

    /**
     * Publishes one atomic Git commit containing the selected local text files.
     * Existing remote files are replaced; remote files absent locally are left untouched.
     */
    fun pushProject(fullName: String, branch: String, files: Map<String, String>): String {
        require(files.isNotEmpty() && files.size <= 200) { "Push requires 1–200 text files." }
        files.forEach { (path, content) ->
            require(isImportable(path)) { "Protected path cannot be pushed: $path" }
            require(content.toByteArray(Charsets.UTF_8).size <= 1_048_576) { "File exceeds 1 MB: $path" }
            require(content.none { it.code == 0 }) { "Binary files are not supported: $path" }
        }
        val owner = segment(fullName.substringBefore('/'))
        val repo = segment(fullName.substringAfter('/'))
        val ref = request("/repos/$owner/$repo/git/ref/heads/${branch.split('/').joinToString("/") { segment(it) }}")
        val parentSha = ref.getJSONObject("object").getString("sha")
        val parentCommit = request("/repos/$owner/$repo/git/commits/$parentSha")
        val baseTree = parentCommit.getJSONObject("tree").getString("sha")

        val treeEntries = JSONArray()
        files.forEach { (path, content) ->
            val blobBody = JSONObject()
                .put("content", Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                .put("encoding", "base64")
            val blob = request("/repos/$owner/$repo/git/blobs", "POST", blobBody)
            treeEntries.put(JSONObject().put("path", path).put("mode", "100644")
                .put("type", "blob").put("sha", blob.getString("sha")))
        }
        val treeBody = JSONObject().put("base_tree", baseTree).put("tree", treeEntries)
        val newTree = request("/repos/$owner/$repo/git/trees", "POST", treeBody).getString("sha")
        val commitBody = JSONObject()
            .put("message", "Update project from Zolt")
            .put("tree", newTree)
            .put("parents", JSONArray().put(parentSha))
        val commit = request("/repos/$owner/$repo/git/commits", "POST", commitBody)
        val commitSha = commit.getString("sha")
        val refNodeId = ref.getString("node_id")
        val updateRefQuery = "mutation UpdateZoltRef(" + '$' +
            "input: UpdateRefInput!) { updateRef(input: " + '$' +
            "input) { ref { name target { oid } } } }"
        val variables = JSONObject().put("input", JSONObject()
            .put("refId", refNodeId).put("oid", commitSha).put("force", false))
        val update = request("/graphql", "POST",
            JSONObject().put("query", updateRefQuery).put("variables", variables))
        require(update.optJSONArray("errors") == null) { "GitHub could not update the branch reference." }
        return commitSha
    }

    private fun isImportable(rawPath: String): Boolean {
        val path = rawPath.replace(92.toChar(), '/')
        if (path.startsWith("/") || path.contains(":") || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties", "gradle.properties",
            ".npmrc", ".pypirc", ".netrc", "credentials.json", "secrets.json", "secrets.properties")
        val textExtensions = setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts",
            "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh", "c", "cc",
            "cpp", "h", "hpp", "swift", "go", "rs", "sql", "dart", "vue", "svelte", "rb", "php")
        val baseName = path.substringAfterLast('/').lowercase()
        val extension = baseName.substringAfterLast('.', "")
        if (extension !in textExtensions && baseName !in setOf("dockerfile", "makefile", "procfile", "license", "notice")) return false
        return path.split('/').none { part ->
            val p = part.lowercase()
            p.startsWith(".") && p != ".gitignore" ||
                p in blocked || p.contains("secret") || p.contains("credential") ||
                p.contains("password") || p.contains("token") ||
                p in setOf("id_rsa", "id_ed25519", "known_hosts") ||
                listOf(".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg").any { p.endsWith(it) }
        }
    }
}
}input: UpdateRefInput!) {
              updateRef(input: $input) { ref { name target { oid } } }
            }
        """.trimIndent()
        val variables = JSONObject().put("input", JSONObject()
            .put("refId", refNodeId).put("oid", commitSha).put("force", false))
        val update = request("/graphql", "POST",
            JSONObject().put("query", updateRefQuery).put("variables", variables))
        require(update.optJSONArray("errors") == null) { "GitHub could not update the branch reference." }
        return commitSha
    }

    private fun isImportable(rawPath: String): Boolean {
        val path = rawPath.replace(92.toChar(), '/')
        if (path.startsWith("/") || path.contains(":") || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties", "gradle.properties",
            ".npmrc", ".pypirc", ".netrc", "credentials.json", "secrets.json", "secrets.properties")
        val textExtensions = setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts",
            "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh", "c", "cc",
            "cpp", "h", "hpp", "swift", "go", "rs", "sql", "dart", "vue", "svelte", "rb", "php")
        val baseName = path.substringAfterLast('/').lowercase()
        val extension = baseName.substringAfterLast('.', "")
        if (extension !in textExtensions && baseName !in setOf("dockerfile", "makefile", "procfile", "license", "notice")) return false
        return path.split('/').none { part ->
            val p = part.lowercase()
            p.startsWith(".") && p != ".gitignore" ||
                p in blocked || p.contains("secret") || p.contains("credential") ||
                p.contains("password") || p.contains("token") ||
                p in setOf("id_rsa", "id_ed25519", "known_hosts") ||
                listOf(".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg").any { p.endsWith(it) }
        }
    }
}
}input) { ref { name target { oid } } }
            }
        """.trimIndent()
        val variables = JSONObject().put("input", JSONObject()
            .put("refId", refNodeId).put("oid", commitSha).put("force", false))
        val update = request("/graphql", "POST",
            JSONObject().put("query", updateRefQuery).put("variables", variables))
        require(update.optJSONArray("errors") == null) { "GitHub could not update the branch reference." }
        return commitSha
    }

    private fun isImportable(rawPath: String): Boolean {
        val path = rawPath.replace(92.toChar(), '/')
        if (path.startsWith("/") || path.contains(":") || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties", "gradle.properties",
            ".npmrc", ".pypirc", ".netrc", "credentials.json", "secrets.json", "secrets.properties")
        val textExtensions = setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts",
            "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh", "c", "cc",
            "cpp", "h", "hpp", "swift", "go", "rs", "sql", "dart", "vue", "svelte", "rb", "php")
        val baseName = path.substringAfterLast('/').lowercase()
        val extension = baseName.substringAfterLast('.', "")
        if (extension !in textExtensions && baseName !in setOf("dockerfile", "makefile", "procfile", "license", "notice")) return false
        return path.split('/').none { part ->
            val p = part.lowercase()
            p.startsWith(".") && p != ".gitignore" ||
                p in blocked || p.contains("secret") || p.contains("credential") ||
                p.contains("password") || p.contains("token") ||
                p in setOf("id_rsa", "id_ed25519", "known_hosts") ||
                listOf(".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg").any { p.endsWith(it) }
        }
    }
}
}input: UpdateRefInput!) {
              updateRef(input: $input) { ref { name target { oid } } }
            }
        """.trimIndent()
        val variables = JSONObject().put("input", JSONObject()
            .put("refId", refNodeId).put("oid", commitSha).put("force", false))
        val update = request("/graphql", "POST",
            JSONObject().put("query", updateRefQuery).put("variables", variables))
        require(update.optJSONArray("errors") == null) { "GitHub could not update the branch reference." }
        return commitSha
    }

    private fun isImportable(rawPath: String): Boolean {
        val path = rawPath.replace(92.toChar(), '/')
        if (path.startsWith("/") || path.contains(":") || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        val blocked = setOf(".env", ".env.local", "local.properties", "keystore.properties", "gradle.properties",
            ".npmrc", ".pypirc", ".netrc", "credentials.json", "secrets.json", "secrets.properties")
        val textExtensions = setOf("kt", "java", "kts", "gradle", "xml", "json", "md", "txt", "js", "ts",
            "tsx", "jsx", "py", "html", "css", "yml", "yaml", "toml", "properties", "sh", "c", "cc",
            "cpp", "h", "hpp", "swift", "go", "rs", "sql", "dart", "vue", "svelte", "rb", "php")
        val baseName = path.substringAfterLast('/').lowercase()
        val extension = baseName.substringAfterLast('.', "")
        if (extension !in textExtensions && baseName !in setOf("dockerfile", "makefile", "procfile", "license", "notice")) return false
        return path.split('/').none { part ->
            val p = part.lowercase()
            p.startsWith(".") && p != ".gitignore" ||
                p in blocked || p.contains("secret") || p.contains("credential") ||
                p.contains("password") || p.contains("token") ||
                p in setOf("id_rsa", "id_ed25519", "known_hosts") ||
                listOf(".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg").any { p.endsWith(it) }
        }
    }
}
