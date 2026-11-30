package com.example.movie

import android.app.Application
import android.os.Build
import coil.Coil
import coil.ImageLoader
import com.example.movie.data.download.MediaCache
import com.example.movie.data.download.resumePendingDownloads
import com.example.movie.di.AppContainer
import com.example.movie.domain.model.normalizedImageParallel
import com.example.movie.presentation.alerts.ReleaseWatchReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.io.File
import kotlin.math.max

class MovieApplication : Application() {
    lateinit var container: AppContainer
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (relayProcess()) return
        MediaCache.install(this)
        container = AppContainer(this)
        resumePendingDownloads(this)
        ReleaseWatchReceiver.schedule(this)
        val imageDispatcher = Dispatcher()
        fun applyParallel(count: Int) {
            val parallel = count.normalizedImageParallel()
            imageDispatcher.maxRequests = max(64, parallel)
            imageDispatcher.maxRequestsPerHost = parallel
        }
        applyParallel(container.userSettings.settings.value.imageParallel)
        scope.launch {
            container.userSettings.settings.collect { settings ->
                applyParallel(settings.imageParallel)
            }
        }
        val imageClient = OkHttpClient.Builder()
            .dispatcher(imageDispatcher)
            .build()
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient(imageClient)
                .crossfade(350)
                .build(),
        )
    }

    private fun relayProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= 28) {
            getProcessName()
        } else {
            runCatching {
                File("/proc/self/cmdline").readBytes().toString(Charsets.ISO_8859_1)
                    .substringBefore('\u0000')
                    .trim()
            }.getOrDefault("")
        }
        return name.endsWith(":relay")
    }
}
