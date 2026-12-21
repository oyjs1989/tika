package com.tika.app

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.util.Locale

/**
 * 极简 HTTP/1.1 测试服务，仅用于验证客户端的请求与响应处理。
 * 不依赖 Android 环境以外的第三方库，也不使用 Android 单测 classpath 中缺失的 com.sun.* API。
 */
internal class TinyHttpServer(
    private val handler: (requestLine: String, headers: Map<String, String>, body: String) -> Pair<Int, String>
) : AutoCloseable {
    private val serverSocket = ServerSocket(0)

    val port: Int get() = serverSocket.localPort

    private val worker = Thread {
        try {
            serverSocket.accept().use { client ->
                client.soTimeout = 5_000
                val input = client.getInputStream()
                val requestLine = readHttpLine(input) ?: return@use
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readHttpLine(input) ?: break
                    if (line.isEmpty()) break
                    val separator = line.indexOf(':')
                    if (separator > 0) {
                        headers[line.substring(0, separator).trim().lowercase(Locale.ROOT)] =
                            line.substring(separator + 1).trim()
                    }
                }
                val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
                val bodyBytes = ByteArray(contentLength)
                var offset = 0
                while (offset < contentLength) {
                    val read = input.read(bodyBytes, offset, contentLength - offset)
                    if (read < 0) break
                    offset += read
                }
                val body = String(bodyBytes, 0, offset, Charsets.UTF_8)

                val (status, responseText) = handler(requestLine, headers, body)
                val responseBytes = responseText.toByteArray(Charsets.UTF_8)
                val reason = if (status in 200..299) "OK" else "Error"
                val output = client.getOutputStream()
                output.write("HTTP/1.1 $status $reason\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Content-Type: application/json; charset=utf-8\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Content-Length: ${responseBytes.size}\r\n".toByteArray(Charsets.US_ASCII))
                output.write("Connection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.write(responseBytes)
                output.flush()
            }
        } catch (_: Exception) {
            // 测试关闭服务器时会中断 accept，这里忽略即可。
        }
    }.apply {
        isDaemon = true
        start()
    }

    override fun close() {
        runCatching { serverSocket.close() }
        worker.join(1_000)
    }

    private fun readHttpLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte == -1) {
                return if (buffer.size() == 0) null else buffer.toString(Charsets.UTF_8.name())
            }
            if (byte == '\n'.code) break
            if (byte != '\r'.code) buffer.write(byte)
        }
        return buffer.toString(Charsets.UTF_8.name())
    }
}
