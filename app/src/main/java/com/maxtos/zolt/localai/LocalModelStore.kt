package com.maxtos.zolt.localai

import android.content.Context
import android.net.Uri
import java.io.File

class LocalModelStore(private val context: Context) {
    private val directory = File(context.filesDir, "local-models").apply { mkdirs() }
    private val preferences = context.getSharedPreferences("zolt_local_models", Context.MODE_PRIVATE)

    /** The default is a preference only; it is never loaded automatically at app startup. */
    fun defaultModel(): File? {
        val name = preferences.getString(KEY_DEFAULT_MODEL, null) ?: return null
        return models().firstOrNull { it.name == name }
    }

    fun setDefaultModel(file: File?) {
        if (file == null) {
            preferences.edit().remove(KEY_DEFAULT_MODEL).apply()
            return
        }
        val canonical = file.canonicalFile
        require(canonical.parentFile == directory.canonicalFile && canonical.isFile &&
            canonical.extension.equals("litertlm", ignoreCase = true)) {
            "Choose an installed, supported local model."
        }
        preferences.edit().putString(KEY_DEFAULT_MODEL, canonical.name).apply()
    }

    fun isDefaultModel(file: File): Boolean = defaultModel()?.name == file.name

    fun models(): List<File> = directory.listFiles()
        ?.filter { it.isFile && it.extension.equals("litertlm", ignoreCase = true) }
        ?.sortedBy { it.name.lowercase() } ?: emptyList()

    suspend fun importModel(uri: Uri): File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val displayName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: "imported-model.litertlm"
        require(displayName.endsWith(".litertlm", ignoreCase = true)) {
            "Choose a LiteRT-LM .litertlm model file. GGUF models require the separate llama.cpp runtime."
        }
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)
        val target = File(directory, safeName)
        val temp = File(directory, "$safeName.part")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_MODEL_BYTES) { "Model file exceeds the 3 GB import limit." }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: error("Could not open the selected model file.")
            require(temp.length() > 1024 * 1024) { "The selected model file is too small or empty." }
            val backup = File(directory, "$safeName.previous")
            if (backup.exists()) require(backup.delete()) { "Could not clear the previous model backup." }
            val hadTarget = target.exists()
            if (hadTarget) check(target.renameTo(backup)) { "Could not safely replace the existing model." }
            if (!temp.renameTo(target)) {
                if (hadTarget) backup.renameTo(target)
                error("Could not save the model into Zolt storage.")
            }
            if (hadTarget) backup.delete()
            if (defaultModel() == null) setDefaultModel(target)
            target
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun deleteModel(file: File) {
        val canonical = file.canonicalFile
        require(canonical.parentFile == directory.canonicalFile) { "Invalid model path." }
        require(canonical.delete()) { "Could not delete the selected model file." }
        if (defaultModel()?.name == canonical.name) setDefaultModel(null)
    }

    fun contains(file: File): Boolean = file.canonicalFile.parentFile == directory.canonicalFile &&
        file.isFile && file.extension.equals("litertlm", ignoreCase = true)

    companion object {
        private const val KEY_DEFAULT_MODEL = "default_model"
        private const val MAX_MODEL_BYTES = 3L * 1024 * 1024 * 1024
    }
}
