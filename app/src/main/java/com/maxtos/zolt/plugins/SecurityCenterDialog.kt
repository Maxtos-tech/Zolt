package com.maxtos.zolt.plugins

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun SecurityCenterDialog(runtime: PluginRuntime, permissionStore: PluginPermissionStore, onDismiss: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    val events = remember(refresh) { (runtime.auditEvents().map {
        PermissionHistoryEntry(it.timestamp, it.pluginId, it.action, it.outcome)
    } + permissionStore.history()).sortedByDescending { it.timestamp }.take(40) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Security & permissions") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Current built-in plugin access", style = MaterialTheme.typography.titleSmall)
                runtime.plugins().forEach { plugin ->
                    Card {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                            Text(plugin.description, style = MaterialTheme.typography.bodySmall)
                            Text("Network: NONE • Files: NONE • Clipboard: NONE • Device: NONE",
                                style = MaterialTheme.typography.labelSmall)
                            Text("Execution: in-process allow-listed Kotlin actions; no downloaded code or shell.",
                                style = MaterialTheme.typography.labelSmall)
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("Plugin enabled", modifier = Modifier.weight(1f))
                                Switch(checked = runtime.isApproved(plugin.id), onCheckedChange = {
                                    runtime.setApproved(plugin.id, it); refresh++
                                })
                            }
                            Text("Actions: ${plugin.actions.joinToString()}",
                                style = MaterialTheme.typography.labelSmall)
                            Text("Per-plugin capability permissions", style = MaterialTheme.typography.labelMedium)
                            ZoltCapability.entries.forEach { capability ->
                                val requested = capability in plugin.requestedCapabilities
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(capability.label, style = MaterialTheme.typography.bodySmall)
                                        Text(if (requested) capability.description else "Not requested by this plugin",
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    Switch(
                                        checked = requested && permissionStore.isGranted(plugin.id, capability),
                                        enabled = requested,
                                        onCheckedChange = { granted ->
                                            permissionStore.setGranted(plugin.id, capability, granted, userConfirmed = true, requestedCapabilities = plugin.requestedCapabilities)
                                            refresh++
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Text("Permission ledger", style = MaterialTheme.typography.titleSmall)
                Text("All capability grants are deny-by-default. No current built-in plugin declares network, file, clipboard, notification or device permissions. These controls do not imply third-party plugin sandboxing.",
                    style = MaterialTheme.typography.bodySmall)
                ZoltCapability.entries.forEach { capability ->
                    Text("${capability.label}: not requested by installed built-in plugins",
                        style = MaterialTheme.typography.bodySmall)
                }
                Text("Recent permission and plugin history", style = MaterialTheme.typography.titleSmall)
                if (events.isEmpty()) Text("No permission changes recorded.", style = MaterialTheme.typography.bodySmall)
                events.forEach { event ->
                    Text("${DateFormat.getDateTimeInstance().format(Date(event.timestamp))} • ${event.pluginId} • ${event.capability}: ${event.action}",
                        style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { runtime.plugins().forEach { runtime.setApproved(it.id, false) }; 
                    runtime.plugins().forEach { permissionStore.revokeAll(it.id) }; refresh++ }) {
                    Text("Revoke all plugin approvals and grants")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
