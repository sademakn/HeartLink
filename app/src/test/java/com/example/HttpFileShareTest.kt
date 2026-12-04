package com.example

import com.example.network.share.ByteRangeResult
import com.example.network.share.HttpRangeParser
import com.example.network.share.LanFileShareManager
import com.example.network.tv.TvCastServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class HttpFileShareTest {

    @Test
    fun httpRangeParserHandlesFullPartialSuffixAndInvalidRanges() {
        assertEquals(
            ByteRangeResult.FullContent(0L, 999L, 1000L),
            HttpRangeParser.parseRangeHeader(null, 1000L)
        )
        assertEquals(
            ByteRangeResult.PartialContent(0L, 99L, 1000L),
            HttpRangeParser.parseRangeHeader("bytes=0-99", 1000L)
        )
        assertEquals(
            ByteRangeResult.PartialContent(500L, 999L, 1000L),
            HttpRangeParser.parseRangeHeader("bytes=500-", 1000L)
        )
        assertEquals(
            ByteRangeResult.PartialContent(936L, 999L, 1000L),
            HttpRangeParser.parseRangeHeader("bytes=-64", 1000L)
        )
        assertEquals(
            ByteRangeResult.PartialContent(100L, 999L, 1000L),
            HttpRangeParser.parseRangeHeader("bytes=100-50000", 1000L)
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(1000L),
            HttpRangeParser.parseRangeHeader("bytes=1500-1600", 1000L)
        )
        assertEquals(
            ByteRangeResult.Unsatisfiable(1000L),
            HttpRangeParser.parseRangeHeader("bytes=500-200", 1000L)
        )
    }

    @Test
    fun tvCastServerHostsFilesPortalAndServesHttp206ByteRanges() {
        val tempFile = File.createTempFile("hearthlink_http_test", ".bin")
        val payload = ByteArray(4096) { idx -> (idx % 251).toByte() }
        tempFile.writeBytes(payload)

        val fileManager = LanFileShareManager()
        val hosted = fileManager.addLocalFile(tempFile, "application/octet-stream")!!
        val server = TvCastServer(fileShareManager = fileManager)

        try {
            server.start(callerName = "ServerPhone", port = 18080, lanIp = "127.0.0.1")
            val deadline = System.currentTimeMillis() + 8000L
            while (!server.isRunning.value && System.currentTimeMillis() < deadline) {
                Thread.sleep(50)
            }
            assertTrue("Expected TvCastServer to start", server.isRunning.value)

            val httpPort = server.activeHttpPort.value
            val token = server.securityManager.portalToken

            // 1. /files without token must return 401
            val unauthHub = URL("http://127.0.0.1:$httpPort/files").openConnection() as HttpURLConnection
            assertEquals(401, unauthHub.responseCode)
            unauthHub.disconnect()

            // 2. /files with token renders HTML containing the hosted filename
            val hubConn = URL("http://127.0.0.1:$httpPort/files?token=$token").openConnection() as HttpURLConnection
            assertEquals(200, hubConn.responseCode)
            val hubHtml = hubConn.inputStream.bufferedReader().use { it.readText() }
            assertTrue("Expected hosted filename in /files HTML", hubHtml.contains(tempFile.name))
            hubConn.disconnect()

            // 3. /share/{id}/{name} serves full 200 content + Accept-Ranges: bytes
            val fullUrl = "http://127.0.0.1:$httpPort${hosted.buildPath()}?token=$token"
            val fullConn = URL(fullUrl).openConnection() as HttpURLConnection
            assertEquals(200, fullConn.responseCode)
            assertEquals("bytes", fullConn.getHeaderField("Accept-Ranges"))
            val receivedFull = fullConn.inputStream.use { it.readBytes() }
            assertArrayEquals(payload, receivedFull)
            fullConn.disconnect()

            // 4. /share/{id}/{name} with Range: bytes=1024-2047 returns 206 Partial Content with exact slice
            val rangeConn = URL(fullUrl).openConnection() as HttpURLConnection
            rangeConn.setRequestProperty("Range", "bytes=1024-2047")
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 1024-2047/4096", rangeConn.getHeaderField("Content-Range"))
            val slice = rangeConn.inputStream.use { it.readBytes() }
            assertArrayEquals(payload.copyOfRange(1024, 2048), slice)
            rangeConn.disconnect()

            // 5. Out-of-bounds Range returns 416
            val invalidConn = URL(fullUrl).openConnection() as HttpURLConnection
            invalidConn.setRequestProperty("Range", "bytes=9999-10050")
            assertEquals(416, invalidConn.responseCode)
            invalidConn.disconnect()
        } finally {
            server.stop()
            tempFile.delete()
        }
    }
}
