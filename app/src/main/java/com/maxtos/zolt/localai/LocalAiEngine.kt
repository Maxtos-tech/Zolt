package com.maxtos.zolt.localai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.tool
import com.maxtos.zolt.plugins.PluginRuntime
import com.maxtos.zolt.plugins.ZoltOfflineTools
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
    private val pluginRuntime = PluginRuntime(appContext.getSharedPreferences("zolt_plugins", Context.MODE_PRIVATE))
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModel: String? = null

    suspend fun load(model: File, systemInstruction: String) = mutex.withLock {
        withContext(Dispatchers.IO) {
            require(model.isFile && model.extension.equals("litertlm", ignoreCase = true)) {
                "Select a valid .litertlm model file."
            }
            unloadInternal()
            val next = Engine(
                EngineConfig(
                    modelPath = model.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = appContext.cacheDir.absolutePath
                )
            )
            try {
                next.initialize()
                val chat = next.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(systemInstruction.take(16_000)),
                        samplerConfig = SamplerConfig(temperature = 0.7, topK = 40, topP = 0.95),
                        tools = listOf(tool(ZoltOfflineTools(pluginRuntime)))
                    )
                )
                engine = next
                conversation = chat
                loadedModel = model.name
            } catch (error: Throwable) {
                next.close()
                throw error
            }
        }
    }

    suspend fun send(prompt: String): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            val active = conversation ?: error("Load a local model in Local AI before chatting.")
            val output = StringBuilder()
            active.sendMessageStream(prompt).collect { message ->
                if (message.finishReason == null) output.append(message.contents.toString())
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
