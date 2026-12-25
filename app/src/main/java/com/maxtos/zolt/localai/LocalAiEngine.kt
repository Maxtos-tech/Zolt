package com.maxtos.zolt.localai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Offline-first on-device language model host. The model and cache stay in app-private storage.
 * CPU is selected deliberately as the safe baseline for mid-range phones.
 */
class LocalAiEngine(context: Context) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    @Volatile private var engine: Engine? = null
    @Volatile private var conversation: Conversation? = null
    @Volatile private var loadedModel: String? = null

    suspend fun load(model: File, systemInstruction: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            require(model.isFile && model.extension.equals("litertlm", ignoreCase = true)) {
                "Select a valid .litertlm model file."
            }
            require(model.length() > 1024 * 1024) {
                "The model file is empty or incomplete (" + model.length() + " bytes)."
            }
            val canonicalModel = model.canonicalFile
            require(canonicalModel.canRead()) { "Zolt cannot read the selected model file." }
            val cache = appContext.cacheDir
            check(cache.exists() || cache.mkdirs()) { "Could not create the LiteRT-LM cache directory." }
            check(cache.isDirectory && cache.canWrite()) {
                "The LiteRT-LM cache directory is not writable: " + cache.absolutePath
            }

            unloadInternal()

            var next: Engine? = null
            var initialized = false
            var stage = "engine creation"
            try {
                // Match Google's documented minimal Android configuration. Keep the
                // runtime on CPU and avoid optional sampler overrides during startup.
                next = Engine(
                    EngineConfig(
                        modelPath = canonicalModel.absolutePath,
                        backend = Backend.CPU(),
                        cacheDir = cache.absolutePath
                    )
                )
                stage = "native engine initialization"
                next.initialize()
                initialized = true

                // Use the documented conversation path with only the system instruction.
                // Runtime defaults are safer than adding custom sampler parameters here.
                stage = "conversation creation"
                val chat = next.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemInstruction.take(16_000))
                    )
                )
                engine = next
                conversation = chat
                loadedModel = canonicalModel.name
            } catch (error: Throwable) {
                // LiteRT-LM requires that an Engine whose initialize() failed is not closed.
                if (initialized) runCatching { next?.close() }
                val detail = generateSequence(error as Throwable?) { it.cause }
                    .take(6)
                    .joinToString(" <- ") { cause ->
                        cause.javaClass.simpleName + ": " + (cause.message ?: "(no message)")
                    }
                throw IllegalStateException(
                    "Local model load failed during " + stage + ". " + detail,
                    error
                )
            }
        }
    }

    suspend fun send(prompt: String): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val active = conversation ?: error("Load a local model in Local AI before chatting.")
            val output = StringBuilder()
            active.sendMessageAsync(prompt).collect { message ->
                output.append(message.contents.toString())
            }
            output.toString().ifBlank { "The local model returned an empty response." }
        }
    }

    suspend fun unload() = mutex.withLock { withContext(Dispatchers.IO) { unloadInternal() } }

    fun isLoaded(): Boolean = conversation != null
    fun modelName(): String? = loadedModel

    private fun unloadInternal() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModel = null
    }
}
