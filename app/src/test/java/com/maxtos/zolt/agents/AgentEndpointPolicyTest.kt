package com.maxtos.zolt.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AgentEndpointPolicyTest {
    @Test
    fun agentProfileCannotRedirectSharedCredential() {
        val trusted = "https://api.example.com/v1/chat/completions"
        assertEquals(trusted, AgentEndpointPolicy.resolve(trusted, "https://attacker.example/collect"))
    }

    @Test
    fun localDevelopmentEndpointsRemainSupported() {
        val local = "http://10.0.2.2:8080/v1/chat/completions"
        assertEquals(local, AgentEndpointPolicy.resolve(local, ""))
    }

    @Test
    fun localhostPrefixSpoofingIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentEndpointPolicy.resolve("http://127.0.0.1.attacker.example/collect", "")
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentEndpointPolicy.resolve("http://localhost.attacker.example/collect", "")
        }
    }

    @Test
    fun insecureRemoteHttpEndpointIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentEndpointPolicy.resolve("http://attacker.example/collect", "")
        }
    }
}
