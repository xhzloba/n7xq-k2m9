package com.example.movie.tvui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.ResultReceiver
import com.example.movie.R
import com.example.movie.data.cast.CastProxy
import com.example.movie.data.cast.externalStreamUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.concurrent.Executors

/** Локальный поток в отдельном процессе: активность гаснет, когда плеер выходит вперёд. */
class TvRelayService : Service() {
    private val jobs = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tv-relay").apply { isDaemon = false }
    }
    private var lock: PowerManager.WakeLock? = null
    private var proxy: CastProxy? = null
    private var proxyHost: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { getString(R.string.tv_watch_relay) }
        val note = notification(title)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTE_ID, note)
        }
        if (lock == null) {
            val pm = getSystemService(PowerManager::class.java)
            lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lumen:tv-play").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        }
        if (intent?.action == ACTION_STOP) {
            jobs.execute {
                proxy?.stop()
                proxy = null
                proxyHost = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val remote = intent?.getStringExtra(EXTRA_URL).orEmpty()
        val receiver = intent.receiver()
        if (remote.isBlank() || receiver == null) return START_NOT_STICKY
        val page = intent?.getStringExtra(EXTRA_PAGE).orEmpty()
        val kind = intent?.getStringExtra(EXTRA_KIND).orEmpty()
        val height = intent?.getIntExtra(EXTRA_HEIGHT, 0) ?: 0
        val audioIndex = intent?.getIntExtra(EXTRA_AUDIO, 0) ?: 0
        val audioName = intent?.getStringExtra(EXTRA_AUDIO_NAME)
        jobs.execute {
            val url = runCatching {
                prepare(page, remote, kind, height, audioIndex, audioName, title)
            }.getOrNull()
            val bundle = Bundle().apply { if (url != null) putString(EXTRA_STREAM, url) }
            runCatching { receiver.send(if (url == null) 1 else 0, bundle) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        jobs.shutdownNow()
        proxy?.stop()
        proxy = null
        proxyHost = null
        lock?.let { if (it.isHeld) it.release() }
        lock = null
        super.onDestroy()
    }

    private fun prepare(
        page: String,
        remote: String,
        kind: String,
        height: Int,
        audioIndex: Int,
        audioName: String?,
        title: String,
    ): String {
        val host = "127.0.0.1"
        val pickedHeight = height.takeIf { it > 0 }
        val audio = audioName?.takeIf { it.isNotBlank() }
        fun boot(): CastProxy {
            val current = if (proxy != null && proxyHost == host) {
                proxy!!
            } else {
                proxy?.stop()
                CastProxy(applicationContext, host).also {
                    it.start()
                    proxy = it
                    proxyHost = host
                }
            }
            current.referer = page.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}/" }
            current.title = title
            current.kind = kind
            current.exclusiveAudio = true
            current.qualityHeight = pickedHeight
            current.audioName = audio
            current.audioIndex = audioIndex.coerceAtLeast(0)
            current.playlistUrl = remote
            current.preload(remote)
            return current
        }
        var current = boot()
        var url = externalStreamUrl(current.localFor(remote), pickedHeight, current.audioIndex)
        if (!playlistUp(url)) {
            proxy?.stop()
            proxy = null
            proxyHost = null
            current = boot()
            url = externalStreamUrl(current.localFor(remote), pickedHeight, current.audioIndex)
        }
        return url
    }

    private fun playlistUp(url: String): Boolean {
        val connection = (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 4_000
            readTimeout = 12_000
        }
        return try {
            val code = connection.responseCode
            val head = connection.inputStream.bufferedReader().use { it.readText() }.trimStart().removePrefix("\uFEFF")
            code in 200..299 && (head.startsWith("#EXTM3U") || head.startsWith("<MPD") || head.startsWith("<?xml"))
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }

    private fun notification(title: String): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.tv_watch_relay), NotificationManager.IMPORTANCE_LOW),
            )
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(getString(R.string.tv_watch_relay))
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.example.movie.tv.RELAY_STOP"
        const val EXTRA_TITLE = "title"
        const val EXTRA_PAGE = "page"
        const val EXTRA_URL = "url"
        const val EXTRA_KIND = "kind"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_AUDIO_NAME = "audio_name"
        const val EXTRA_REPLY = "reply"
        const val EXTRA_STREAM = "stream"
        private const val CHANNEL = "lumen_tv_play"
        private const val NOTE_ID = 47
    }
}

private fun Intent?.receiver(): ResultReceiver? {
    if (this == null) return null
    return if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(TvRelayService.EXTRA_REPLY, ResultReceiver::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(TvRelayService.EXTRA_REPLY)
    }
}
