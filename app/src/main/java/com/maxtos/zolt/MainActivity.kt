package com.maxtos.zolt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.maxtos.zolt.data.ChatMessageEntity
import com.maxtos.zolt.data.ZoltDatabase
import com.maxtos.zolt.agents.AgentTeamEngine

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ZoltApp() }
    }
}

@Composable
private fun ZoltApp() {
    val dark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            ChatScreen()
        }
    }
}

@Composable
private fun ChatScreen() {
    val context = LocalContext.current
    val store = remember { SecureStore(context) }
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf<ChatTurn>() }
    LaunchedEffect(Unit) { messages.addAll(loadHistory(context)) }
    var draft by rememberSaveable { mutableStateOf("") }
    var endpoint by remember { mutableStateOf(store.endpoint()) }
    var model by remember { mutableStateOf(store.model()) }
    var apiKey by remember { mutableStateOf(store.readApiKey()) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var teamMode by rememberSaveable { mutableStateOf(false) }
    var agentStatus by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painter = painterResource(id = R.drawable.zolt_logo), contentDescription = "Zolt logo", modifier = Modifier.size(46.dp))
                Column {
                Text("Zolt", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (apiKey.isBlank()) "Hybrid AI workspace • API key not set"
                    else "Hybrid AI workspace • $model",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { teamMode = !teamMode }) { Text(if (teamMode) "Team ON" else "Team") }
                OutlinedButton(onClick = { showSettings = true }) { Text("Settings") }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        if (messages.isEmpty()) {
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Your AI workspace", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Connect an OpenAI-compatible model in Settings, then send your first message.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Text("Use Team mode to run a six-stage AI workflow.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                reverseLayout = false
            ) {
                items(messages) { turn -> MessageBubble(turn) }
                if (sending) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  " + if (agentStatus.isNotBlank()) agentStatus else "Zolt is thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { error = null }) { Text("Dismiss") }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message Zolt…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 5
            )
            Button(
                enabled = draft.isNotBlank() && !sending,
                onClick = {
                    val prompt = draft.trim()
                    draft = ""
                    messages.add(ChatTurn("user", prompt))
                    sending = true
                    error = null
                    scope.launch {
                        try {
                            persistHistory(context, messages.toList())
                            if (apiKey.isBlank() && !endpoint.startsWith("http://127.0.0.1") &&
                                !endpoint.startsWith("http://localhost")) {
                                throw IllegalStateException("Add your provider API key in Settings first.")
                            }
                            val answer = if (teamMode) {
                                AgentTeamEngine.run(prompt, endpoint, model, apiKey) { status -> agentStatus = status }
                            } else {
                                AiApiClient.send(endpoint, model, apiKey, messages.toList())
                            }
                            messages.add(ChatTurn("assistant", answer))
                            persistHistory(context, messages.toList())
                        } catch (e: Exception) {
                            error = e.message ?: "Unable to contact the AI provider."
                        } finally {
                            sending = false
                            agentStatus = ""
                        }
                    }
                },
                modifier = Modifier.padding(bottom = 4.dp)
            ) { Text("Send") }
        }
    }

    if (showSettings) {
        SettingsDialog(
            initialEndpoint = endpoint,
            initialModel = model,
            initialKey = apiKey,
            onDismiss = { showSettings = false },
            onSave = { newEndpoint, newModel, newKey ->
                endpoint = newEndpoint.trim()
                model = newModel.trim()
                apiKey = newKey
                store.saveConfig(endpoint, model)
                store.saveApiKey(apiKey)
                showSettings = false
            }
        )
    }
}

@Composable
private fun MessageBubble(turn: ChatTurn) {
    val user = turn.role == "user"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.88f),
            shape = RoundedCornerShape(18.dp),
            color = if (user) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(if (user) "You" else "Zolt", style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(turn.content, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    initialEndpoint: String,
    initialModel: String,
    initialKey: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var endpoint by remember { mutableStateOf(initialEndpoint) }
    var model by remember { mutableStateOf(initialModel) }
    var key by remember { mutableStateOf(initialKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI provider") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Choose a provider by entering its endpoint marker or URL. Keys are encrypted with Android Keystore on this device. OpenAI-compatible: https://api.openai.com/v1/chat/completions • Anthropic: anthropic://messages • Gemini: gemini://generateContent")
                OutlinedTextField(endpoint, { endpoint = it }, label = { Text("Chat completions URL") }, singleLine = true)
                OutlinedTextField(model, { model = it }, label = { Text("Model name") }, singleLine = true)
                OutlinedTextField(key, { key = it }, label = { Text("API key") }, singleLine = true)
                Text("Use a supported model name for the selected provider. Local HTTP is restricted to localhost and the Android emulator host.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { onSave(endpoint, model, key) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private suspend fun loadHistory(context: android.content.Context): List<ChatTurn> {
    return ZoltDatabase.getInstance(context).chatMessageDao().getAll()
        .takeLast(100)
        .map { ChatTurn(it.role, it.content) }
}

private suspend fun persistHistory(context: android.content.Context, history: List<ChatTurn>) {
    val dao = ZoltDatabase.getInstance(context).chatMessageDao()
    dao.clear()
    dao.insertAll(history.takeLast(100).map {
        ChatMessageEntity(role = it.role, content = it.content)
    })
}
