package com.maxtos.zolt.agents

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxtos.zolt.data.AgentApprovalEntity
import com.maxtos.zolt.data.AgentAuditEntity
import com.maxtos.zolt.data.AgentMessageEntity
import com.maxtos.zolt.data.AgentRunEntity
import com.maxtos.zolt.data.AgentTaskEntity
import com.maxtos.zolt.data.AgentTeamDao
import org.json.JSONArray
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AgentTeamsDialog(
    dao: AgentTeamDao, profileStore: AgentProfileStore, endpoint: String, model: String,
    providerReady: Boolean, isRunning: Boolean, control: AgentRunControl?, onPause: () -> Unit, onResume: () -> Unit,
    onCancel: () -> Unit, onRetry: (String) -> Unit, onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var runs by remember { mutableStateOf<List<AgentRunEntity>>(emptyList()) }
    var selectedRunId by remember { mutableStateOf<String?>(null) }
    var latestSeenRunId by remember { mutableStateOf<String?>(null) }
    var tasks by remember { mutableStateOf<List<AgentTaskEntity>>(emptyList()) }
    var approvals by remember { mutableStateOf<List<AgentApprovalEntity>>(emptyList()) }
    var messages by remember { mutableStateOf<List<AgentMessageEntity>>(emptyList()) }
    var audit by remember { mutableStateOf<List<AgentAuditEntity>>(emptyList()) }
    var editingAgent by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            runs = dao.recentRuns()
            val newestRunId = runs.firstOrNull()?.runId
            if (newestRunId != null && newestRunId != latestSeenRunId) {
                latestSeenRunId = newestRunId
                selectedRunId = newestRunId
            } else if (selectedRunId == null) {
                selectedRunId = newestRunId
            }
            val id = selectedRunId
            if (id != null) {
                tasks = dao.tasks(id)
                approvals = dao.approvals(id)
                messages = dao.messages(id)
                audit = dao.audit(id, 150)
            }
            delay(1200)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Agent Teams", style = MaterialTheme.typography.headlineSmall)
                Text("Live orchestration dashboard", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How to run a team: choose Agent Teams in the navigation menu, close this panel, then enter your task in the main chat and press Send. The next message will run through Researcher, Planner, Builder, Security and Tester.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (endpoint.isBlank() || model.isBlank() || !providerReady) {
                    Text("Provider setup required: configure an endpoint and model in Settings, plus an API key unless using an exact local development server.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple("QUEUED", tasks.count { it.status == "queued" }.toString(), MaterialTheme.colorScheme.secondary),
                        Triple("ACTIVE", tasks.count { it.status == "running" }.toString(), MaterialTheme.colorScheme.primary),
                        Triple("DONE", tasks.count { it.status == "completed" }.toString(), MaterialTheme.colorScheme.tertiary)
                    ).forEach { metric ->
                        Card(Modifier.weight(1f), colors = CardDefaults.cardColors(
                            containerColor = metric.third.copy(alpha = 0.10f)
                        )) {
                            Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(metric.second, style = MaterialTheme.typography.titleLarge,
                                    color = metric.third, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                Text(metric.first, style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = if (control?.isPaused() == true) onResume else onPause) {
                            Text(if (control?.isPaused() == true) "Resume" else "Pause")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel run") }
                    }
                    Text(if (control?.isPaused() == true) "Run paused. Queued work will wait." else "Run active.",
                        style = MaterialTheme.typography.labelMedium)
                }
                Text("Agent configurations", style = MaterialTheme.typography.titleSmall)
                AgentTeamEngine.workflow.forEach { step ->
                    val profile = profileStore.load(step.name, endpoint, model)
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(step.name, style = MaterialTheme.typography.titleSmall)
                                Text("${profile.model} • ${profile.enabledTools.size} tools • ${profile.maxRetries} retries",
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { editingAgent = step.name }) { Text("Configure") }
                        }
                    }
                }
                HorizontalDivider()
                Text("Saved runs", style = MaterialTheme.typography.titleSmall)
                if (runs.isEmpty()) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("No runs yet", style = MaterialTheme.typography.titleSmall)
                            Text("Start a task with Agent Teams enabled in chat. Its plan, assignments and results will appear here.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                runs.forEach { run ->
                    FilterChip(selected = selectedRunId == run.runId, onClick = { selectedRunId = run.runId },
                        label = { Text("${run.status.uppercase()} • ${run.task.take(44)}") })
                }
                if (selectedRunId != null) {
                    HorizontalDivider()
                    Text("Individual agent progress", style = MaterialTheme.typography.titleSmall)
                    tasks.forEach { task ->
                        var menuOpen by remember(task.taskId) { mutableStateOf(false) }
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.weight(1f)) {
                                        Text(task.agentName + if (task.assignedAgent != task.agentName) " → ${task.assignedAgent}" else "",
                                            style = MaterialTheme.typography.titleSmall)
                                        Text("${task.status.uppercase()} • attempt ${task.attempt}/${task.maxRetries + 1}",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    Box {
                                        TextButton(enabled = task.status == "queued", onClick = { menuOpen = true }) { Text("Assign") }
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            AgentTeamEngine.workflow.forEach { target ->
                                                DropdownMenuItem(text = { Text(target.name) }, onClick = {
                                                    menuOpen = false
                                                    val profile = profileStore.load(target.name, endpoint, model)
                                                    scope.launch {
                                                        runCatching {
                                                            dao.reassignTask(task.taskId, target.name, task.assignment,
                                                                profile.endpoint, profile.model,
                                                                JSONArray(profile.enabledTools.sorted()).toString(), profile.maxRetries)
                                                            dao.addAudit(AgentAuditEntity(runId = task.runId, taskId = task.taskId,
                                                                agentName = task.agentName, event = "task_reassigned",
                                                                detail = "Queued task reassigned to ${target.name}."))
                                                        }.onSuccess { notice = "${task.agentName} assigned to ${target.name}." }
                                                         .onFailure { notice = it.message ?: "Could not reassign task." }
                                                    }
                                                })
                                            }
                                        }
                                    }
                                }
                                LinearProgressIndicator(progress = task.progress / 100f, modifier = Modifier.fillMaxWidth())
                                Text("Depends on: " + JSONArray(task.dependenciesJson).let { a ->
                                    (0 until a.length()).joinToString(", ") { a.optString(it) }.ifBlank { "None" }
                                }, style = MaterialTheme.typography.labelSmall)
                                if (task.lastError.isNotBlank()) Text("Last error: ${task.lastError}",
                                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                if (task.output.isNotBlank()) Text(task.output.take(450), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    val selectedRun = runs.firstOrNull { it.runId == selectedRunId }
                    if (selectedRun != null && selectedRun.status in listOf("failed", "partial", "cancelled", "interrupted")) {
                        OutlinedButton(onClick = { onRetry(selectedRun.task) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Load objective to retry")
                        }
                    }
                    HorizontalDivider()
                    Text("Approval queue", style = MaterialTheme.typography.titleSmall)
                    if (approvals.isEmpty()) Text("No tool approvals recorded.", style = MaterialTheme.typography.bodySmall)
                    approvals.forEach { approval ->
                        Text("${approval.status.uppercase()} • ${approval.agentName}: ${approval.pluginId}.${approval.action}\n${approval.input.take(160)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Agent-to-agent messages", style = MaterialTheme.typography.titleSmall)
                    if (messages.isEmpty()) Text("No agent messages yet.", style = MaterialTheme.typography.bodySmall)
                    messages.takeLast(20).forEach { message ->
                        Text("${message.fromAgent} → ${message.toAgent}: ${message.content.take(240)}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    Text("Audit history", style = MaterialTheme.typography.titleSmall)
                    audit.forEach { event ->
                        Text("${event.event} • ${event.agentName.ifBlank { "Manager" }}\n${event.detail}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )

    editingAgent?.let { name ->
        AgentProfileEditor(initial = profileStore.load(name, endpoint, model),
            onDismiss = { editingAgent = null }, onSave = { profile ->
                profileStore.save(profile)
                editingAgent = null
            })
    }
}

@Composable
private fun AgentProfileEditor(initial: AgentProfile, onDismiss: () -> Unit, onSave: (AgentProfile) -> Unit) {
    var model by remember(initial.agentName) { mutableStateOf(initial.model) }
    var retries by remember(initial.agentName) { mutableFloatStateOf(initial.maxRetries.toFloat()) }
    val availableTools = listOf("zolt.calculator.calculate", "zolt.text.uppercase", "zolt.text.lowercase",
        "zolt.text.word_count", "zolt.text.reverse")
    val selected = remember(initial.agentName) { mutableStateListOf<String>().apply { addAll(initial.enabledTools) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${initial.agentName} configuration") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Provider endpoint is shared from Settings. Agent-specific endpoints are disabled so an agent cannot redirect your API key to another server.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(model, { model = it }, label = { Text("Agent model") }, singleLine = true)
                Text("Automatic retries: ${retries.toInt()}")
                Slider(value = retries, onValueChange = { retries = it }, valueRange = 0f..4f, steps = 3)
                Text("Tools enabled for this agent (each use still requires user approval).",
                    style = MaterialTheme.typography.bodySmall)
                availableTools.forEach { tool ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = tool in selected, onCheckedChange = { checked ->
                            if (checked && tool !in selected) selected.add(tool)
                            if (!checked) selected.remove(tool)
                        })
                        Text(tool, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = model.isNotBlank(),
                onClick = { onSave(initial.copy(model = model.trim(),
                    enabledTools = selected.toSet(), maxRetries = retries.toInt())) }) { Text("Save agent") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
