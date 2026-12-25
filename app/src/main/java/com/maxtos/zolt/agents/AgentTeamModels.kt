package com.maxtos.zolt.agents

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.net.URL

internal object AgentEndpointPolicy {
    /** Agent profiles cannot redirect the shared provider credential to another host. */
    fun resolve(globalEndpoint: String, profileEndpoint: String): String {
        val trusted = globalEndpoint.trim()
        val providerAlias = trusted == "anthropic://" || trusted == "gemini://"
        val secureHttps = runCatching {
            URL(trusted).let { it.protocol == "https" && it.host.isNotBlank() && it.userInfo == null }
        }.getOrDefault(false)
        val localDevelopment = runCatching {
            URL(trusted).let {
                it.protocol == "http" &&
                    it.host.lowercase() in setOf("127.0.0.1", "localhost", "10.0.2.2") &&
                    it.userInfo == null
            }
        }.getOrDefault(false)
        require(providerAlias || secureHttps || localDevelopment) {
            "Configure a valid HTTPS provider endpoint in Settings. HTTP is allowed only for exact local development hosts."
        }
        // profileEndpoint is intentionally ignored: credentials are only sent to the
        // endpoint the user configured in global Settings.
        return trusted
    }
}

data class AgentProfile(
    val agentName: String,
    val endpoint: String,
    val model: String,
    val enabledTools: Set<String> = emptySet(),
    val maxRetries: Int = 2
)

class AgentProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("zolt_agent_profiles", Context.MODE_PRIVATE)
    private fun key(agent: String, field: String) = "agent.${agent.lowercase()}.$field"

    fun load(agent: String, endpoint: String, model: String): AgentProfile {
        val tools = prefs.getString(key(agent, "tools"), "").orEmpty()
            .split('|').filter { it.isNotBlank() }.toSet()
        return AgentProfile(
            agentName = agent,
            endpoint = prefs.getString(key(agent, "endpoint"), endpoint) ?: endpoint,
            model = prefs.getString(key(agent, "model"), model) ?: model,
            enabledTools = tools,
            maxRetries = prefs.getInt(key(agent, "retries"), 2).coerceIn(0, 4)
        )
    }

    fun save(profile: AgentProfile) {
        prefs.edit()
            .putString(key(profile.agentName, "endpoint"), profile.endpoint.trim())
            .putString(key(profile.agentName, "model"), profile.model.trim())
            .putString(key(profile.agentName, "tools"), profile.enabledTools.sorted().joinToString("|"))
            .putInt(key(profile.agentName, "retries"), profile.maxRetries.coerceIn(0, 4))
            .apply()
    }

    fun all(agentNames: List<String>, endpoint: String, model: String): List<AgentProfile> =
        agentNames.map { load(it, endpoint, model) }
}

data class AgentTaskProgress(
    val taskId: String,
    val agentName: String,
    val assignment: String,
    val status: String,
    val progress: Int,
    val attempt: Int,
    val maxRetries: Int,
    val output: String = "",
    val error: String = ""
)

data class AgentApprovalRequest(
    val approvalId: String = UUID.randomUUID().toString(),
    val runId: String,
    val taskId: String,
    val agentName: String,
    val pluginId: String,
    val action: String,
    val input: String
)

class AgentRunControl {
    private val mutex = Mutex()
    @Volatile private var paused = false
    private var resumeSignal = CompletableDeferred<Unit>().apply { complete(Unit) }

    suspend fun pause() = mutex.withLock {
        if (!paused) {
            paused = true
            resumeSignal = CompletableDeferred()
        }
    }

    suspend fun resume() = mutex.withLock {
        if (paused) {
            paused = false
            resumeSignal.complete(Unit)
        }
    }

    suspend fun checkpoint() {
        while (true) {
            val waitFor = mutex.withLock { if (paused) resumeSignal else null }
            if (waitFor == null) return
            waitFor.await()
        }
    }

    fun isPaused(): Boolean = paused
}
