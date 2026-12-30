package com.example.loisirs

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.BuildConfig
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

    fun parentAt(level: Int) = Tile(level, x shr (zoom - level), y shr (zoom - level))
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

// Paint a previous zoom under missing tiles. When zooming out, more detailed
// children fill the part already viewed. Exact tiles always have the last word.
internal fun tileLayers(wanted: List<Tile>, available: Set<Tile>): List<Tile> {
    if (wanted.isEmpty() || available.containsAll(wanted)) return wanted
    val level = wanted.first().zoom
    val missing = wanted.filterNotTo(mutableSetOf()) { it in available }
    val parents = mutableSetOf<Tile>()
    for (tile in missing) {
        for (z in level - 1 downTo 10) {
            val parent = tile.parentAt(z)
            if (parent in available) {
                parents.add(parent)
                break
            }
        }
    }
    val children = available.filter { it.zoom > level && it.parentAt(level) in missing }
    return parents.sortedBy { it.zoom } + children.sortedBy { it.zoom } + wanted.filter { it in available }
}

// A small working set of decoded 256px tiles (about 16 MiB). Never request
// extra tiles for the fallback. The HTTP cache persists across map sessions.
internal class TileBuffer(private val capacity: Int = 64) {
    val images = mutableStateMapOf<Tile, ImageBitmap>()
    private val recent = LinkedHashSet<Tile>()

    fun touch(visible: List<Tile>) {
        for (tile in visible) if (recent.remove(tile)) recent.add(tile)
    }

    fun put(tile: Tile, image: ImageBitmap, visible: List<Tile>) {
        recent.remove(tile)
        recent.add(tile)
        images[tile] = image
        while (recent.size > capacity) {
            val oldest = recent.firstOrNull { it !in visible } ?: break
            recent.remove(oldest)
            images.remove(oldest)
        }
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
                .header("User-Agent", "StationnementBlainvilleAndroid/${BuildConfig.VERSION_NAME} (+https://github.com/imBigo/Stationnement-Blainville)")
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
