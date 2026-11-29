package com.ahmed.mangareader

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.ahmed.mangareader.di.AppContainer

class MangaReaderApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppContainer.instance = container
    }

    /** Coil shares the backend's OkHttp client — same cookie jar, so images
     *  behind a source's shield load after a WebView verification too. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.http.okHttp })) }
            .crossfade(true)
            .build()
}
