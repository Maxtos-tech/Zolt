package com.maxtos.zolt.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxtos.zolt.data.DocumentEntity
import kotlinx.coroutines.launch

@Composable
fun DocumentsDialog(repository: DocumentRepository, onImport: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var documents by remember { mutableStateOf<List<DocumentEntity>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { documents = repository.list() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document library") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Import PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML or RTF. Extracted text is indexed locally and relevant passages are added to chat.")
                Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import files") }
                if (status.isNotBlank()) Text(status)
                Text("Indexed documents (${documents.size})")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(documents, key = { it.id }) { document ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(document.displayName)
                                Text("${document.characterCount} characters")
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    repository.delete(document.id)
                                    documents = repository.list()
                                    status = "Document removed from the local index."
                                }
                            }) { Text("Delete") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
