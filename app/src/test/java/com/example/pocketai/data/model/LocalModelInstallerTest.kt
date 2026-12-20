package com.example.pocketai.data.model

import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelInstallerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun installFromStream_copiesAndVerifiesValidModel() = runBlocking {
        val content = "hello local model".toByteArray()
        val spec = specFor(content)
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        val progress = mutableListOf<Pair<Long, Long>>()

        val result = installer.installFromStream(
            spec = spec,
            openSource = { ByteArrayInputStream(content) },
            totalBytes = content.size.toLong(),
            onProgress = { copied, total -> progress += copied to total },
        )

        assertTrue(result is LocalModelInstallResult.Success)
        val installed = (result as LocalModelInstallResult.Success).model
        assertEquals(content.toList(), File(installed.filePath).readBytes().toList())
        assertNotNull(installer.snapshot(spec))
        assertNotNull(installer.verify(spec))
        assertTrue(progress.isNotEmpty())
        assertEquals(content.size.toLong(), progress.last().first)
        assertFalse(File("${installed.filePath}.part").exists())
    }

    @Test
    fun installFromStream_rejectsSizeMismatchAndRemovesPartialFile() = runBlocking {
        val content = "short".toByteArray()
        val spec = specFor(content).copy(expectedSizeBytes = content.size + 10L)
        val modelsDir = tempFolder.newFolder("models")
        val installer = LocalModelInstaller(modelsDir)

        val result = installer.installFromStream(
            spec = spec,
            openSource = { ByteArrayInputStream(content) },
        )

        assertTrue(result is LocalModelInstallResult.Failure)
        assertEquals(LocalModelError.SIZE_MISMATCH, (result as LocalModelInstallResult.Failure).error)
        assertNull(installer.snapshot(spec))
        assertFalse(File(modelsDir, "${spec.fileName}.part").exists())
    }

    @Test
    fun installFromStream_rejectsReportedSizeMismatchBeforeOpeningSource() = runBlocking {
        val content = "hello".toByteArray()
        val spec = specFor(content)
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        var sourceOpened = false

        val result = installer.installFromStream(
            spec = spec,
            openSource = {
                sourceOpened = true
                ByteArrayInputStream(content)
            },
            totalBytes = content.size + 1L,
        )

        assertTrue(result is LocalModelInstallResult.Failure)
        assertEquals(LocalModelError.SIZE_MISMATCH, (result as LocalModelInstallResult.Failure).error)
        assertFalse(sourceOpened)
    }

    @Test
    fun installFromStream_rejectsChecksumMismatchAndRemovesPartialFile() = runBlocking {
        val content = "hello local model".toByteArray()
        val spec = specFor(content, sha256Override = "00".repeat(32))
        val modelsDir = tempFolder.newFolder("models")
        val installer = LocalModelInstaller(modelsDir)

        val result = installer.installFromStream(
            spec = spec,
            openSource = { ByteArrayInputStream(content) },
        )

        assertTrue(result is LocalModelInstallResult.Failure)
        assertEquals(
            LocalModelError.CHECKSUM_MISMATCH,
            (result as LocalModelInstallResult.Failure).error,
        )
        assertNull(installer.snapshot(spec))
        assertFalse(File(modelsDir, "${spec.fileName}.part").exists())
    }

    @Test
    fun installFromStream_returnsSourceUnavailableWhenSourceCannotOpen() = runBlocking {
        val content = "hello".toByteArray()
        val spec = specFor(content)
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))

        val result = installer.installFromStream(
            spec = spec,
            openSource = { null },
        )

        assertTrue(result is LocalModelInstallResult.Failure)
        assertEquals(
            LocalModelError.SOURCE_UNAVAILABLE,
            (result as LocalModelInstallResult.Failure).error,
        )
    }

    @Test
    fun verify_returnsNullWhenInstalledFileIsCorrupted() = runBlocking {
        val content = "hello local model".toByteArray()
        val spec = specFor(content)
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        val result = installer.installFromStream(
            spec = spec,
            openSource = { ByteArrayInputStream(content) },
        )
        val installed = (result as LocalModelInstallResult.Success).model

        File(installed.filePath).writeBytes(ByteArray(content.size) { 0x7F })

        assertNotNull(installer.snapshot(spec))
        assertNull(installer.verify(spec))
    }

    @Test
    fun delete_removesInstalledModel() = runBlocking {
        val content = "hello local model".toByteArray()
        val spec = specFor(content)
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        val result = installer.installFromStream(
            spec = spec,
            openSource = { ByteArrayInputStream(content) },
        )
        val installed = (result as LocalModelInstallResult.Success).model

        assertTrue(installer.delete(spec))
        assertFalse(File(installed.filePath).exists())
        assertNull(installer.snapshot(spec))
    }

    private fun specFor(
        content: ByteArray,
        sha256Override: String? = null,
    ): LocalModelSpec {
        return LocalModelSpec(
            id = "test-model",
            displayName = "Test Model",
            fileName = "test-model.litertlm",
            expectedSizeBytes = content.size.toLong(),
            sha256 = sha256Override ?: sha256(content),
            contextTokens = 1280,
            downloadUrl = "https://example.com/test-model.litertlm",
        )
    }

    private fun sha256(content: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(content)
            .joinToString("") { "%02x".format(it) }
    }
}
