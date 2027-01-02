package com.example.loisirs

import android.content.Context
import android.util.AtomicFile
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class Snapshot(val report: Report, val checkedAt: Long)

internal class FacilityStore(context: Context, baseClient: OkHttpClient) {
    private val dir = context.noBackupFilesDir
    private val legacy = context.cacheDir
    private val settings = context.getSharedPreferences("loisirs", Context.MODE_PRIVATE)
    private val city = CityClient(baseClient)

    var favorites: Set<String>
        get() = settings.getStringSet("favoris", emptySet()).orEmpty().toSet()
        set(value) { settings.edit().putStringSet("favoris", value).apply() }

    private fun file(sport: Sport) = AtomicFile(File(dir, sport.slug + ".html"))

    suspend fun cache(sport: Sport): Snapshot? = withContext(Dispatchers.IO) {
        try {
            val saved = file(sport).takeIf { it.baseFile.exists() }
                ?: AtomicFile(File(legacy, sport.slug + ".html"))
            val html = saved.openRead().bufferedReader().use { it.readText() }
            Snapshot(FacilityParser.parse(sport, html), saved.baseFile.lastModified())
        } catch (_: IOException) {
            null
        }
    }

    suspend fun refresh(sport: Sport): Snapshot {
        val html = city.get(sport.url)
        return withContext(Dispatchers.IO) {
            val report = FacilityParser.parse(sport, html)
            val snapshot = Snapshot(report, System.currentTimeMillis())
            // A failed fetch, an error page or a full disk must not erase the previous result.
            val saved = file(sport)
            try {
                val output = saved.startWrite()
                try {
                    output.write(html.toByteArray())
                    saved.finishWrite(output)
                } catch (e: IOException) {
                    saved.failWrite(output)
                }
            } catch (_: IOException) {
                // The fresh report is still usable without disk space.
            }
            snapshot
        }
    }
}

internal data class CityResponse(val text: String, val etag: String)

internal class CityClient(baseClient: OkHttpClient) {
    private val http = baseClient.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(15, TimeUnit.SECONDS).build()

    suspend fun get(url: String): String = checkNotNull(fetch(url, "")).text

    // A 304 is meaningful only if we sent a validator for that exact URL.
    suspend fun fetch(url: String, etag: String): CityResponse? {
        val request = Request.Builder().url(url)
            .apply { if (etag.isNotEmpty()) header("If-None-Match", etag) }
            .header("Accept-Language", "fr-CA,fr;q=0.9")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "StationnementBlainvilleAndroid/${BuildConfig.VERSION_NAME} (+https://github.com/imBigo/Stationnement-Blainville)")
            .build()
        return download(request)
    }

    private suspend fun download(request: Request): CityResponse? = suspendCancellableCoroutine { result ->
        val call = http.newCall(request)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                result.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val html = response.use {
                        if (it.request.url.host != "blainville.ca" ||
                            !it.request.url.isHttps || it.request.url != request.url
                        ) throw IOException("Page municipale indisponible")
                        if (it.code == 304 && request.header("If-None-Match") != null) return@use null
                        if (it.code != 200) throw IOException("Réponse municipale incomplète")
                        val body = it.body ?: throw IOException("Page vide")
                        val source = body.source()
                        if (source.request(2_000_001L)) throw IOException("Page trop volumineuse")
                        CityResponse(body.string(), it.header("ETag").orEmpty().takeIf { tag -> tag.length <= 200 }.orEmpty())
                    }
                    result.resume(html)
                } catch (e: IOException) {
                    result.resumeWithException(e)
                }
            }
        })
    }
}
