package com.maxtos.zolt.coding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WorkspaceDialog(workspace: ProjectWorkspace, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(workspace.projects()) }
    var project by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<WorkspaceFile>>(emptyList()) }
    var path by remember { mutableStateOf<String?>(null) }
    var before by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }
    var newPath by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Projects stay on this device. Nothing is uploaded.") }
    var busy by remember { mutableStateOf(false) }
    var saveConfirm by remember { mutableStateOf(false) }
    var undoConfirm by remember { mutableStateOf(false) }

    fun refresh() { project?.let { files = workspace.files(it) } }

    AlertDialog(onDismissRequest = onDismiss, title = { Text(project ?: "Local project workspace") }, text = {
        Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(status, style = MaterialTheme.typography.bodySmall)
            if (project == null) {
                OutlinedTextField(projectName, { projectName = it }, label = { Text("Project name") }, singleLine = true)
                Button(enabled = projectName.isNotBlank() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val p = withContext(Dispatchers.IO) { workspace.createProject(projectName) }
                            projects = workspace.projects(); project = p.name; workspace.setActiveProject(p.name); files = emptyList(); projectName = ""
                            status = "Created in private app storage."
                        } catch (e: Exception) { status = e.message ?: "Create failed." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Create project") }
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(projects, key = { it.name }) { p ->
                        TextButton(onClick = { project = p.name; workspace.setActiveProject(p.name); files = workspace.files(p.name); path = null; status = "Selected as active Builder project. Private local workspace." }) {
                            Text(p.name)
                        }
                    }
                }
            } else {
                TextButton(onClick = { project = null; path = null; projects = workspace.projects() }) { Text("← All projects") }
                OutlinedTextField(newPath, { newPath = it }, label = { Text("New file path") }, singleLine = true)
                Button(enabled = newPath.isNotBlank() && !busy, onClick = {
                    val p = project!!; val target = newPath.trim(); busy = true
                    scope.launch {
                        try { withContext(Dispatchers.IO) { workspace.createFile(p, target) }; newPath = ""; refresh(); status = "File created locally." }
                        catch (e: Exception) { status = e.message ?: "Create file failed." }
                        finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Create file") }
                LazyColumn(Modifier.heightIn(max = 145.dp)) {
                    items(files, key = { it.path }) { file ->
                        TextButton(onClick = {
                            val p = project!!; val target = file.path; busy = true
                            scope.launch {
                                try { val text = withContext(Dispatchers.IO) { workspace.read(p, target) }; path = target; before = text; content = text; status = "Editing $target. Changes are not saved yet." }
                                catch (e: Exception) { status = e.message ?: "Open failed." }
                                finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("${file.path}  •  ${file.bytes} B") }
                    }
                }
                path?.let { target ->
                    Text("File: $target")
                    OutlinedTextField(content, { content = it }, label = { Text("File content") }, minLines = 4, maxLines = 9, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = content != before && !busy, onClick = { saveConfirm = true }) { Text("Review & save") }
                        OutlinedButton(enabled = !busy, onClick = { undoConfirm = true }) { Text("Undo") }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })

    if (saveConfirm) AlertDialog(
        onDismissRequest = { saveConfirm = false }, title = { Text("Approve file change") },
        text = { Text("Path: ${path ?: ""}\n\nOld content:\n${before.take(220)}\n\nNew content:\n${content.take(220)}\n\nA private backup will be saved first. No code is executed or uploaded.") },
        confirmButton = { Button(onClick = {
            saveConfirm = false; val p = project ?: return@Button; val target = path ?: return@Button; val updated = content; busy = true
            scope.launch {
                try { withContext(Dispatchers.IO) { workspace.saveReviewed(p, target, updated) }; before = updated; refresh(); status = "Saved locally. Backup created." }
                catch (e: Exception) { status = e.message ?: "Save failed." }
                finally { busy = false }
            }
        }) { Text("Apply change") } },
        dismissButton = { TextButton(onClick = { saveConfirm = false }) { Text("Cancel") } }
    )

    if (undoConfirm) AlertDialog(
        onDismissRequest = { undoConfirm = false }, title = { Text("Restore previous version?") },
        text = { Text("Restore the latest saved backup for this file?") },
        confirmButton = { Button(onClick = {
            undoConfirm = false; val p = project ?: return@Button; val target = path ?: return@Button; busy = true
            scope.launch {
                try {
                    val restored = withContext(Dispatchers.IO) { workspace.undo(p, target) }
                    if (restored) { val text = withContext(Dispatchers.IO) { workspace.read(p, target) }; before = text; content = text; status = "Previous version restored." }
                    else status = "No backup exists for this file."
                    refresh()
                } catch (e: Exception) { status = e.message ?: "Undo failed." }
                finally { busy = false }
            }
        }) { Text("Restore") } },
        dismissButton = { TextButton(onClick = { undoConfirm = false }) { Text("Cancel") } }
    )
}
