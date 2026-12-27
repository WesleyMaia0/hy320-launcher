package com.hy320.launcher.remote

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Servidor HTTP pequeno, só para a rede de casa. Mantém a conexão aberta entre comandos
 * (keep-alive), então cada toque no site chega ao projetor em poucos milissegundos.
 */
class HttpServer(private val port: Int, private val handler: (Request) -> Response) {

    class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
        val remote: String,
    )

    class Response(
        val status: Int,
        val type: String,
        val body: ByteArray,
        val cache: Boolean = false,
    ) {
        companion object {
            fun json(status: Int, json: String) = Response(status, "application/json; charset=utf-8", json.toByteArray())
        }
    }

    private val pool = Executors.newFixedThreadPool(6)
    private var server: ServerSocket? = null
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        Thread({
            try {
                ServerSocket(port).use { socket ->
                    server = socket
                    while (running) {
                        val client = socket.accept()
                        pool.execute { serve(client) }
                    }
                }
            } catch (e: Exception) {
                // Porta ocupada ou servidor parado: o serviço tenta de novo depois.
            } finally {
                running = false
            }
        }, "hy320-http").start()
    }

    fun stop() {
        running = false
        try {
            server?.close()
        } catch (e: Exception) {
        }
    }

    val isRunning get() = running

    private fun serve(socket: Socket) {
        socket.use {
            try {
                it.tcpNoDelay = true
                it.soTimeout = 20_000
                val input = BufferedInputStream(it.getInputStream())
                val output = it.getOutputStream()
                var served = 0
                while (served < 200) {
                    val request = read(input, it.inetAddress.hostAddress ?: "") ?: return
                    val response = try {
                        handler(request)
                    } catch (e: Exception) {
                        Response.json(500, "{\"ok\":false,\"message\":\"Erro: ${e.javaClass.simpleName}\"}")
                    }
                    val keepAlive = !request.headers["connection"].equals("close", ignoreCase = true)
                    val head = buildString {
                        append("HTTP/1.1 ${response.status} ${reason(response.status)}\r\n")
                        append("Content-Type: ${response.type}\r\n")
                        append("Content-Length: ${response.body.size}\r\n")
                        append(if (response.cache) "Cache-Control: max-age=3600\r\n" else "Cache-Control: no-store\r\n")
                        append("Connection: ${if (keepAlive) "keep-alive" else "close"}\r\n\r\n")
                    }
                    output.write(head.toByteArray())
                    if (request.method != "HEAD") output.write(response.body)
                    output.flush()
                    served++
                    if (!keepAlive) return
                }
            } catch (e: SocketException) {
            } catch (e: java.net.SocketTimeoutException) {
            } catch (e: Exception) {
            }
        }
    }

    private fun read(input: InputStream, remote: String): Request? {
        val first = line(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val l = line(input) ?: return null
            if (l.isEmpty()) break
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 64 * 1024) ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        val target = parts[1]
        val q = target.indexOf('?')
        val path = if (q >= 0) target.substring(0, q) else target
        val query = if (q >= 0) parseQuery(target.substring(q + 1)) else emptyMap()
        return Request(parts[0].uppercase(), path, query, headers, String(body, Charsets.UTF_8), remote)
    }

    private fun line(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            if (out.size() > 8192) return null
        }
        return out.toString("UTF-8")
    }

    private fun parseQuery(raw: String): Map<String, String> = raw.split('&').mapNotNull {
        val i = it.indexOf('=')
        if (i <= 0) null else URLDecoder.decode(it.substring(0, i), "UTF-8") to URLDecoder.decode(it.substring(i + 1), "UTF-8")
    }.toMap()

    private fun reason(code: Int) = when (code) {
        200 -> "OK"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        429 -> "Too Many Requests"
        else -> "Error"
    }
}
