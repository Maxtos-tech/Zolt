package com.maxtos.zolt.plugins

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class ZoltCapability(val label: String, val description: String) {
    NETWORK("Network access", "Make outbound internet requests."),
    READ_SELECTED_FILES("Read selected files", "Read only files explicitly selected by the user."),
    WRITE_SELECTED_FILES("Write selected files", "Modify only files explicitly selected by the user."),
    CLIPBOARD("Clipboard", "Read or write clipboard contents."),
    NOTIFICATIONS("Notifications", "Post app notifications."),
    DEVICE("Device integrations", "Access supported device services.")
}

data class PermissionHistoryEntry(
    val timestamp: Long,
    val pluginId: String,
    val capability: String,
    val action: String
)

object PluginCapabilityPolicy {
    fun mayGrant(capability: ZoltCapability, requested: Set<ZoltCapability>, userConfirmed: Boolean): Boolean =
        userConfirmed && capability in requested

    fun canAccess(capability: ZoltCapability, requested: Set<ZoltCapability>, granted: Set<ZoltCapability>): Boolean =
        capability in requested && capability in granted
}

/**
 * Persistent deny-by-default permission ledger. Grants are capability-specific,
 * scoped to a plugin ID, and revocation is checked synchronously at use time.
 * This is a policy store; it does not itself create an OS process sandbox.
 */
class PluginPermissionStore(private val prefs: SharedPreferences) {
    private fun key(pluginId: String, capability: ZoltCapability) =
        "permission.$pluginId.${capability.name}"

    fun isGranted(pluginId: String, capability: ZoltCapability): Boolean =
        prefs.getBoolean(key(pluginId, capability), false)

    @Synchronized
    fun setGranted(pluginId: String, capability: ZoltCapability, granted: Boolean, userConfirmed: Boolean, requestedCapabilities: Set<ZoltCapability>) {
        require(pluginId.matches(Regex("[A-Za-z0-9_.-]{3,80}"))) { "Invalid plugin identifier." }
        require(capability in requestedCapabilities) { "A plugin cannot receive a capability it did not declare." }
        require(userConfirmed) { "Explicit user confirmation is required." }
        prefs.edit().putBoolean(key(pluginId, capability), granted).apply()
        record(pluginId, capability.name, if (granted) "GRANTED" else "REVOKED")
    }

    @Synchronized
    fun revokeAll(pluginId: String) {
        ZoltCapability.entries.forEach { prefs.edit().remove(key(pluginId, it)).apply() }
        record(pluginId, "*", "REVOKED_ALL")
    }

    fun history(): List<PermissionHistoryEntry> = runCatching {
        val array = JSONArray(prefs.getString("permission.history", "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            PermissionHistoryEntry(o.optLong("timestamp"), o.optString("pluginId"),
                o.optString("capability"), o.optString("action"))
        }
    }.getOrDefault(emptyList())

    private fun record(pluginId: String, capability: String, action: String) {
        val items = history().takeLast(499).toMutableList()
        items += PermissionHistoryEntry(System.currentTimeMillis(), pluginId, capability, action)
        val array = JSONArray()
        items.forEach { e -> array.put(JSONObject().put("timestamp", e.timestamp)
            .put("pluginId", e.pluginId).put("capability", e.capability).put("action", e.action)) }
        prefs.edit().putString("permission.history", array.toString()).apply()
    }
}
