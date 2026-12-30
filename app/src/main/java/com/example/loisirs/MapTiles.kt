package com.example.loisirs

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.*

internal data class Tile(val zoom: Int, val x: Int, val y: Int) {
    val url get() = "https://tile.openstreetmap.org/$zoom/$x/$y.png"
}

internal fun Camera.visibleTiles(width: Double, height: Double): List<Tile> {
    val z = zoom.roundToInt()
    val n = 1 shl z
    fun range(center: Double, length: Double): IntRange {
        val half = length / (2 * worldSize)
        return floor((center - half) * n).toInt() until ceil((center + half) * n).toInt()
    }
    return buildList {
        for (y in range(center.y, height)) for (x in range(center.x, width)) add(Tile(z, x, y))
    }
}

// Cache once per process. Respect the tile server's HTTP expiry and validators.
// No background download or prefetch. No cookies, API tokens or device location.
internal object MapTiles {
    private var client: OkHttpClient? = null
    private val permits = Semaphore(3)

    @Synchronized
    private fun client(context: Context): OkHttpClient = client ?: OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "osm"), 32L * 1024 * 1024))
        .followRedirects(false)
        .callTimeout(10, TimeUnit.SECONDS)
        .build().also { client = it }

    suspend fun fetch(context: Context, tile: Tile): ImageBitmap? = permits.withPermit {
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(tile.url)
                .header("User-Agent", "BlainvilleLoisirs/2.3.2 (+https://github.com/imBigo/Stationnement-Blainville)")
                .build()
            try {
                client(context).newCall(request).execute().use { response ->
                    val body = response.body ?: return@use null
                    if (!response.isSuccessful || body.contentType()?.subtype != "png" ||
                        body.source().request(1024L * 1024)) return@use null
                    val bytes = body.bytes()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            } catch (_: IOException) { null }
        }
    }
}
