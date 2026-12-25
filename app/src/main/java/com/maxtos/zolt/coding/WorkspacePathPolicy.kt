package com.maxtos.zolt.coding

import java.io.File

/** Pure path boundary policy shared by project reads and writes. */
internal object WorkspacePathPolicy {
    fun resolveWithin(projectDir: File, rawPath: String, blocked: Set<String>): File {
        val path = rawPath.trim().replace('\\', '/')
        require(path.isNotBlank() && path.length <= 240 && !path.startsWith("/") && !path.contains(":")) {
            "Use a relative file path."
        }
        require(path.split('/').none { it.isBlank() || it == "." || it == ".." }) {
            "Path traversal is blocked."
        }
        require(isSafePath(path, blocked)) { "Sensitive or generated files are protected." }
        val root = projectDir.canonicalFile
        val target = File(root, path).canonicalFile
        require(target.path.startsWith(root.path + File.separator)) { "Path escapes workspace." }
        return target
    }

    fun isSafePath(path: String, blocked: Set<String>): Boolean {
        val parts = path.replace('\\', '/').split('/')
        return parts.none { part ->
            val p = part.lowercase()
            p in blocked || (p.startsWith(".") && p != ".gitignore") ||
                p.contains("secret") || p.contains("credential") || p.contains("password") ||
                p.contains("token") || p.contains("service-account") || p.contains("service_account") ||
                p.startsWith("firebase-adminsdk") || p == "google-services.json" ||
                p == "google-service-info.plist" || p.endsWith(".mobileprovision") ||
                p in setOf("id_rsa", "id_ed25519", "known_hosts") ||
                listOf(".jks", ".keystore", ".p12", ".pfx", ".pem", ".key", ".asc", ".gpg", ".p8").any { p.endsWith(it) }
        }
    }
}
