package com.maxtos.zolt.coding

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspacePathPolicyTest {
    private val blocked = setOf(".env", "local.properties", "credentials.json")

    @Test fun acceptsNormalRelativeFile() {
        val root = Files.createTempDirectory("zolt-workspace").toFile()
        val resolved = WorkspacePathPolicy.resolveWithin(root, "src/Main.kt", blocked)
        assertEquals(File(root, "src/Main.kt").canonicalFile, resolved)
        root.deleteRecursively()
    }

    @Test fun rejectsParentTraversalAndAbsolutePaths() {
        val root = Files.createTempDirectory("zolt-workspace").toFile()
        assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "../outside.txt", blocked) }.isFailure)
        assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "/tmp/outside.txt", blocked) }.isFailure)
        root.deleteRecursively()
    }

    @Test fun rejectsSensitiveCredentialFiles() {
        val root = Files.createTempDirectory("zolt-workspace").toFile()
        assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "config/.env", blocked) }.isFailure)
        assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "keys/private.pem", blocked) }.isFailure)
        assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "token.txt", blocked) }.isFailure)
        root.deleteRecursively()
    }

    @Test fun rejectsFirebaseAndServiceAccountFiles() {
        assertTrue(!WorkspacePathPolicy.isSafePath("app/google-services.json", emptySet()))
        assertTrue(!WorkspacePathPolicy.isSafePath("service-account.json", emptySet()))
        assertTrue(!WorkspacePathPolicy.isSafePath("keys/firebase-adminsdk-prod.json", emptySet()))
        assertTrue(!WorkspacePathPolicy.isSafePath("ios/GoogleService-Info.plist", emptySet()))
    }

    @Test fun detectsCommonCredentialPatternsInFileContents() {
        assertTrue(WorkspacePathPolicy.containsLikelySecret("api_key = sk-123456789012345678901234"))
        assertTrue(WorkspacePathPolicy.containsLikelySecret("-----BEGIN PRIVATE KEY-----"))
        assertTrue(!WorkspacePathPolicy.containsLikelySecret("fun calculate(value: Int) = value + 1"))
    }

    @Test fun rejectsSymlinkEscapeWhenSupported() {
        val parent = Files.createTempDirectory("zolt-parent").toFile()
        val root = File(parent, "project").apply { mkdir() }
        val outside = File(parent, "outside").apply { mkdir() }
        val link = File(root, "linked")
        val created = runCatching { Files.createSymbolicLink(link.toPath(), outside.toPath()) }.isSuccess
        if (created) {
            assertTrue(runCatching { WorkspacePathPolicy.resolveWithin(root, "linked/secret.txt", blocked) }.isFailure)
        }
        parent.deleteRecursively()
    }
}
