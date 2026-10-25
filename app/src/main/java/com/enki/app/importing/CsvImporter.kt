package com.enki.app.importing

import com.enki.app.data.ImportSummary
import com.enki.app.data.WordRepository
import java.io.File
import java.io.InputStream

sealed interface ImportResult {
    data class Success(val summary: ImportSummary) : ImportResult
    data class Failure(val errors: List<CsvError>) : ImportResult
}

/** Bounded temp-file staging, then an all-or-nothing repository write. */
class CsvImporter(
    private val repository: WordRepository,
    private val cacheDirectory: File,
) {
    suspend fun import(input: InputStream, contentLength: Long): ImportResult {
        if (contentLength > MAX_UPLOAD_BYTES) return tooLarge()
        val cacheFile = File.createTempFile("enki-import", ".csv", cacheDirectory)
        try {
            if (copyBounded(input, cacheFile) > MAX_UPLOAD_BYTES) return tooLarge()
            val parsed = CsvWordParser().parse(cacheFile.inputStream())
            if (parsed.errors.isNotEmpty()) return ImportResult.Failure(parsed.errors)
            return ImportResult.Success(repository.upsert(parsed.rows))
        } finally {
            cacheFile.delete()
        }
    }

    /** Copies at most MAX_UPLOAD_BYTES + 1 bytes; the extra byte proves oversize without unbounded disk use. */
    private fun copyBounded(input: InputStream, target: File): Long {
        target.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_UPLOAD_BYTES + 1) break // oversize proven; the partial chunk is never written
                out.write(buffer, 0, read)
            }
            return total
        }
    }

    private fun tooLarge() = ImportResult.Failure(listOf(CsvError(row = 0, column = null, message = "文件超过 20 MiB 上限")))

    companion object {
        const val MAX_UPLOAD_BYTES: Long = 20L * 1024 * 1024
    }
}
