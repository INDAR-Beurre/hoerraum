package de.hoerraum

import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.SingletonImageLoader
import coil3.PlatformContext
import coil3.ImageLoader
import android.app.Application

class HoerraumApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        Words.from(this)
    }

    /** Covers come through the same careful client as everything else, with or without a window. */
    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context).components {
        add(OkHttpNetworkFetcherFactory(callFactory = { podcastClient }))
    }.build()
}
