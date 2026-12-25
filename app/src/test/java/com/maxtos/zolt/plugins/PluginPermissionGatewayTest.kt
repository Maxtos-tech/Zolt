package com.maxtos.zolt.plugins

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginPermissionGatewayTest {
    private val manifest = PluginManifest(
        id = "test.safe-plugin",
        name = "Safe test plugin",
        version = "1.0.0",
        requestedPermissions = setOf(PluginPermission.READ_USER_SELECTED_FILES),
        sourceUrl = "https://example.com/plugin.json"
    )

    @Test
    fun approvalRequiresExplicitUserConfirmation() {
        val gateway = PluginPermissionGateway()
        val result = runCatching {
            gateway.approve(manifest, setOf(PluginPermission.READ_USER_SELECTED_FILES), userConfirmed = false)
        }
        assertTrue(result.isFailure)
        assertFalse(gateway.isAllowed(manifest.id, PluginPermission.READ_USER_SELECTED_FILES))
    }

    @Test
    fun pluginCannotReceiveUndeclaredPermission() {
        val gateway = PluginPermissionGateway()
        val result = runCatching {
            gateway.approve(manifest, setOf(PluginPermission.NETWORK), userConfirmed = true)
        }
        assertTrue(result.isFailure)
        assertFalse(gateway.isAllowed(manifest.id, PluginPermission.NETWORK))
    }

    @Test
    fun revocationImmediatelyRemovesPermission() {
        val gateway = PluginPermissionGateway()
        gateway.approve(manifest, setOf(PluginPermission.READ_USER_SELECTED_FILES), userConfirmed = true)
        assertTrue(gateway.isAllowed(manifest.id, PluginPermission.READ_USER_SELECTED_FILES))
        gateway.revoke(manifest.id)
        assertFalse(gateway.isAllowed(manifest.id, PluginPermission.READ_USER_SELECTED_FILES))
    }

    @Test
    fun insecurePluginSourceIsRejected() {
        val gateway = PluginPermissionGateway()
        val insecure = manifest.copy(sourceUrl = "http://example.com/plugin.json")
        assertTrue(runCatching {
            gateway.approve(insecure, setOf(PluginPermission.READ_USER_SELECTED_FILES), userConfirmed = true)
        }.isFailure)
    }
}
