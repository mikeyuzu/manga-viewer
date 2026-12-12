package com.example.mangaviewer

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

class MangaApp : Application(), SingletonImageLoader.Factory {

    val auth by lazy { DriveAuth(this) }

    /** Drive API と画像ダウンロードで共有する HTTP クライアント */
    private val http by lazy {
        OkHttpClient.Builder().addInterceptor(DriveAuthInterceptor(auth)).build()
    }

    val repository by lazy { DriveRepository(http) }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("pages").toOkioPath())
                    .maxSizeBytes(1024L * 1024 * 1024) // 1GB。超えた分は古い順に削除
                    .build()
            }
            .build()
}
