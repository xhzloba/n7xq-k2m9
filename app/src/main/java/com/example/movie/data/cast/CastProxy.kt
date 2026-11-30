package com.example.movie.data.cast

import android.content.Context
import android.os.Process
import com.example.movie.data.player.LIFT_USER_AGENT
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class CastProxy(
    context: Context,
    private val host: String,
) {
    private val app = context.applicationContext
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.MINUTES)
        .writeTimeout(2, TimeUnit.MINUTES)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val byRemote = ConcurrentHashMap<String, String>()
    private val byToken = ConcurrentHashMap<String, String>()
    private val dashBases = ConcurrentHashMap<String, String>()
    private val assets = ConcurrentHashMap<String, ByteArray>()
    private val ready = ConcurrentHashMap<String, ByteArray>()
    private val workers = Executors.newFixedThreadPool(16) { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND)
            runnable.run()
        }, "cast-worker").apply {
            isDaemon = true
            setUncaughtExceptionHandler { _, _ -> }
        }
    }
    private val closed = AtomicBoolean(false)
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null

    @Volatile var referer: String? = null
    @Volatile var title: String = ""
    @Volatile var playlistUrl: String = ""
    @Volatile var kind: String = ""
    @Volatile var qualityHeight: Int? = null
    @Volatile var audioIndex: Int = 0
    @Volatile var audioName: String? = null
    @Volatile var exclusiveAudio: Boolean = false

    val origin: String
        get() {
            val port = server?.localPort ?: 0
            return "http://$host:$port"
        }

    fun start() {
        if (server != null) return
        val socket = bind()
        server = socket
        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND)
            accept(socket)
        }, "cast-accept")
        acceptThread = thread
        thread.start()
    }

    fun stop() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { server?.close() }
        workers.shutdownNow()
        runCatching { acceptThread?.join(500) }
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    fun preload(remote: String) {
        val token = proxyNameToken(localFor(remote).substringAfterLast('/'))
        if (token.isBlank() || ready.containsKey(playlistCacheKey(token))) return
        runCatching { storePlaylist(remote, token) }
    }

    fun localFor(remote: String): String {
        byRemote[remote]?.let { return it }
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val url = "$origin/p/$token.${extensionOf(remote)}"
        val raced = byRemote.putIfAbsent(remote, url)
        if (raced != null) return raced
        byToken[token] = remote
        return url
    }

    private fun accept(socket: ServerSocket) {
        while (!closed.get()) {
            val clientSocket = try {
                socket.accept()
            } catch (_: Exception) {
                break
            }
            if (closed.get()) {
                runCatching { clientSocket.close() }
                break
            }
            try {
                workers.execute {
                    try {
                        serve(clientSocket)
                    } catch (_: Exception) {
                        runCatching {
                            writeBytes(clientSocket.getOutputStream(), 502, "text/plain", "upstream".toByteArray())
                        }
                    } finally {
                        runCatching { clientSocket.close() }
                    }
                }
            } catch (_: Exception) {
                runCatching { clientSocket.close() }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.tcpNoDelay = true
        socket.keepAlive = true
        socket.sendBufferSize = 512 * 1024
        socket.soTimeout = 60_000
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        val head = readHead(input)
        if (head.isEmpty()) return
        val request = head[0].split(' ')
        if (request.size < 2) return
        val method = request[0].uppercase()
        val target = requestTarget(request[1])
        val headers = head.drop(1).associate { line ->
            val name = line.substringBefore(':').trim().lowercase()
            val value = line.substringAfter(':', "").trim()
            name to value
        }
        if (method == "OPTIONS") {
            writeHead(output, 204, "No Content", "text/plain", 0, null)
            return
        }
        if (method != "GET" && method != "HEAD") {
            writeBytes(output, 405, "text/plain", "method".toByteArray())
            return
        }
        socket.soTimeout = 0
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "")
        when {
            path == "/" || path == "/index.html" -> writeAsset(output, method, "index.html", "text/html; charset=utf-8")
            path == "/hls.min.js" -> writeAsset(output, method, "hls.min.js", "text/javascript")
            path == "/dash.all.min.js" -> writeAsset(output, method, "dash.all.min.js", "text/javascript")
            path == "/now.json" -> {
                val json = "{" +
                    "\"title\":${jsonString(title)}," +
                    "\"url\":${jsonString(playlistUrl)}," +
                    "\"kind\":${jsonString(kind)}" +
                    "}"
                writeBytes(output, 200, "application/json; charset=utf-8", json.toByteArray(), method == "HEAD")
            }
            path.startsWith("/p/") -> proxyToken(output, method, path.removePrefix("/p/"), headers["range"])
            path.startsWith("/b/") -> proxyBase(output, method, path.removePrefix("/b/"), query, headers["range"])
            else -> writeBytes(output, 404, "text/plain", "missing".toByteArray())
        }
    }

    private fun playlistCacheKey(token: String): String =
        "$token|${qualityHeight ?: 0}|$audioIndex|${audioName.orEmpty()}|$exclusiveAudio"

    private fun storePlaylist(remote: String, token: String): ByteArray? {
        open(remote, null).use { response ->
            val type = response.header("Content-Type").orEmpty()
            val settled = response.request.url.toString()
            val playlist = playlistKind(remote, type) ?: playlistKind(settled, type)
            if (playlist == null || !response.isSuccessful) return null
            val text = response.body?.string().orEmpty().removePrefix("\uFEFF").trimStart()
            val bytes = if (playlist == "dash") {
                val (xml, base) = rewriteDash(
                    narrowDashAudio(narrowDash(text, qualityHeight), audioIndex, audioName),
                    settled,
                    "$origin/b/$token/",
                    ::localFor,
                )
                dashBases[token] = base
                xml.toByteArray()
            } else {
                rewriteHls(
                    narrowHls(text, qualityHeight, audioName, audioIndex, exclusiveAudio),
                    settled,
                    ::localFor,
                ).let { if (it.endsWith("\n")) it else "$it\n" }.toByteArray()
            }
            ready[playlistCacheKey(token)] = bytes
            return bytes
        }
    }

    private fun proxyToken(output: OutputStream, method: String, name: String, range: String?) {
        val remote = byToken[proxyNameToken(name)]
        if (remote == null) {
            writeBytes(output, 404, "text/plain", "missing".toByteArray())
            return
        }
        val token = proxyNameToken(name)
        val playlistRequest = playlistKind(remote, "") != null
        if (playlistRequest) {
            val bytes = ready[playlistCacheKey(token)]
                ?: runCatching { storePlaylist(remote, token) }.getOrNull()
            if (bytes != null) {
                val mime = if (playlistKind(remote, "") == "dash") {
                    "application/dash+xml"
                } else {
                    "application/vnd.apple.mpegurl"
                }
                writeBytes(output, 200, mime, bytes, method == "HEAD", range)
                return
            }
        }
        open(remote, if (playlistRequest) null else range).use { response ->
            val type = response.header("Content-Type").orEmpty()
            val settled = response.request.url.toString()
            val playlist = playlistKind(remote, type) ?: playlistKind(settled, type)
            if (playlist != null && response.isSuccessful) {
                val text = response.body?.string().orEmpty().removePrefix("\uFEFF").trimStart()
                val bytes = if (playlist == "dash") {
                    val (xml, base) = rewriteDash(
                        narrowDashAudio(narrowDash(text, qualityHeight), audioIndex, audioName),
                        settled,
                        "$origin/b/$token/",
                        ::localFor,
                    )
                    dashBases[token] = base
                    xml.toByteArray()
                } else {
                    rewriteHls(
                        narrowHls(text, qualityHeight, audioName, audioIndex, exclusiveAudio),
                        settled,
                        ::localFor,
                    ).let { if (it.endsWith("\n")) it else "$it\n" }.toByteArray()
                }
                val mime = if (playlist == "dash") "application/dash+xml" else "application/vnd.apple.mpegurl"
                writeBytes(output, 200, mime, bytes, method == "HEAD", range)
            } else {
                pipe(output, method, response)
            }
        }
    }

    private fun proxyBase(output: OutputStream, method: String, rest: String, query: String, range: String?) {
        val token = rest.substringBefore('/')
        val rel = rest.substringAfter('/', "")
        val base = dashBases[token]
        if (base == null || !safeRelative(rel)) {
            writeBytes(output, 404, "text/plain", "missing".toByteArray())
            return
        }
        val resolved = base.toHttpUrlOrNull()?.resolve(rel)
        val remoteBase = base.toHttpUrlOrNull()
        if (resolved == null || remoteBase == null || resolved.host != remoteBase.host) {
            writeBytes(output, 400, "text/plain", "bad".toByteArray())
            return
        }
        val remote = if (query.isBlank()) resolved.toString() else resolved.newBuilder().query(query).build().toString()
        open(remote, range).use { response -> pipe(output, method, response) }
    }

    private fun pipe(output: OutputStream, method: String, response: okhttp3.Response) {
        val body = response.body
        val length = body?.contentLength() ?: 0L
        val type = mediaType(response.request.url.toString(), response.header("Content-Type"))
        val reasonText = response.message.ifBlank { reason(response.code) }
        writeHead(output, response.code, reasonText, type, length, response.header("Content-Range"))
        if (method == "HEAD" || body == null) return
        body.byteStream().use { input ->
            if (length >= 0) input.copyTo(output) else writeChunked(input, output)
        }
        output.flush()
    }

    private fun open(url: String, range: String?): okhttp3.Response =
        try {
            openOnce(url, range)
        } catch (_: java.io.IOException) {
            openOnce(url, range)
        }

    private fun openOnce(url: String, range: String?): okhttp3.Response {
        val first = call(url, referer, range)
        if (first.code != 403 && first.code != 401) return first
        val fallback = url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }
        if (fallback.isNullOrBlank() || fallback == referer) return first
        first.close()
        return call(url, fallback, range)
    }

    private fun call(url: String, referer: String?, range: String?): okhttp3.Response {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", LIFT_USER_AGENT)
            .header("Accept", "*/*")
            .apply {
                if (!referer.isNullOrBlank()) header("Referer", referer)
                if (!range.isNullOrBlank()) header("Range", range)
            }
            .build()
        return client.newCall(request).execute()
    }

    private fun writeAsset(output: OutputStream, method: String, name: String, type: String) {
        val bytes = assets.getOrPut(name) {
            app.assets.open("cast/$name").use { it.readBytes() }
        }
        writeBytes(output, 200, type, bytes, method == "HEAD")
    }

    private fun readHead(input: InputStream): List<String> {
        val lines = ArrayList<String>(16)
        val buffer = ByteArrayOutputStream()
        while (lines.size < 48) {
            val byte = input.read()
            if (byte < 0) break
            if (byte == '\n'.code) {
                val line = buffer.toString(Charsets.ISO_8859_1).trimEnd('\r')
                buffer.reset()
                if (line.isEmpty()) break
                lines += line
            } else {
                buffer.write(byte)
            }
        }
        return lines
    }
}

private fun bind(): ServerSocket =
    runCatching { listen(8765) }.getOrNull() ?: listen(0)

private fun listen(port: Int): ServerSocket =
    ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0)), port), 128)
    }

internal fun proxyNameToken(name: String): String =
    name.substringBefore('/').substringBefore('.')

internal fun externalStreamUrl(local: String, height: Int?, audioIndex: Int): String {
    val bare = local.substringBefore('?')
    val slash = bare.lastIndexOf('/')
    val dot = bare.lastIndexOf('.')
    val stem = if (dot > slash) bare.substring(0, dot) else bare
    val ext = if (dot > slash) bare.substring(dot + 1) else "bin"
    return "$stem/q${height ?: 0}-a$audioIndex.$ext"
}

private fun requestTarget(raw: String): String {
    if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) return raw
    val url = raw.toHttpUrlOrNull() ?: return raw
    val query = url.query
    return if (query.isNullOrEmpty()) url.encodedPath else "${url.encodedPath}?$query"
}

private fun playlistKind(remote: String, contentType: String): String? {
    val path = remote.substringBefore('?').lowercase()
    val type = contentType.lowercase()
    return when {
        path.endsWith(".m3u8") || path.endsWith(".m3u") || "mpegurl" in type -> "hls"
        path.endsWith(".mpd") || "dash+xml" in type -> "dash"
        else -> null
    }
}

private fun extensionOf(remote: String): String {
    val name = remote.substringBefore('?').substringBefore('#').substringAfterLast('/')
    val ext = name.substringAfterLast('.', "")
    return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext.lowercase() else "bin"
}

private fun mediaType(remote: String, upstream: String?): String {
    val path = remote.substringBefore('?').lowercase()
    return when {
        path.endsWith(".m3u8") || path.endsWith(".m3u") -> "application/vnd.apple.mpegurl"
        path.endsWith(".mpd") -> "application/dash+xml"
        path.endsWith(".ts") -> "video/mp2t"
        path.endsWith(".mp4") || path.endsWith(".m4s") || path.endsWith(".cmfv") || path.endsWith(".cmfa") -> "video/mp4"
        path.endsWith(".vtt") -> "text/vtt"
        path.endsWith(".aac") -> "audio/aac"
        path.endsWith(".mp3") -> "audio/mpeg"
        !upstream.isNullOrBlank() && "text/html" !in upstream.lowercase() -> upstream.substringBefore(';')
        else -> "application/octet-stream"
    }
}

private fun reason(code: Int): String = when (code) {
    200 -> "OK"
    206 -> "Partial Content"
    403 -> "Forbidden"
    404 -> "Not Found"
    else -> "OK"
}

private fun writeBytes(
    output: OutputStream,
    code: Int,
    type: String,
    bytes: ByteArray,
    head: Boolean = false,
    range: String? = null,
) {
    val partial = if (head || range.isNullOrBlank()) null else byteRange(bytes, range)
    if (partial == null) {
        writeHead(output, code, reason(code), type, bytes.size.toLong(), null)
        if (!head) output.write(bytes)
    } else {
        writeHead(output, 206, "Partial Content", type, partial.bytes.size.toLong(), partial.header)
        output.write(partial.bytes)
    }
    output.flush()
}

internal class ByteRange(val bytes: ByteArray, val header: String)

internal fun byteRange(bytes: ByteArray, header: String): ByteRange? {
    if (!header.contains("bytes=", ignoreCase = true)) return null
    val spec = header.substringAfter("bytes=", "").substringBefore(',').trim()
    if (spec.isEmpty() || ',' in header.substringAfter("bytes=", "")) return null
    val size = bytes.size
    if (size == 0) return null
    val startText = spec.substringBefore('-', "")
    val endText = spec.substringAfter('-', "")
    val start = if (startText.isEmpty()) {
        val tail = endText.toIntOrNull() ?: return null
        if (tail <= 0) return null
        (size - tail).coerceAtLeast(0)
    } else {
        startText.toIntOrNull() ?: return null
    }
    if (start < 0 || start >= size) return null
    val end = if (startText.isEmpty()) {
        size - 1
    } else if (endText.isBlank()) {
        size - 1
    } else {
        endText.toIntOrNull()?.coerceAtMost(size - 1) ?: return null
    }
    if (end < start) return null
    return ByteRange(bytes.copyOfRange(start, end + 1), "bytes $start-$end/$size")
}

private fun writeHead(output: OutputStream, code: Int, reason: String, type: String, length: Long, range: String?) {
    val head = buildString {
        append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        append("Content-Type: ").append(type).append("\r\n")
        append("Access-Control-Allow-Origin: *\r\n")
        append("Accept-Ranges: bytes\r\n")
        append("Cache-Control: no-store\r\n")
        if (!range.isNullOrBlank()) append("Content-Range: ").append(range).append("\r\n")
        if (length >= 0) append("Content-Length: ").append(length).append("\r\n")
        else append("Transfer-Encoding: chunked\r\n")
        append("Connection: close\r\n\r\n")
    }
    output.write(head.toByteArray(Charsets.ISO_8859_1))
}

private fun writeChunked(input: InputStream, output: OutputStream) {
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read == 0) continue
        output.write(read.toString(16).toByteArray(Charsets.US_ASCII))
        output.write("\r\n".toByteArray(Charsets.US_ASCII))
        output.write(buffer, 0, read)
        output.write("\r\n".toByteArray(Charsets.US_ASCII))
    }
    output.write("0\r\n\r\n".toByteArray(Charsets.US_ASCII))
}

private fun jsonString(value: String): String = buildString(value.length + 2) {
    append('"')
    value.forEach { char ->
        when (char) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(char)
        }
    }
    append('"')
}
