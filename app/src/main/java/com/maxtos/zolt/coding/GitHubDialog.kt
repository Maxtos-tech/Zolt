package com.maxtos.zolt.coding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.maxtos.zolt.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GitHubDialog(store: SecureStore, workspace: ProjectWorkspace, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(store.readGitHubToken()) }
    var login by remember { mutableStateOf("") }
    var repositories by remember { mutableStateOf<List<GitHubRepoInfo>>(emptyList()) }
    var selected by remember { mutableStateOf<GitHubRepoInfo?>(null) }
    var branch by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf(workspace.activeProject().orEmpty()) }
    var status by remember { mutableStateOf(if (token.isBlank()) "Connect your own GitHub account. The token stays encrypted on this device." else "Saved GitHub credential found. Reconnect to load repositories.") }
    var busy by remember { mutableStateOf(false) }
    var confirmPush by remember { mutableStateOf(false) }
    var confirmWorkflowRun by remember { mutableStateOf(false) }
    var workflows by remember { mutableStateOf<List<GitHubWorkflowInfo>>(emptyList()) }
    var selectedWorkflow by remember { mutableStateOf<GitHubWorkflowInfo?>(null) }
    var runs by remember { mutableStateOf<List<GitHubWorkflowRunInfo>>(emptyList()) }
    var jobs by remember { mutableStateOf<List<GitHubJobInfo>>(emptyList()) }
    var logs by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub & repositories") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("Connect your own GitHub account with a fine-grained token. Grant only the repository access you need: Contents: Read for imports; Contents: Read and write for pushes; Actions: Read and write only if you run workflows. Prefer an expiry date and selected repositories.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = token, onValueChange = { token = it },
                    label = { Text("GitHub fine-grained token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && login.isBlank()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = token.isNotBlank() && !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    val api = GitHubIntegration(token.trim())
                                    api.accountLogin() to api.repositories()
                                }
                                store.saveGitHubToken(token.trim())
                                login = result.first
                                repositories = result.second
                                selected = null
                                status = "Connected as @${login}. Choose a repository below."
                            } catch (e: Exception) {
                                status = e.message ?: "GitHub connection failed."
                            } finally { busy = false }
                        }
                    }) { Text(if (busy) "Working…" else "Connect & load repos") }
                    OutlinedButton(enabled = token.isNotBlank() && !busy, onClick = {
                        token = ""; login = ""; repositories = emptyList(); selected = null
                        store.saveGitHubToken("")
                        status = "Local GitHub token copy removed. Also revoke the fine-grained token in GitHub Settings → Developer settings → Personal access tokens to invalidate it remotely."
                    }) { Text("Disconnect") }
                }
                if (login.isNotBlank()) {
                    Text("Connected: @${login}", style = MaterialTheme.typography.titleSmall)
                    Text("Your repositories", style = MaterialTheme.typography.titleSmall)
                    if (repositories.isEmpty()) Text("No accessible repositories were returned.")
                    repositories.forEach { repo ->
                        Surface(
                            onClick = {
                                selected = repo
                                branch = repo.defaultBranch
                                projectName = repo.name
                            },
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected?.fullName == repo.fullName) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(repo.fullName, style = MaterialTheme.typography.bodyMedium)
                                Text("${if (repo.isPrivate) "Private" else "Public"} • default branch: ${repo.defaultBranch}",
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                selected?.let { repo ->
                    HorizontalDivider()
                    Text("Selected: ${repo.fullName}", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(branch, { branch = it }, label = { Text("Branch") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), enabled = !busy)
                    OutlinedTextField(projectName, { projectName = it }, label = { Text("Local project name") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                    Button(enabled = !busy && branch.isNotBlank() && projectName.isNotBlank(), onClick = {
                        busy = true
                        scope.launch {
                            try {
                                val files = withContext(Dispatchers.IO) {
                                    GitHubIntegration(store.readGitHubToken()).importRepository(repo.fullName, branch.trim())
                                }
                                val project = withContext(Dispatchers.IO) { workspace.importProject(projectName.trim(), files) }
                                status = "Imported ${files.size} files into local project '${project.name}'. No code was executed."
                            } catch (e: Exception) {
                                status = e.message ?: "Repository import failed."
                            } finally { busy = false }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Import repository to Zolt") }
                    Button(enabled = !busy && branch.isNotBlank() && workspace.activeProject() != null, onClick = {
                        confirmPush = true
                    }, modifier = Modifier.fillMaxWidth()) { Text("Review & push active project") }
                    Text("Push creates one commit on the selected branch. It uploads safe text files only, leaves remote-only files untouched, and never uploads protected credentials or hidden folders.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    Text("GitHub Actions — remote build & test", style = MaterialTheme.typography.titleSmall)
                    Text("Choose a workflow that supports workflow_dispatch. The selected workflow runs on GitHub's runners using that repository's own workflow permissions and secrets.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                workflows = withContext(Dispatchers.IO) {
                                    GitHubIntegration(store.readGitHubToken()).workflows(repo.fullName)
                                }
                                selectedWorkflow = null; runs = emptyList(); jobs = emptyList(); logs = ""
                                status = "Loaded ${workflows.size} workflows."
                            } catch (e: Exception) { status = e.message ?: "Could not load workflows." }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Load repository workflows") }
                    workflows.forEach { workflow ->
                        Surface(
                            onClick = { selectedWorkflow = workflow; runs = emptyList(); jobs = emptyList(); logs = "" },
                            shape = MaterialTheme.shapes.medium,
                            color = if (selectedWorkflow?.id == workflow.id) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.fillMaxWidth().padding(9.dp)) {
                                Text(workflow.name, style = MaterialTheme.typography.bodyMedium)
                                Text("${workflow.path} • ${workflow.state}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    selectedWorkflow?.let { workflow ->
                        Text("Selected workflow: ${workflow.name}", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !busy && workflow.state == "active" && branch.isNotBlank(), onClick = { confirmWorkflowRun = true }, modifier = Modifier.weight(1f)) {
                                Text("Run workflow")
                            }
                            OutlinedButton(enabled = !busy, onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        runs = withContext(Dispatchers.IO) {
                                            GitHubIntegration(store.readGitHubToken()).workflowRuns(repo.fullName, workflow.id, branch.trim())
                                        }
                                        status = "Refreshed workflow runs."
                                    } catch (e: Exception) { status = e.message ?: "Could not refresh runs." }
                                    finally { busy = false }
                                }
                            }, modifier = Modifier.weight(1f)) { Text("Refresh runs") }
                        }
                        runs.forEach { run ->
                            Surface(
                                onClick = {
                                    busy = true; logs = ""
                                    scope.launch {
                                        try {
                                            jobs = withContext(Dispatchers.IO) {
                                                GitHubIntegration(store.readGitHubToken()).workflowJobs(repo.fullName, run.id)
                                            }
                                            status = "Loaded jobs for run #${run.id}."
                                        } catch (e: Exception) { status = e.message ?: "Could not load jobs." }
                                        finally { busy = false }
                                    }
                                },
                                shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column(Modifier.fillMaxWidth().padding(9.dp)) {
                                    Text("#${run.id} • ${run.status}${if (run.conclusion.isNotBlank() && run.conclusion != "null") " / ${run.conclusion}" else ""}")
                                    Text(run.name, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        jobs.forEach { job ->
                            TextButton(enabled = !busy, onClick = {
                                busy = true; logs = ""
                                scope.launch {
                                    try {
                                        logs = withContext(Dispatchers.IO) {
                                            GitHubIntegration(store.readGitHubToken()).jobLogs(repo.fullName, job.id)
                                        }
                                        status = "Loaded logs for ${job.name}."
                                    } catch (e: Exception) { status = e.message ?: "Could not load job logs." }
                                    finally { busy = false }
                                }
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("${job.name} • ${job.status}${if (job.conclusion.isNotBlank() && job.conclusion != "null") " / ${job.conclusion}" else ""}")
                            }
                        }
                        if (logs.isNotBlank()) {
                            Text("Build logs (last 10,000 characters)", style = MaterialTheme.typography.labelLarge)
                            Text(logs.takeLast(10_000), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Security: tokens are encrypted with Android Keystore. Zolt sends them only to api.github.com over HTTPS. Repository contents are imported into this device's private app storage.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )

    if (confirmWorkflowRun) {
        AlertDialog(
            onDismissRequest = { confirmWorkflowRun = false },
            title = { Text("Run GitHub Actions workflow?") },
            text = { Text("Start '${selectedWorkflow?.name}' on ${selected?.fullName} branch '$branch'? This executes the repository's workflow code on GitHub-hosted runners. Make sure you trust the repository workflow and have reviewed its permissions and secrets.") },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    confirmWorkflowRun = false
                    val repo = selected ?: return@Button
                    val workflow = selectedWorkflow ?: return@Button
                    busy = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                GitHubIntegration(store.readGitHubToken()).dispatchWorkflow(repo.fullName, workflow.id, branch.trim())
                            }
                            status = "Workflow dispatch accepted. Refresh runs in a few seconds to see build/test progress."
                        } catch (e: Exception) { status = e.message ?: "Workflow dispatch failed." }
                        finally { busy = false }
                    }
                }) { Text("Run on GitHub") }
            },
            dismissButton = { TextButton(onClick = { confirmWorkflowRun = false }) { Text("Cancel") } }
        )
    }

    if (confirmPush) {
        AlertDialog(
            onDismissRequest = { confirmPush = false },
            title = { Text("Confirm GitHub push") },
            text = { Text("Upload the safe text files from local project '${workspace.activeProject().orEmpty()}' to ${selected?.fullName} / $branch and create a commit? This changes the remote branch. Review your project before continuing.") },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    confirmPush = false
                    val repo = selected ?: return@Button
                    val active = workspace.activeProject() ?: return@Button
                    busy = true
                    scope.launch {
                        try {
                            val snapshot = withContext(Dispatchers.IO) { workspace.exportFiles(active) }
                            val sha = withContext(Dispatchers.IO) {
                                GitHubIntegration(store.readGitHubToken()).pushProject(repo.fullName, branch.trim(), snapshot)
                            }
                            status = "Pushed ${snapshot.size} files in commit ${sha.take(7)}."
                        } catch (e: Exception) {
                            status = e.message ?: "GitHub push failed."
                        } finally { busy = false }
                    }
                }) { Text("Push commit") }
            },
            dismissButton = { TextButton(onClick = { confirmPush = false }) { Text("Cancel") } }
        )
    }
}
