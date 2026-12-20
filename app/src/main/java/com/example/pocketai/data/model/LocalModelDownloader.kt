package com.example.pocketai.data.model

import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class LocalModelDownloader(
    private val client: OkHttpClient,
    private val installer: LocalModelInstaller,
) {
    suspend fun download(
        spec: LocalModelSpec,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): LocalModelInstallResult = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder()
                .url(spec.downloadUrl)
                .header("Accept-Encoding", "identity")
                .build()
        } catch (_: IllegalArgumentException) {
            return@withContext LocalModelInstallResult.Failure(LocalModelError.SOURCE_UNAVAILABLE)
        }

        val call = client.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext LocalModelInstallResult.Failure(
                        error = LocalModelError.DOWNLOAD_FAILED,
                        detail = "http=${response.code}",
                    )
                }
                val body = response.body
                    ?: return@withContext LocalModelInstallResult.Failure(
                        LocalModelError.DOWNLOAD_FAILED,
                    )
                val totalBytes = body.contentLength().takeIf { it > 0 } ?: spec.expectedSizeBytes
                installer.installFromStream(
                    spec = spec,
                    openSource = { body.byteStream() },
                    totalBytes = totalBytes,
                    onProgress = onProgress,
                )
            }
        } catch (error: CancellationException) {
            call.cancel()
            throw error
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            LocalModelInstallResult.Failure(LocalModelError.DOWNLOAD_FAILED)
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            LocalModelInstallResult.Failure(LocalModelError.IO_ERROR)
        }
    }
}
