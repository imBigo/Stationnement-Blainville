package com.example.loisirs

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class LayerPart(val url: String, val tag: String, val rows: String)

internal data class LayerSnapshot(
    val parts: Map<Int, LayerPart>,
    val checked: Long,
    val data: CityLayers = CityLayers.parse(parts.values.asSequence().flatMap { it.rows.lineSequence() }),
) {
    fun matches(sources: List<LayerSource>) = sources.size == parts.size && sources.all { source ->
        val part = parts[source.id]
        part != null && part.url == source.url && (source.district == null ||
            part.rows.substringAfter('\t').substringBefore('\t') == source.district)
    }
}

// Accessed only inside the repository's IO lock. Keep validators and verified geometry in one atomic file.
internal class LayerStore(context: Context, client: OkHttpClient) {
    private val assets = context.assets
    private val file = AtomicFile(File(context.noBackupFilesDir, "carte-v1.json"))
    private val city = CityClient(client)

    fun local(): LayerSnapshot {
        try {
            val json = JSONObject(file.readFully().decodeToString())
            val parts = LayerSource.ids.associateWith { id ->
                val item = json.getJSONArray(id.toString())
                LayerPart(item.getString(0), item.getString(1), item.getString(2))
            }
            return LayerSnapshot(parts, json.getLong("checked"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            val manifest = assets.open("carte-sources.json").bufferedReader().use { JSONObject(it.readText()) }
            val rows = assets.open("carte.txt").bufferedReader().useLines { lines ->
                lines.groupBy { it.substringBefore('\t').toInt() }
            }
            val parts = LayerSource.ids.associateWith { id ->
                val source = manifest.getJSONArray(id.toString())
                LayerPart(source.getString(0), source.getString(1), rows.getValue(id).joinToString("\n"))
            }
            return LayerSnapshot(parts, 0)
        }
    }

    suspend fun refresh(previous: LayerSnapshot, sources: List<LayerSource>, now: Long): LayerSnapshot {
        require(sources.map { it.id } == LayerSource.ids)
        val slots = Semaphore(3)
        val parts = coroutineScope {
            sources.map { source ->
                async {
                    slots.withPermit {
                        val old = previous.parts.getValue(source.id)
                        val tag = if (old.url == source.url) old.tag else ""
                        val response = city.fetch(source.url, tag)
                        val part = when {
                            response != null -> LayerPart(source.url, response.etag, MunicipalKml.rows(source, response.text))
                            // A district can be renamed in the directory while retaining the same boundaries.
                            source.district != null -> old.copy(rows = old.rows.split('\t').toMutableList().apply {
                                this[1] = source.district
                            }.joinToString("\t"))
                            else -> old
                        }
                        source.id to part
                    }
                }
            }.awaitAll().toMap()
        }
        require(parts.values.sumOf { it.rows.length } <= 600_000)
        val fresh = if (parts.all { (id, part) -> part.rows == previous.parts.getValue(id).rows })
            previous.copy(parts = parts, checked = now) else LayerSnapshot(parts, now)
        val json = JSONObject().put("checked", now)
        for ((id, part) in parts) {
            json.put(id.toString(), JSONArray().put(part.url).put(part.tag).put(part.rows))
        }
        val out = file.startWrite()
        try {
            out.write(json.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        return fresh
    }
}
