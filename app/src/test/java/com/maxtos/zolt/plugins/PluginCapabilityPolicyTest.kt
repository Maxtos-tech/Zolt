package com.maxtos.zolt.plugins

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginCapabilityPolicyTest {
    @Test fun undeclaredPermissionCannotBeGrantedEvenWithConfirmation() {
        assertFalse(PluginCapabilityPolicy.mayGrant(
            ZoltCapability.NETWORK, emptySet(), userConfirmed = true
        ))
    }

    @Test fun declaredPermissionStillRequiresUserConfirmation() {
        assertFalse(PluginCapabilityPolicy.mayGrant(
            ZoltCapability.READ_SELECTED_FILES,
            setOf(ZoltCapability.READ_SELECTED_FILES),
            userConfirmed = false
        ))
    }

    @Test fun accessRequiresBothDeclarationAndGrant() {
        val declared = setOf(ZoltCapability.READ_SELECTED_FILES)
        assertFalse(PluginCapabilityPolicy.canAccess(
            ZoltCapability.NETWORK, declared, setOf(ZoltCapability.NETWORK)
        ))
        assertFalse(PluginCapabilityPolicy.canAccess(
            ZoltCapability.READ_SELECTED_FILES, declared, emptySet()
        ))
        assertTrue(PluginCapabilityPolicy.canAccess(
            ZoltCapability.READ_SELECTED_FILES, declared, declared
        ))
    }

    @Test fun revocationRemovesEffectiveAccess() {
        val declared = setOf(ZoltCapability.NETWORK)
        assertTrue(PluginCapabilityPolicy.canAccess(
            ZoltCapability.NETWORK, declared, declared
        ))
        assertFalse(PluginCapabilityPolicy.canAccess(
            ZoltCapability.NETWORK, declared, emptySet()
        ))
    }
}
