package com.example.movie.tvui

import android.content.Context
import android.net.Uri
import com.example.movie.data.cast.narrowDash
import com.example.movie.data.cast.narrowDashAudio
import com.example.movie.data.cast.narrowHls
import com.example.movie.data.cast.resolveUrl
import com.example.movie.data.cast.rewriteDash
import com.example.movie.data.cast.rewriteHls
import com.example.movie.data.cast.safeRelative
import com.example.movie.data.player.LIFT_USER_AGENT
import com.example.movie.data.player.WatchKind
import com.example.movie.data.player.WatchManifest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Плеер на этом телевизоре не открывает ни 127.0.0.1, ни собственный Wi‑Fi адрес.
 * Манифест и куски лежат файлами, плеер читает их через content://.
 */
internal object TvStreamStore {
    const val AUTHORITY = "com.example.movie.tv.stream"
    private const val CACHE_CAP = 400L * 1024 * 1024

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val locks = ConcurrentHashMap<String, Any>()
    private var session = ""
    private var referer: String? = null

    fun prepare(
        context: Context,
        pageUrl: String,
        manifest: WatchManifest,
        height: Int?,
        audioName: String?,
        audioIndex: Int,
    ): Uri? = runCatching {
        val folder = dir(context)
        folder.deleteRecursively()
        folder.mkdirs()
        session = token(java.util.UUID.randomUUID().toString())
        File(folder, "session").writeText(session)
        referer = pageUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }
        File(folder, "referer").writeText(referer.orEmpty())
        val remote = manifest.url
        val pickedHeight = height?.takeIf { it > 0 }
        val pickedName = audioName?.takeIf { it.isNotBlank() }
        val id = token("$remote|${pickedHeight ?: 0}|$audioIndex|${pickedName.orEmpty()}")
        File(folder, "$id.url").writeText(remote)
        val raw = bytes(context, remote).toString(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
        val hls = manifest.kind == WatchKind.Hls
        val body = if (hls) {
            val text = rewriteHls(
                narrowHls(raw, pickedHeight, pickedName, audioIndex, true),
                remote,
            ) { link(context, it) }
            if (text.endsWith("\n")) text else "$text\n"
        } else {
            val narrowed = narrowDashAudio(narrowDash(raw, pickedHeight), audioIndex, pickedName)
            val (xml, base) = rewriteDash(
                narrowed,
                remote,
                "content://$AUTHORITY/s/$session/b/$id/",
            ) { link(context, it) }
            File(folder, "$id.base").writeText(base)
            xml
        }
        File(folder, "$id.body").writeText(body)
        val ext = if (hls) "m3u8" else "mpd"
        Uri.parse("content://$AUTHORITY/s/$session/p/$id.$ext")
    }.getOrNull()

    fun open(context: Context, uri: Uri): File {
        val parts = uri.pathSegments
        if (parts.size < 4 || parts[0] != "s") throw FileNotFoundException(uri.toString())
        val current = readSession(context)
        if (current.isEmpty() || parts[1] != current) throw FileNotFoundException(uri.toString())
        return when (parts[2]) {
            "p" -> openToken(context, parts[3].substringBefore('.'))
            "b" -> {
                val rel = parts.drop(4).joinToString("/")
                openBase(context, parts[3], rel, uri.encodedQuery)
            }
            else -> throw FileNotFoundException(uri.toString())
        }
    }

    private fun openToken(context: Context, id: String): File {
        val folder = dir(context)
        val body = File(folder, "$id.body")
        if (body.isFile && body.length() > 0L) return body
        val remote = File(folder, "$id.url").takeIf { it.isFile }?.readText()?.trim().orEmpty()
        if (remote.isEmpty()) throw FileNotFoundException(id)
        val file = materialize(context, remote)
        if (!playlistFile(remote, file)) return file
        val text = file.readText(Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
        val rewritten = rewriteFetched(context, remote, id, text)
        body.writeText(rewritten)
        return body
    }

    private fun openBase(context: Context, id: String, rel: String, query: String?): File {
        if (rel.isBlank() || !safeRelative(rel)) throw FileNotFoundException(rel)
        val base = File(dir(context), "$id.base").takeIf { it.isFile }?.readText()?.trim().orEmpty()
        if (base.isEmpty()) throw FileNotFoundException(id)
        val resolved = resolveUrl(base, rel)
        val remote = if (query.isNullOrBlank()) resolved else {
            if ('?' in resolved) "$resolved&$query" else "$resolved?$query"
        }
        return materialize(context, remote)
    }

    private fun rewriteFetched(context: Context, remote: String, id: String, text: String): String {
        val dash = remote.substringBefore('?').lowercase().endsWith(".mpd") ||
            text.trimStart().startsWith("<MPD") || text.trimStart().startsWith("<?xml")
        return if (dash) {
            val (xml, base) = rewriteDash(
                text,
                remote,
                "content://$AUTHORITY/s/${readSession(context)}/b/$id/",
            ) { link(context, it) }
            File(dir(context), "$id.base").writeText(base)
            xml
        } else {
            val rewritten = rewriteHls(text, remote) { link(context, it) }
            if (rewritten.endsWith("\n")) rewritten else "$rewritten\n"
        }
    }

    private fun link(context: Context, remote: String): String {
        val id = token(remote)
        File(dir(context), "$id.url").writeText(remote)
        return "content://$AUTHORITY/s/${readSession(context)}/p/$id.${extOf(remote)}"
    }

    private fun materialize(context: Context, remote: String): File {
        val id = token(remote)
        val lock = locks.getOrPut(id) { Any() }
        synchronized(lock) {
            val folder = File(dir(context), "media").apply { mkdirs() }
            val file = File(folder, id)
            if (file.isFile && file.length() > 0L) {
                file.setLastModified(System.currentTimeMillis())
                return file
            }
            val part = File(folder, "$id.part")
            openResponse(context, remote).use { response ->
                if (!response.isSuccessful) throw IOException("http ${response.code}")
                val body = response.body ?: throw IOException("empty")
                body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            }
            if (part.length() == 0L) {
                part.delete()
                throw IOException("empty")
            }
            if (!part.renameTo(file)) {
                part.copyTo(file, overwrite = true)
                part.delete()
            }
            trim(folder, file)
            return file
        }
    }

    private fun trim(folder: File, keep: File) {
        val files = folder.listFiles()?.filter { it.isFile && it.extension != "part" } ?: return
        var total = files.sumOf { it.length() }
        if (total <= CACHE_CAP) return
        files.sortedBy { it.lastModified() }.forEach { file ->
            if (total <= CACHE_CAP) return
            if (file == keep) return@forEach
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private fun playlistFile(remote: String, file: File): Boolean {
        val path = remote.substringBefore('?').lowercase()
        if (path.endsWith(".m3u8") || path.endsWith(".m3u") || path.endsWith(".mpd")) return true
        val head = file.inputStream().use { input ->
            val buffer = ByteArray(64)
            val read = input.read(buffer)
            if (read <= 0) "" else buffer.copyOf(read).toString(Charsets.UTF_8)
        }.trimStart().removePrefix("\uFEFF")
        return head.startsWith("#EXTM3U") || head.startsWith("<MPD") || head.startsWith("<?xml")
    }

    private fun bytes(context: Context, url: String): ByteArray =
        openResponse(context, url).use { response ->
            if (!response.isSuccessful) throw IOException("http ${response.code}")
            response.body?.bytes() ?: throw IOException("empty")
        }

    private fun openResponse(context: Context, url: String): Response {
        val page = readReferer(context)
        val first = call(url, page)
        if (first.code != 401 && first.code != 403) return first
        val fallback = url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }
        if (fallback.isNullOrBlank() || fallback == page) return first
        first.close()
        return call(url, fallback)
    }

    private fun call(url: String, referer: String?): Response {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", LIFT_USER_AGENT)
            .header("Accept", "*/*")
            .apply { if (!referer.isNullOrBlank()) header("Referer", referer) }
            .build()
        return client.newCall(request).execute()
    }

    private fun readSession(context: Context): String {
        if (session.isNotEmpty()) return session
        session = File(dir(context), "session").takeIf { it.isFile }?.readText()?.trim().orEmpty()
        return session
    }

    private fun readReferer(context: Context): String? {
        if (!referer.isNullOrEmpty()) return referer
        referer = File(dir(context), "referer").takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        return referer
    }

    private fun dir(context: Context): File = File(context.applicationContext.filesDir, "tv-stream")

    private fun token(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return buildString(20) {
            digest.take(10).forEach { byte -> append("%02x".format(byte.toInt() and 0xff)) }
        }
    }

    private fun extOf(remote: String): String {
        val name = remote.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val ext = name.substringAfterLast('.', "")
        return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext.lowercase() else "bin"
    }
}
