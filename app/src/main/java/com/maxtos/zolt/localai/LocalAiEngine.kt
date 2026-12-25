package com.maxtos.zolt.localai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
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
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModel: String? = null

    suspend fun load(model: File, systemInstruction: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            require(model.isFile && model.extension.equals("litertlm", ignoreCase = true)) {
                "Select a valid .litertlm model file."
            }
            require(model.length() > 1024 * 1024) { "The model file is empty or incomplete." }
            unloadInternal()

            var next: Engine? = null
            var initialized = false
            var stage = "engine creation"
            try {
                next = Engine(
                    EngineConfig(
                        modelPath = model.absolutePath,
                        backend = Backend.CPU(),
                        cacheDir = appContext.cacheDir.absolutePath
                    )
                )
                stage = "native engine initialization"
                next.initialize()
                initialized = true

                // Start with the standard text-chat configuration. Tool registration is
                // deliberately kept out of model startup so a plugin schema cannot prevent
                // an otherwise compatible model from loading.
                stage = "conversation creation"
                val chat = next.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemInstruction.take(16_000)),
                        samplerConfig = SamplerConfig(temperature = 0.7, topK = 40, topP = 0.95)
                    )
                )
                engine = next
                conversation = chat
                loadedModel = model.name
            } catch (error: Throwable) {
                // LiteRT-LM documents that an Engine whose initialize() failed must not
                // be closed. Once initialization succeeded, close it on later failures.
                if (initialized) runCatching { next?.close() }
                throw IllegalStateException(
                    "Local model load failed during $stage: ${error.message ?: error.javaClass.simpleName}",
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
