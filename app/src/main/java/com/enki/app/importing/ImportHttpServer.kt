package com.enki.app.importing

import com.enki.app.data.ImportSummary
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoHTTPD.ResponseException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Temporary LAN server exposing exactly three routes: `GET /` (upload form), `GET /health`,
 * and `POST /upload` (one multipart field named `file`, .csv only). `start`, `stop`, and
 * `listeningPort` are inherited from NanoHTTPD; port 0 binds an ephemeral port.
 *
 * [upload] is the CSV import pipeline (production wiring: `importer::import`); the response
 * never echoes filesystem paths or database details. One upload may run at a time.
 */
class ImportHttpServer(
    port: Int,
    private val upload: suspend (InputStream, Long) -> ImportResult,
) : NanoHTTPD(port) {
    private val uploadInFlight = AtomicBoolean(false)

    override fun serve(session: IHTTPSession): Response = when {
        session.method == Method.GET && session.uri == "/" -> form()
        session.method == Method.GET && session.uri == "/health" ->
            newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "ok")
        session.method == Method.POST && session.uri == "/upload" -> receiveUpload(session)
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain; charset=utf-8", "未找到")
    }

    private fun form(): Response = html(
        Response.Status.OK,
        """
        <!DOCTYPE html>
        <html lang="zh"><head><meta charset="utf-8"><title>Enki 词库导入</title></head>
        <body>
          <h1>导入词库 CSV</h1>
          <form action="/upload" method="post" enctype="multipart/form-data">
            <input type="file" name="file" accept=".csv,text/csv" required>
            <button type="submit">上传</button>
          </form>
        </body></html>
        """.trimIndent(),
    )

    /**
     * Rejects the request at the trust boundary, before [parseBody] can spool the body to a
     * temp file: chunked or missing/invalid Content-Length is refused outright, and a declared
     * length above [CsvImporter.MAX_UPLOAD_BYTES] plus multipart framing never reaches the
     * disk. The staged file is still size-checked by the importer itself.
     */
    private fun enforceUploadLength(session: IHTTPSession): Response? {
        if (session.headers.containsKey("transfer-encoding")) {
            return errorPage(Response.Status.BAD_REQUEST, "不支持分段传输，请直接上传完整文件")
        }
        val declared = session.headers["content-length"]
            ?: return errorPage(Response.Status.LENGTH_REQUIRED, "缺少 Content-Length，无法接收上传")
        val contentLength = declared.toLongOrNull()
            ?: return errorPage(Response.Status.BAD_REQUEST, "Content-Length 无效")
        if (contentLength > CsvImporter.MAX_UPLOAD_BYTES + MULTIPART_OVERHEAD_BYTES) {
            return errorPage(Response.Status.PAYLOAD_TOO_LARGE, "文件超过 20 MiB 上限")
        }
        return null
    }

    /** Parses multipart body into a NanoHTTPD temp file, then streams it into [upload]. */
    private fun receiveUpload(session: IHTTPSession): Response {
        enforceUploadLength(session)?.let { return it }
        val files = HashMap<String, String>()
        try {
            session.parseBody(files)
        } catch (e: ResponseException) {
            return errorPage(e.status, "上传内容无法解析")
        }
        val stagedPath = files["file"]
            ?: return errorPage(Response.Status.BAD_REQUEST, "未收到文件，请选择一个 CSV 文件再上传")
        val filename = session.parameters["file"]?.firstOrNull()
            ?: return errorPage(Response.Status.BAD_REQUEST, "未收到文件，请选择一个 CSV 文件再上传")
        if (!filename.endsWith(".csv", ignoreCase = true)) {
            return errorPage(Response.Status.BAD_REQUEST, "仅支持 .csv 文件")
        }
        if (!uploadInFlight.compareAndSet(false, true)) {
            return errorPage(Response.Status.SERVICE_UNAVAILABLE, "已有导入正在进行，请稍后再试")
        }
        try {
            val staged = File(stagedPath)
            val result = staged.inputStream().use { input ->
                runBlocking { upload(input, staged.length()) }
            }
            return when (result) {
                is ImportResult.Success -> summaryPage(result.summary)
                is ImportResult.Failure -> failurePage(result.errors)
            }
        } catch (e: Exception) {
            // SQLite/IO/IllegalState alike: static page, no exception text or paths leak.
            return errorPage(Response.Status.INTERNAL_ERROR, "导入服务出错，请重试")
        } finally {
            uploadInFlight.set(false)
        }
    }

    private fun summaryPage(summary: ImportSummary): Response = html(
        Response.Status.OK,
        """
        <!DOCTYPE html>
        <html lang="zh"><head><meta charset="utf-8"><title>导入完成</title></head>
        <body>
          <h1>导入完成</h1>
          <ul>
            <li>新增词条：${summary.added}</li>
            <li>更新词条：${summary.updated}</li>
            <li>未变化：${summary.unchanged}</li>
            <li>生成卡片：${summary.cardsCreated}</li>
          </ul>
          <p><a href="/">继续导入</a></p>
        </body></html>
        """.trimIndent(),
    )

    private fun failurePage(errors: List<CsvError>): Response = html(
        Response.Status.BAD_REQUEST,
        """
        <!DOCTYPE html>
        <html lang="zh"><head><meta charset="utf-8"><title>导入失败</title></head>
        <body>
          <h1>导入失败，未写入任何数据</h1>
          <ul>
            ${errors.joinToString("\n") { error ->
                val where = if (error.column == null) {
                    "第 ${error.row} 行"
                } else {
                    "第 ${error.row} 行 ${escape(error.column)} 列"
                }
                "<li>$where：${escape(error.message)}</li>"
            }}
          </ul>
          <p><a href="/">返回重试</a></p>
        </body></html>
        """.trimIndent(),
    )

    private fun errorPage(status: Response.Status, message: String): Response = html(
        status,
        """
        <!DOCTYPE html>
        <html lang="zh"><head><meta charset="utf-8"><title>上传失败</title></head>
        <body>
          <h1>上传失败</h1>
          <p>${escape(message)}</p>
          <p><a href="/">返回重试</a></p>
        </body></html>
        """.trimIndent(),
    )

    private fun html(status: Response.Status, body: String): Response =
        newFixedLengthResponse(status, "text/html; charset=utf-8", body)

    private fun escape(text: String): String = buildString(text.length) {
        for (char in text) {
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

    companion object {
        /** Multipart framing (boundaries, part headers) allowed above [CsvImporter.MAX_UPLOAD_BYTES]. */
        const val MULTIPART_OVERHEAD_BYTES: Long = 64L * 1024
    }
}
