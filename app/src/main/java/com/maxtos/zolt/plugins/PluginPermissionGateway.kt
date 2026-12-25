package com.maxtos.zolt.plugins

/**
 * Permission policy for future plugin adapters.
 * This registry deliberately does not execute downloaded code.
 * A host plugin runner must request and verify each permission immediately before an action.
 */
enum class PluginPermission {
    NETWORK,
    READ_USER_SELECTED_FILES,
    WRITE_USER_SELECTED_FILES,
    NOTIFICATIONS,
    CLIPBOARD_READ,
    DEVICE_INTEGRATION
}

data class PluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val requestedPermissions: Set<PluginPermission>,
    val sourceUrl: String
)

data class PluginApproval(
    val pluginId: String,
    val approvedPermissions: Set<PluginPermission>,
    val approvedAt: Long
)

class PluginPermissionGateway {
    private val approvals = mutableMapOf<String, PluginApproval>()

    fun approve(
        manifest: PluginManifest,
        permissions: Set<PluginPermission>,
        userConfirmed: Boolean
    ): PluginApproval {
        require(manifest.id.matches(Regex("[a-zA-Z0-9_.-]{3,80}"))) { "Invalid plugin identifier." }
        require(manifest.name.isNotBlank() && manifest.version.isNotBlank()) { "Plugin metadata is incomplete." }
        val sourceUri = runCatching { java.net.URI(manifest.sourceUrl) }.getOrNull()
        require(sourceUri?.scheme == "https" && !sourceUri.host.isNullOrBlank()) {
            "Plugins must come from a valid HTTPS source with a hostname."
        }
        require(permissions.all { it in manifest.requestedPermissions }) {
            "A plugin cannot receive permissions it did not declare."
        }
        require(userConfirmed) { "User approval is required before granting plugin permissions." }
        return PluginApproval(manifest.id, permissions.toSet(), System.currentTimeMillis())
            .also { approvals[manifest.id] = it }
    }

    fun isAllowed(pluginId: String, permission: PluginPermission): Boolean =
        approvals[pluginId]?.approvedPermissions?.contains(permission) == true

    fun revoke(pluginId: String) {
        approvals.remove(pluginId)
    }

    fun revokeAll() {
        approvals.clear()
    }

    fun approvedPlugins(): List<PluginApproval> = approvals.values.toList()
}
