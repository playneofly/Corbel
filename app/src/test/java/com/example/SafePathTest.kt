package com.example

import com.example.core.security.InsecureUrlException
import com.example.core.security.UrlSecurity
import com.example.data.files.PathTraversalException
import com.example.data.files.SafePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SafePathTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolvesValidNestedRelativePath() {
        val root = tempFolder.newFolder("project")
        val resolved = SafePath.resolve(root, "src/main/App.kt")
        assertEquals(File(root.canonicalFile, "src/main/App.kt").path, resolved.path)
        assertEquals("src/main/App.kt", SafePath.relativeToRoot(root, resolved))
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsParentDirectoryTraversal() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "../secret.txt")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsNestedParentTraversal() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "src/../../outside.txt")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsBackslashTraversal() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "..\\secret.txt")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsAbsolutePath() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "/etc/passwd")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsNullByte() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "src/main.kt\u0000.txt")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsDriveQualifiedPath() {
        val root = tempFolder.newFolder("project")
        SafePath.resolve(root, "C:/Windows/System32/drivers")
    }

    @Test(expected = PathTraversalException::class)
    fun rejectsSiblingPrefixEscapeViaSymlink() {
        val root = tempFolder.newFolder("project")
        val sibling = tempFolder.newFolder("project2")
        val secretFile = File(sibling, "secret.txt").apply { writeText("top-secret") }
        val link = File(root, "escape.txt")
        Files.createSymbolicLink(link.toPath(), secretFile.toPath())
        SafePath.resolve(root, "escape.txt")
    }

    @Test
    fun allowRootFlagPermitsEmptyOrDot() {
        val root = tempFolder.newFolder("project")
        assertEquals(root.canonicalFile.path, SafePath.resolve(root, "", allowRoot = true).path)
        assertEquals(root.canonicalFile.path, SafePath.resolve(root, ".", allowRoot = true).path)
    }

    @Test
    fun urlSecurityEnforcesHttpsAndOptInLocalHttp() {
        assertTrue(UrlSecurity.validateAndNormalizeBaseUrl("https://api.openai.com/v1/", false).isSuccess)
        val publicHttp = UrlSecurity.validateAndNormalizeBaseUrl("http://example.com/v1", true)
        assertTrue(publicHttp.isFailure)
        assertTrue(publicHttp.exceptionOrNull() is InsecureUrlException)

        assertTrue(UrlSecurity.validateAndNormalizeBaseUrl("http://localhost:11434/v1", false).isFailure)
        assertTrue(UrlSecurity.validateAndNormalizeBaseUrl("http://localhost:11434/v1", true).isSuccess)
        assertTrue(UrlSecurity.validateAndNormalizeBaseUrl("http://10.0.2.2:8000/v1", true).isSuccess)
        assertTrue(UrlSecurity.isLocalOrPrivateHost("192.168.1.42"))
        assertFalse(UrlSecurity.isLocalOrPrivateHost("8.8.8.8"))
    }
}
