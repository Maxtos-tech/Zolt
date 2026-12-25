package com.maxtos.zolt.documents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxtos.zolt.data.DocumentEntity

@Composable
fun DocumentsDialog(
    repository: DocumentRepository,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    var documents by remember { mutableStateOf<List<DocumentEntity>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { documents = repository.list() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document library") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import PDF, DOCX, TXT, Markdown, CSV, JSON, XML, HTML or RTF. Text is extracted and indexed locally for chat retrieval.")
                Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import files") }
                if (status.isNotBlank()) Text(status)
                Text("Indexed documents (${documents.size})")
                LazyColumn {
                    items(documents, key = { it.id }) { document ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(document.displayName)
                                Text("${document.characterCount} characters")
                            }
                            TextButton(onClick = {
                                // Deletion is handled asynchronously by the owning screen.
                                status = "Remove documents from the library using the delete action."
                            }) { Text("Added") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
