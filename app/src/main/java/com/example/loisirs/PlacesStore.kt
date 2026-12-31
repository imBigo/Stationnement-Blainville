package com.example.loisirs

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class Directory(val places: List<Place>, val checked: Long = 0)

internal class PlacesStore(private val context: Context, client: OkHttpClient) {
    private val city = CityClient(client)
    private val settings = context.getSharedPreferences("lieux", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(context.cacheDir, "lieux.json"))

    var favorites: Set<String>
        get() = settings.getStringSet("favoris", emptySet()).orEmpty().toSet()
        set(value) { settings.edit().putStringSet("favoris", value).apply() }

    private fun write(target: AtomicFile, text: String) {
        try {
            val out = target.startWrite()
            try {
                out.write(text.toByteArray())
                target.finishWrite(out)
            } catch (_: IOException) {
                target.failWrite(out)
            }
        } catch (_: IOException) {
            // A full cache must not hide the fresh directory.
        }
    }

    suspend fun local(): Directory = withContext(Dispatchers.IO) {
        try {
            Directory(PlacesParser.parse(file.readFully().decodeToString()), file.baseFile.lastModified())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val data = context.assets.open("lieux.json").bufferedReader().use { it.readText() }
            Directory(PlacesParser.parse(data))
        }
    }

    suspend fun refresh(): Directory = withContext(Dispatchers.IO) {
        val data = city.get(PlacesParser.URL)
        val places = PlacesParser.parse(data)
        // Never replace a complete directory with a truncated response or a changed schema.
        if (places.size < 50 || places.none { 1 in it.tags } || places.none { 2 in it.tags })
            throw IOException("Catalogue incomplet")
        write(file, data)
        Directory(places, System.currentTimeMillis())
    }

    private fun detail(site: CityPoint) = AtomicFile(File(context.cacheDir, "lieu-${site.id}.json"))

    suspend fun cachedInfo(site: CityPoint): PlaceInfo? = withContext(Dispatchers.IO) {
        try {
            val item = JSONObject(detail(site).readFully().decodeToString())
            if (item.getString("slug") == site.slug) PlaceInfo(item.getString("address"),
                item.getString("hours"), item.getString("phone")) else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    suspend fun info(site: CityPoint): PlaceInfo = withContext(Dispatchers.IO) {
        val info = PlacesParser.info(city.get(site.url), site)
        write(detail(site), JSONObject().put("slug", site.slug).put("address", info.address)
            .put("hours", info.hours).put("phone", info.phone).toString())
        info
    }
}
