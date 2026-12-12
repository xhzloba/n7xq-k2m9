package com.example.movie.tvui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.movie.R
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.swig.settings_pack

internal object TvTorrentPlay {
    private const val CHANNEL = "tv-torrent"
    private const val NOTICE = 41
    val status = MutableStateFlow("")

    suspend fun open(context: Context, magnet: String): String? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        ContextCompat.startForegroundService(app, Intent(app, TvTorrentService::class.java))
        TvTorrentEngine.play(app, magnet)
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        TvTorrentEngine.stop()
        app.startService(Intent(app, TvTorrentService::class.java).setAction(TvTorrentService.STOP))
    }

    fun show(service: Service) {
        val manager = service.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, service.getString(R.string.tv_torrent_playing), NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val notice = NotificationCompat.Builder(service, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(service.getString(R.string.app_name))
            .setContentText(service.getString(R.string.tv_torrent_playing))
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            service,
            NOTICE,
            notice,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }
}

private object TvTorrentEngine {
    private val gate = Any()
    private var session: SessionManager? = null
    private var server: TorrentHttp? = null
    private var current: StreamFile? = null

    fun play(context: Context, magnet: String): String? {
        if (!magnet.startsWith("magnet:")) return null
        return try {
            synchronized(gate) {
                stopLocked()
                val save = File(context.cacheDir, "torrent-play").apply { mkdirs() }
            val sm = SessionManager()
            val hash = magnetHash(magnet) ?: return@synchronized fail()
            val proxy = socksProxy()
            android.util.Log.i("TvTorrent", "proxy=$proxy")
            TvTorrentPlay.status.value = if (proxy != null) "Поднимаем сеть через прокси…" else "Поднимаем сеть…"
            sm.start(SessionParams(sessionPack(proxy)))
            TvTorrentPlay.status.value = "Ищем пиры…"
            sm.download(magnetWithTrackers(magnet), save, TorrentFlags.SEQUENTIAL_DOWNLOAD)
            session = sm
            val handle = waitHandle(sm, hash) ?: return@synchronized fail()
            val video = pickVideo(handle) ?: return@synchronized fail()
            arm(handle, video)
            TvTorrentPlay.status.value = "Открываем плеер…"
            val http = TorrentHttp(handle, video)
                http.start()
                server = http
                current = video
                http.url()
            }
        } catch (error: Throwable) {
            android.util.Log.e("TvTorrent", "play failed", error)
            synchronized(gate) { stopLocked() }
            null
        }
    }

    fun stop() {
        synchronized(gate) { stopLocked() }
    }

    fun boost(start: Long, end: Long) {
        val video = current ?: return
        val handle = video.handle
        val first = pieceAt(video, start)
        val last = pieceAt(video, end).coerceAtMost(video.lastPiece)
        synchronized(gate) {
            val window = (first..(first + 24).coerceAtMost(video.lastPiece))
            for (piece in window) handle.piecePriority(piece, Priority.TOP_PRIORITY)
            handle.setSequentialRange(first, window.last)
            if (last > window.last) handle.piecePriority(last, Priority.TOP_PRIORITY)
        }
    }

    fun ready(start: Long, end: Long): Boolean {
        val video = current ?: return false
        val first = pieceAt(video, start)
        val last = pieceAt(video, end).coerceAtMost(video.lastPiece)
        synchronized(gate) {
            for (piece in first..last) {
                if (!video.handle.havePiece(piece)) return false
            }
        }
        return true
    }

    private fun pieceAt(video: StreamFile, offset: Long): Int {
        val absolute = video.offset + offset.coerceAtLeast(0L)
        return (absolute / video.pieceLength).toInt().coerceIn(video.firstPiece, video.lastPiece)
    }

    private fun arm(handle: TorrentHandle, video: StreamFile) {
        val count = handle.torrentFile()?.files()?.numFiles() ?: return
        val priorities = Priority.array(Priority.IGNORE, count)
        priorities[video.index] = Priority.TOP_PRIORITY
        handle.prioritizeFiles(priorities)
        handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        val head = (video.firstPiece..(video.firstPiece + 6).coerceAtMost(video.lastPiece))
        val tail = ((video.lastPiece - 3).coerceAtLeast(video.firstPiece)..video.lastPiece)
        for (piece in head + tail) handle.piecePriority(piece, Priority.TOP_PRIORITY)
        handle.setSequentialRange(video.firstPiece, head.last)
    }

    private var trackersSent = false

    private fun waitHandle(sm: SessionManager, hash: Sha1Hash): TorrentHandle? {
        val deadline = System.currentTimeMillis() + 40_000L
        while (System.currentTimeMillis() < deadline) {
            val handle = sm.find(hash)
            if (handle != null) {
                if (!trackersSent) {
                    trackersSent = true
                    addTrackers(handle)
                }
                val peers = runCatching { handle.status() }.getOrNull()
                val seeds = peers?.numSeeds() ?: 0
                val others = peers?.numPeers() ?: 0
                TvTorrentPlay.status.value = "Сиды $seeds · пиры $others"
                val files = handle.torrentFile()?.files()
                if (files != null && files.numFiles() > 0) return handle
            }
            Thread.sleep(400)
        }
        TvTorrentPlay.status.value = "Пиры не ответили"
        return null
    }

    private fun sessionPack(proxyHost: String?): SettingsPack {
        val pack = SettingsPack().listenInterfaces("0.0.0.0:6881")
        pack.setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
        pack.setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
        pack.setBoolean(settings_pack.bool_types.prefer_udp_trackers.swigValue(), false)
        pack.setBoolean(settings_pack.bool_types.enable_dht.swigValue(), true)
        if (proxyHost != null) {
            pack.setInteger(
                settings_pack.int_types.proxy_type.swigValue(),
                settings_pack.proxy_type_t.socks5.swigValue(),
            )
            pack.setString(settings_pack.string_types.proxy_hostname.swigValue(), proxyHost)
            pack.setInteger(settings_pack.int_types.proxy_port.swigValue(), 10808)
            pack.setBoolean(settings_pack.bool_types.proxy_peer_connections.swigValue(), true)
            pack.setBoolean(settings_pack.bool_types.proxy_tracker_connections.swigValue(), true)
            pack.setBoolean(settings_pack.bool_types.proxy_hostnames.swigValue(), true)
        }
        return pack
    }

    private fun socksProxy(): String? {
        for (host in listOf("10.0.2.2", "127.0.0.1")) {
            if (socksHandshake(host)) return host
        }
        return null
    }

    private fun socksHandshake(host: String): Boolean = runCatching {
        java.net.Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, 10808), 800)
            socket.soTimeout = 800
            val out = socket.getOutputStream()
            val input = socket.getInputStream()
            out.write(byteArrayOf(5, 1, 0))
            out.flush()
            val reply = ByteArray(2)
            if (input.read(reply) != 2) return false
            reply[0] == 5.toByte() && reply[1] == 0.toByte()
        }
    }.getOrDefault(false)

    private fun magnetWithTrackers(magnet: String): String {
        val extra = TRACKERS.joinToString("") { "&tr=" + java.net.URLEncoder.encode(it, Charsets.UTF_8.name()) }
        return magnet + extra
    }

    private fun addTrackers(handle: TorrentHandle) {
        TRACKERS.forEach { url ->
            runCatching { handle.addTracker(AnnounceEntry(url)) }
        }
        runCatching { handle.forceReannounce() }
    }

    private fun magnetHash(magnet: String): Sha1Hash? {
        val ec = org.libtorrent4j.swig.error_code()
        val params = org.libtorrent4j.swig.libtorrent.parse_magnet_uri(magnet, ec)
        if (ec.value() != 0) return null
        return Sha1Hash(params.info_hashes.get_best())
    }

    private fun pickVideo(handle: TorrentHandle): StreamFile? {
        val info = handle.torrentFile() ?: return null
        val files = info.files()
        var index = -1
        var size = 0L
        for (file in 0 until files.numFiles()) {
            if (files.padFileAt(file)) continue
            val name = files.fileName(file).lowercase(Locale.US)
            if (name.contains("sample")) continue
            val ext = name.substringAfterLast('.', "")
            if (ext !in VIDEO) continue
            val length = files.fileSize(file)
            if (length > size) {
                index = file
                size = length
            }
        }
        if (index < 0 || size <= 0L) return null
        val path = File(handle.savePath(), files.filePath(index))
        return StreamFile(
            handle = handle,
            index = index,
            path = path,
            size = size,
            offset = files.fileOffset(index),
            pieceLength = files.pieceLength().coerceAtLeast(1),
            firstPiece = files.pieceIndexAtFile(index),
            lastPiece = files.lastPieceIndexAtFile(index),
        )
    }

    private fun fail(): String? {
        stopLocked()
        return null
    }

    private fun stopLocked() {
        server?.close()
        server = null
        current = null
        trackersSent = false
        val sm = session
        session = null
        if (sm != null) {
            runCatching { sm.stop() }
        }
    }

    private val VIDEO = setOf("mkv", "mp4", "m4v", "avi", "webm", "mov", "ts", "m2ts")
    private val TRACKERS = listOf(
        "http://tracker.opentrackr.org:1337/announce",
        "https://tracker.opentrackr.org:443/announce",
        "http://open.tracker.cl:1337/announce",
        "udp://tracker.opentrackr.org:1337/announce",
    )
}

private class StreamFile(
    val handle: TorrentHandle,
    val index: Int,
    val path: File,
    val size: Long,
    val offset: Long,
    val pieceLength: Int,
    val firstPiece: Int,
    val lastPiece: Int,
) {
    val head: IntRange = firstPiece..firstPiece
}

private class TorrentHttp(
    private val handle: TorrentHandle,
    private val video: StreamFile,
) {
    private val open = AtomicBoolean(true)
    private val socket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private var thread: Thread? = null

    fun url(): String = "http://127.0.0.1:${socket.localPort}/video"

    fun start() {
        thread = thread(name = "torrent-http", isDaemon = true) {
            while (open.get()) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                thread(name = "torrent-http-client", isDaemon = true) {
                    try {
                        serve(client)
                    } catch (_: IOException) {
                    } finally {
                        runCatching { client.close() }
                    }
                }
            }
        }
    }

    fun close() {
        open.set(false)
        runCatching { socket.close() }
    }

    private fun serve(client: Socket) {
        client.soTimeout = 20_000
        val input = client.getInputStream().bufferedReader()
        val header = StringBuilder()
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            header.append(line).append('\n')
        }
        val text = header.toString()
        if (!text.startsWith("GET ") && !text.startsWith("HEAD ")) return
        val headOnly = text.startsWith("HEAD ")
        val range = text.lineSequence().firstOrNull { it.startsWith("Range:", ignoreCase = true) }
        val total = video.size
        var start = 0L
        var end = (total - 1).coerceAtLeast(0L)
        val partial = range?.substringAfter("bytes=", "")?.substringBefore(",")?.let { spec ->
            val from = spec.substringBefore('-').toLongOrNull()
            val to = spec.substringAfter('-', "").toLongOrNull()
            if (from != null) {
                start = from.coerceIn(0L, end)
                if (to != null) end = to.coerceIn(start, end)
                true
            } else {
                false
            }
        } ?: false
        if (end - start > 2L * 1024 * 1024) end = start + 2L * 1024 * 1024 - 1
        end = end.coerceAtMost(total - 1)
        val length = (end - start + 1).coerceAtLeast(0L)
        val mime = when (video.path.extension.lowercase(Locale.US)) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "avi" -> "video/avi"
            else -> "video/x-matroska"
        }
        val status = if (partial) "206 Partial Content" else "200 OK"
        val extra = if (partial) "Content-Range: bytes $start-$end/$total\r\n" else ""
        val response = buildString {
            append("HTTP/1.1 ").append(status).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            append(extra)
            append("Content-Length: ").append(length).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = client.getOutputStream()
        out.write(response.toByteArray(Charsets.ISO_8859_1))
        if (headOnly || length == 0L) {
            out.flush()
            return
        }
        TvTorrentEngine.boost(start, end)
        if (!TvTorrentEngine.ready(start, end) && !waitReady(start, end)) return
        if (!video.path.isFile) return
        RandomAccessFile(video.path, "r").use { file ->
            file.seek(start)
            var left = length
            val buffer = ByteArray(64 * 1024)
            while (left > 0) {
                val n = file.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (n <= 0) break
                out.write(buffer, 0, n)
                left -= n
            }
        }
        out.flush()
    }

    private fun waitReady(start: Long, end: Long): Boolean {
        val deadline = System.currentTimeMillis() + 30_000L
        while (System.currentTimeMillis() < deadline) {
            TvTorrentEngine.boost(start, end)
            if (TvTorrentEngine.ready(start, end)) return true
            Thread.sleep(200)
        }
        return false
    }
}

internal class TvTorrentService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            TvTorrentEngine.stop()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        TvTorrentPlay.show(this)
        return START_STICKY
    }

    companion object {
        const val STOP = "com.example.movie.tv.TORRENT_STOP"
    }
}
