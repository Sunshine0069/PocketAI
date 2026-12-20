package com.example.pocketai.data.model

import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelDownloaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun download_savesAndVerifiesModel() = runBlocking {
        val body = "downloaded local model"
        val content = body.toByteArray()
        val spec = specFor(content)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(body),
        )
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        val downloader = LocalModelDownloader(OkHttpClient(), installer)
        val progress = mutableListOf<Pair<Long, Long>>()

        val result = downloader.download(spec) { downloaded, total ->
            progress += downloaded to total
        }

        assertTrue(result is LocalModelInstallResult.Success)
        val installed = (result as LocalModelInstallResult.Success).model
        assertEquals(content.toList(), File(installed.filePath).readBytes().toList())
        assertEquals("/test-model.litertlm", server.takeRequest().path)
        assertTrue(progress.isNotEmpty())
    }

    @Test
    fun download_mapsHttpFailureToDownloadFailed() = runBlocking {
        val spec = specFor("content".toByteArray())
        server.enqueue(MockResponse().setResponseCode(404))
        val installer = LocalModelInstaller(tempFolder.newFolder("models"))
        val downloader = LocalModelDownloader(OkHttpClient(), installer)

        val result = downloader.download(spec)

        assertTrue(result is LocalModelInstallResult.Failure)
        assertEquals(
            LocalModelError.DOWNLOAD_FAILED,
            (result as LocalModelInstallResult.Failure).error,
        )
    }

    private fun specFor(content: ByteArray): LocalModelSpec {
        return LocalModelSpec(
            id = "test-model",
            displayName = "Test Model",
            fileName = "test-model.litertlm",
            expectedSizeBytes = content.size.toLong(),
            sha256 = sha256(content),
            contextTokens = 1280,
            downloadUrl = server.url("/test-model.litertlm").toString(),
        )
    }

    private fun sha256(content: ByteArray): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(content)
            .joinToString("") { "%02x".format(it) }
    }
}
