package io.github.oondraa.opensosactv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.oondraa.opensosactv.api.Http
import io.github.oondraa.opensosactv.data.Repo

class OsctvApp : Application(), SingletonImageLoader.Factory {
    lateinit var repo: Repo
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        repo = Repo(this)
    }

    /** Obrázky: sdílený OkHttp, cache v paměti i na disku (slabé krabičky nemají stahovat znovu). */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.client })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("img")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(180)
        .build()

    companion object {
        lateinit var instance: OsctvApp
            private set
    }
}
