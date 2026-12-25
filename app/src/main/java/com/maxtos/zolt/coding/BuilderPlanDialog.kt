package com.maxtos.zolt.coding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BuilderPlanDialog(
    plan: BuilderPlan,
    workspace: ProjectWorkspace,
    project: String?,
    onDismiss: () -> Unit,
    onApplied: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val previews = remember(plan, project) {
        if (project.isNullOrBlank()) Result.failure(IllegalStateException("Create or select a project in Project Workspace first."))
        else runCatching { workspace.previewChanges(project, plan.operations) }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Review AI project changes") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(plan.summary, style = MaterialTheme.typography.bodyMedium)
                Text("${plan.operations.size} file operation(s) • no code will run during this step",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                previews.fold(
                    onSuccess = { items ->
                        items.forEach { item ->
                            ElevatedCard {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${item.action.uppercase()}  •  ${item.path}", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                    if (item.action == "update") {
                                        Text("BEFORE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        Text(item.before.take(700), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("AFTER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(item.after.take(1000), style = MaterialTheme.typography.bodySmall)
                                    if (item.before.length > 700 || item.after.length > 1000) {
                                        Text("Preview shortened; complete file content will be applied after approval.",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    },
                    onFailure = { Text(it.message ?: "The proposed changes could not be validated.", color = MaterialTheme.colorScheme.error) }
                )
                if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.error)
                Text("Zolt creates backups for existing files. File paths, secrets and generated build folders are protected. Review the changes before approving.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(
                enabled = previews.isSuccess && !busy,
                onClick = {
                    val target = project ?: return@Button
                    busy = true
                    scope.launch {
                        try {
                            val count = withContext(Dispatchers.IO) { workspace.applyChanges(target, plan.operations) }
                            onApplied("$count file(s) applied to $target. Backups saved locally.")
                        } catch (e: Exception) {
                            status = e.message ?: "Could not apply changes."
                        } finally { busy = false }
                    }
                }
            ) { Text(if (busy) "Applying…" else "Approve & apply") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } }
    )
}
