package com.enki.app.importing

import com.enki.app.data.ImportSummary
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ImportHttpServerTest {
    private lateinit var server: ImportHttpServer
    private var port: Int = -1

    @After fun tearDown() {
        if (::server.isInitialized) server.stop()
    }

    private fun startServer(upload: suspend (InputStream, Long) -> ImportResult) {
        server = ImportHttpServer(0, upload)
        server.start()
        port = server.listeningPort
    }

    @Test fun getServesHtmlUploadForm() {
        startServer { _, _ -> ImportResult.Success(ImportSummary(0, 0, 0, 0)) }

        val reply = request("GET", "/")

        assertThat(reply.status).isEqualTo(200)
        assertThat(reply.contentType).contains("text/html")
        assertThat(reply.contentType).contains("charset=utf-8")
        assertThat(reply.body).contains("""action="/upload"""")
        assertThat(reply.body).contains("""enctype="multipart/form-data"""")
        assertThat(reply.body).contains("""name="file"""")
        assertThat(reply.body).contains("""accept=".csv,text/csv"""")
    }

    @Test fun getHealthReturnsOk() {
        startServer { _, _ -> ImportResult.Success(ImportSummary(0, 0, 0, 0)) }

        val reply = request("GET", "/health")

        assertThat(reply.status).isEqualTo(200)
        assertThat(reply.body).isEqualTo("ok")
    }

    @Test fun unknownPathAndWrongMethodReturn404() {
        startServer { _, _ -> ImportResult.Success(ImportSummary(0, 0, 0, 0)) }

        assertThat(request("GET", "/unknown").status).isEqualTo(404)
        assertThat(request("GET", "/upload").status).isEqualTo(404)
        assertThat(request("POST", "/").status).isEqualTo(404)
        assertThat(request("DELETE", "/health").status).isEqualTo(404)
    }
    @Test fun postUploadStreamsFileToImporterAndRendersSummary() {
        val csv = "SIDE_1,SIDE_2,PART_OF_SPEECH\nhello,你好,interj.\n".toByteArray()
        val invoked = AtomicInteger()
        var received: ByteArray? = null
        var declaredLength = -1L

        startServer { input, length ->
            invoked.incrementAndGet()
            declaredLength = length
            received = input.readBytes()
            ImportResult.Success(ImportSummary(added = 2, updated = 1, unchanged = 3, cardsCreated = 4))
        }

        val reply = postCsv("words.csv", csv)

        assertThat(invoked.get()).isEqualTo(1)
        assertThat(received).isEqualTo(csv)
        assertThat(declaredLength).isEqualTo(csv.size.toLong())
        assertThat(reply.status).isEqualTo(200)
        assertThat(reply.contentType).contains("text/html")
        assertThat(reply.body).contains("导入完成")
        assertThat(reply.body).contains("新增")
        assertThat(reply.body).contains("2")
        assertThat(reply.body).contains("更新")
        assertThat(reply.body).contains("1")
        assertThat(reply.body).contains("未变化")
        assertThat(reply.body).contains("3")
        assertThat(reply.body).contains("卡片")
        assertThat(reply.body).contains("4")
    }

    @Test fun postUploadWithoutFilePartIsRejected() {
        val invoked = AtomicInteger()
        startServer { _, _ ->
            invoked.incrementAndGet()
            ImportResult.Success(ImportSummary(0, 0, 0, 0))
        }

        val plainField = request(
            "POST", "/upload",
            body = multipart(Part("comment", filename = null, content = "hi".toByteArray())),
            contentType = multipartContentType(),
        )
        val emptyBody = request("POST", "/upload")

        assertThat(plainField.status).isEqualTo(400)
        assertThat(emptyBody.status).isEqualTo(400)
        assertThat(invoked.get()).isEqualTo(0)
        assertThat(plainField.body).contains("文件")
        assertThat(plainField.body).doesNotContain("NanoHTTPD") // never leak temp-file paths
    }

    @Test fun postUploadRejectsNonCsvExtension() {
        val invoked = AtomicInteger()
        startServer { _, _ ->
            invoked.incrementAndGet()
            ImportResult.Success(ImportSummary(0, 0, 0, 0))
        }

        val reply = postCsv("words.txt", "x".toByteArray())

        assertThat(reply.status).isEqualTo(400)
        assertThat(invoked.get()).isEqualTo(0)
        assertThat(reply.body).contains(".csv")
    }

    @Test fun postUploadHtmlEscapesFailureRows() {
        startServer { _, _ ->
            ImportResult.Failure(
                listOf(CsvError(row = 3, column = "SIDE_1", message = "必填列为空 <script>alert('x')</script>")),
            )
        }

        val reply = postCsv("words.csv", "x".toByteArray())

        assertThat(reply.status).isEqualTo(400)
        assertThat(reply.body).contains("第 3 行")
        assertThat(reply.body).contains("&lt;script&gt;")
        assertThat(reply.body).doesNotContain("<script>")
    }

    @Test fun importerExceptionReturnsStatic500PageAndReleasesUploadLock() {
        var calls = 0
        startServer { _, _ ->
            if (calls++ == 0) {
                throw IllegalStateException("boom /tmp/secret.sqlite")
            }
            ImportResult.Success(ImportSummary(1, 0, 0, 2))
        }

        val failed = postCsv("words.csv", "x".toByteArray())

        assertThat(failed.status).isEqualTo(500)
        assertThat(failed.body).contains("导入服务出错")
        assertThat(failed.body).doesNotContain("boom")
        assertThat(failed.body).doesNotContain("/tmp/")
        assertThat(failed.body).doesNotContain("sqlite")

        val retry = postCsv("words.csv", "x".toByteArray()) // guard must be released
        assertThat(retry.status).isEqualTo(200)
        assertThat(retry.body).contains("导入完成")
    }

    @Test fun secondConcurrentUploadIsRejectedWhileFirstIsInFlight() {
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        startServer { _, _ ->
            firstEntered.countDown()
            releaseFirst.await(5, TimeUnit.SECONDS)
            ImportResult.Success(ImportSummary(1, 0, 0, 2))
        }

        var firstStatus = -1
        val first = thread {
            firstStatus = postCsv("a.csv", "a".toByteArray()).status
        }
        assertThat(firstEntered.await(5, TimeUnit.SECONDS)).isTrue()

        val second = postCsv("b.csv", "b".toByteArray())

        assertThat(second.status).isEqualTo(503)
        releaseFirst.countDown()
        first.join(5000)
        assertThat(firstStatus).isEqualTo(200)
    }

    @Test fun stopRefusesFurtherConnections() {
        startServer { _, _ -> ImportResult.Success(ImportSummary(0, 0, 0, 0)) }
        assertThat(request("GET", "/health").status).isEqualTo(200)

        server.stop()

        val refused = try {
            request("GET", "/health")
            false
        } catch (e: IOException) {
            true
        }
        assertThat(refused).isTrue()
    }

    // ---- tiny HTTP + multipart helpers (no client library in the dependency set) ----

    private class Reply(val status: Int, val contentType: String?, val body: String)

    private fun request(method: String, path: String, body: ByteArray? = null, contentType: String? = null): Reply {
        val conn = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        contentType?.let { conn.setRequestProperty("Content-Type", it) }
        body?.let {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(it.size)
            conn.outputStream.use { out -> out.write(it) }
        }
        val status = conn.responseCode
        val text = (if (status < 400) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        val type = conn.getHeaderField("Content-Type")
        conn.disconnect()
        return Reply(status, type, text)
    }

    private data class Part(val name: String, val filename: String?, val content: ByteArray)

    private fun multipart(vararg parts: Part): ByteArray {
        val out = ByteArrayOutputStream()
        fun write(text: String) {
            out.write(text.toByteArray(Charsets.UTF_8))
        }
        for (part in parts) {
            write("--$BOUNDARY\r\n")
            write(
                if (part.filename == null) {
                    "Content-Disposition: form-data; name=\"${part.name}\"\r\n\r\n"
                } else {
                    "Content-Disposition: form-data; name=\"${part.name}\"; filename=\"${part.filename}\"\r\n" +
                        "Content-Type: text/csv\r\n\r\n"
                },
            )
            out.write(part.content)
            write("\r\n")
        }
        write("--$BOUNDARY--\r\n")
        return out.toByteArray()
    }

    private fun postCsv(filename: String, content: ByteArray): Reply =
        request(
            "POST", "/upload",
            body = csvUpload(filename, content),
            contentType = multipartContentType(),
        )

    private fun csvUpload(filename: String, content: ByteArray) =
        multipart(Part("file", filename, content))

    private fun multipartContentType() = "multipart/form-data; boundary=$BOUNDARY"

    private companion object {
        const val BOUNDARY = "enki-test-boundary-7f3d"
    }
}
