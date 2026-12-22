package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface FetchHtmlResult {
    data class Success(
        val html: String,
        val httpCode: Int,
        val fetchedAtEpochMillis: Long,
    ) : FetchHtmlResult

    data class Failure(
        val userMessageFr: String,
        val technicalDetail: String,
        val cause: Throwable? = null,
    ) : FetchHtmlResult
}

interface MunicipalHtmlFetcher {
    suspend fun fetchOvernightParkingHtml(): FetchHtmlResult
}

class BlainvilleWebClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val targetUrl: String = URL_OVERNIGHT_PARKING,
) : MunicipalHtmlFetcher {

    override suspend fun fetchOvernightParkingHtml(): FetchHtmlResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", "StationnementBlainvilleAndroid/1.0 (+https://blainville.ca)")
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "fr-CA,fr;q=0.9,en;q=0.5")
            .header("Cache-Control", "no-cache")
            .get()
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    return@withContext FetchHtmlResult.Failure(
                        userMessageFr = "Le site municipal a retourné une erreur HTTP $code.",
                        technicalDetail = "HTTP $code ${response.message}",
                    )
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext FetchHtmlResult.Failure(
                        userMessageFr = "La réponse du site municipal est vide.",
                        technicalDetail = "Empty HTTP body (HTTP $code)",
                    )
                }
                FetchHtmlResult.Success(
                    html = body,
                    httpCode = code,
                    fetchedAtEpochMillis = System.currentTimeMillis(),
                )
            }
        } catch (e: IOException) {
            FetchHtmlResult.Failure(
                userMessageFr = "Impossible de joindre le site de la Ville. Vérifiez votre connexion Internet.",
                technicalDetail = "${e.javaClass.simpleName}: ${e.message}",
                cause = e,
            )
        } catch (e: Exception) {
            FetchHtmlResult.Failure(
                userMessageFr = "Erreur inattendue lors de la récupération des données municipales.",
                technicalDetail = "${e.javaClass.simpleName}: ${e.message}",
                cause = e,
            )
        }
    }

    companion object {
        const val URL_OVERNIGHT_PARKING =
            "https://blainville.ca/services/environnement-et-voirie/stationnement-nuit"
        const val URL_MUNICIPAL_REGULATIONS =
            "https://blainville.ca/services/environnement-et-voirie/stationnement"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
