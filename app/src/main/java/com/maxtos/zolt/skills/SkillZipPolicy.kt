package com.maxtos.zolt.skills

/** Structural policy for ZIP paths and inert reference-file types. */
object SkillZipPolicy {
    fun normalizeEntryName(rawName: String): String {
        val normalized = rawName.replace('\\', '/')
        require(!normalized.startsWith("/") && !normalized.matches(Regex("^[A-Za-z]:.*"))) {
            "ZIP contains an absolute path."
        }
        val parts = normalized.trimEnd('/').split('/')
        require(parts.isNotEmpty() && parts.none { it.isBlank() || it == ".." || it == "." }) {
            "ZIP contains an unsafe path."
        }
        return parts.joinToString("/")
    }

    fun isInstallableReferenceFile(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        return name == "skill.md" || name.endsWith(".md") || name.endsWith(".txt") ||
            name.endsWith(".json") || name.endsWith(".yaml") || name.endsWith(".yml") ||
            name.endsWith(".toml")
    }
}
