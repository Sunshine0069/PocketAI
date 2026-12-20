package com.example.pocketai.data.model

import com.example.pocketai.model.InstalledLocalModel
import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class LocalModelInstaller(
    private val modelsDir: File,
) {
    fun snapshot(spec: LocalModelSpec): InstalledLocalModel? {
        val file = modelFile(spec)
        if (!file.isFile || file.length() != spec.expectedSizeBytes) {
            return null
        }
        return InstalledLocalModel(
            spec = spec,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
        )
    }

    fun verify(spec: LocalModelSpec): InstalledLocalModel? {
        val file = modelFile(spec)
        if (!file.isFile || file.length() != spec.expectedSizeBytes) {
            return null
        }

        val actualSha256 = try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) {
                        break
                    }
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().toHexString()
        } catch (_: Exception) {
            return null
        }

        if (!actualSha256.equals(spec.sha256, ignoreCase = true)) {
            return null
        }
        return InstalledLocalModel(
            spec = spec,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
        )
    }

    suspend fun installFromStream(
        spec: LocalModelSpec,
        openSource: () -> InputStream?,
        totalBytes: Long? = null,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): LocalModelInstallResult = withContext(Dispatchers.IO) {
        val partFile = partFile(spec)
        var completed = false
        try {
            if (!modelsDir.isDirectory && !modelsDir.mkdirs()) {
                return@withContext LocalModelInstallResult.Failure(LocalModelError.IO_ERROR)
            }
            val usableSpace = modelsDir.usableSpace
            if (usableSpace > 0 && usableSpace < spec.expectedSizeBytes + MIN_FREE_SPACE_BYTES) {
                return@withContext LocalModelInstallResult.Failure(
                    LocalModelError.INSUFFICIENT_STORAGE,
                )
            }
            if (totalBytes != null && totalBytes > 0 && totalBytes != spec.expectedSizeBytes) {
                return@withContext LocalModelInstallResult.Failure(
                    error = LocalModelError.SIZE_MISMATCH,
                    detail = "reported=$totalBytes expected=${spec.expectedSizeBytes}",
                )
            }

            val source = try {
                openSource()
            } catch (_: Exception) {
                null
            } ?: return@withContext LocalModelInstallResult.Failure(
                LocalModelError.SOURCE_UNAVAILABLE,
            )

            val progressTotal = totalBytes?.takeIf { it > 0 } ?: spec.expectedSizeBytes
            val copyFailure = source.use { input ->
                partFile.outputStream().buffered().use { output ->
                    copyAndVerify(
                        spec = spec,
                        input = input,
                        output = output,
                        progressTotal = progressTotal,
                        onProgress = onProgress,
                    )
                }
            }
            if (copyFailure != null) {
                return@withContext copyFailure
            }

            val target = modelFile(spec)
            if (target.exists() && !target.delete()) {
                return@withContext LocalModelInstallResult.Failure(LocalModelError.IO_ERROR)
            }
            if (!partFile.renameTo(target)) {
                return@withContext LocalModelInstallResult.Failure(LocalModelError.IO_ERROR)
            }
            completed = true
            LocalModelInstallResult.Success(
                InstalledLocalModel(
                    spec = spec,
                    filePath = target.absolutePath,
                    sizeBytes = target.length(),
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            LocalModelInstallResult.Failure(LocalModelError.IO_ERROR)
        } finally {
            if (!completed && partFile.exists()) {
                partFile.delete()
            }
        }
    }

    fun delete(spec: LocalModelSpec): Boolean {
        val target = modelFile(spec)
        val part = partFile(spec)
        var deleted = true
        if (part.exists()) {
            deleted = part.delete() && deleted
        }
        if (target.exists()) {
            deleted = target.delete() && deleted
        }
        return deleted
    }

    private suspend fun copyAndVerify(
        spec: LocalModelSpec,
        input: InputStream,
        output: OutputStream,
        progressTotal: Long,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit,
    ): LocalModelInstallResult? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var copiedBytes = 0L
        var lastReportedBytes = -PROGRESS_STEP_BYTES

        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) {
                break
            }
            if (read == 0) {
                continue
            }
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            copiedBytes += read
            if (copiedBytes - lastReportedBytes >= PROGRESS_STEP_BYTES) {
                lastReportedBytes = copiedBytes
                onProgress(copiedBytes, progressTotal)
            }
        }
        output.flush()
        onProgress(copiedBytes, progressTotal)

        if (copiedBytes != spec.expectedSizeBytes) {
            return LocalModelInstallResult.Failure(
                error = LocalModelError.SIZE_MISMATCH,
                detail = "actual=$copiedBytes expected=${spec.expectedSizeBytes}",
            )
        }

        val actualSha256 = digest.digest().toHexString()
        if (!actualSha256.equals(spec.sha256, ignoreCase = true)) {
            return LocalModelInstallResult.Failure(LocalModelError.CHECKSUM_MISMATCH)
        }
        return null
    }

    private fun modelFile(spec: LocalModelSpec): File = File(modelsDir, spec.fileName)

    private fun partFile(spec: LocalModelSpec): File = File(modelsDir, "${spec.fileName}.part")

    private fun ByteArray.toHexString(): String {
        val chars = CharArray(size * 2)
        for (index in indices) {
            val value = this[index].toInt() and 0xFF
            chars[index * 2] = HEX_CHARS[value ushr 4]
            chars[index * 2 + 1] = HEX_CHARS[value and 0x0F]
        }
        return String(chars)
    }

    private companion object {
        const val PROGRESS_STEP_BYTES = 2L * 1024 * 1024
        const val MIN_FREE_SPACE_BYTES = 32L * 1024 * 1024
        const val HEX_CHARS = "0123456789abcdef"
    }
}
