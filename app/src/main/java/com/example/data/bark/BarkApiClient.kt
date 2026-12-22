package com.example.data.bark

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

interface BarkPushClient {
    suspend fun sendPush(request: BarkPushRequest): BarkApiResult
}

/**
 * HTTPS JSON client for the official Bark push API (https://api.day.app/push).
 * Reuses the application's shared OkHttpClient, strictly enforces HTTPS transport,
 * and distinguishes definite pre-acceptance failures from uncertain HTTP timeouts.
 */
class BarkApiClient(
    private val okHttpClient: OkHttpClient,
    private val endpointUrl: String = OFFICIAL_BARK_ENDPOINT,
) : BarkPushClient {

    init {
        require(endpointUrl.startsWith("https://", ignoreCase = true)) {
            "L'API Bark doit obligatoirement utiliser HTTPS."
        }
    }

    override suspend fun sendPush(request: BarkPushRequest): BarkApiResult = withContext(Dispatchers.IO) {
        val cleanKey = request.deviceKey.trim()
        if (!BarkRecipientRepository.isValidBarkDeviceKey(cleanKey)) {
            return@withContext BarkApiResult.PermanentFailure(
                userMessageFr = "Clé d'appareil Bark invalide.",
                technicalDetail = "Invalid Bark device key format",
            )
        }

        val payloadJson = buildPayloadJson(request.copy(deviceKey = cleanKey))
        val httpRequest = Request.Builder()
            .url(endpointUrl)
            .header("User-Agent", "StationnementBlainvilleAndroid/1.0")
            .header("Accept", "application/json")
            .post(payloadJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            okHttpClient.newCall(httpRequest).execute().use { response ->
                val httpCode = response.code
                val rawBody = response.body?.string().orEmpty()
                val parsedBody = runCatching { JSONObject(rawBody) }.getOrNull()
                val apiCode = parsedBody?.optInt("code", httpCode) ?: httpCode
                val serverMessage = sanitize(
                    parsedBody?.optString("message")?.ifBlank { response.message } ?: response.message,
                    cleanKey,
                )

                when {
                    httpCode in 200..299 && apiCode in 200..299 -> {
                        BarkApiResult.Accepted(
                            httpCode = httpCode,
                            serverMessage = serverMessage.ifBlank { "success" },
                            acceptedAtEpochMillis = System.currentTimeMillis(),
                        )
                    }

                    httpCode == 504 -> {
                        BarkApiResult.UncertainTimeout(
                            userMessageFr = "Délai dépassé côté serveur Bark (HTTP 504). La notification a peut-être été traitée ; aucun renvoi automatique.",
                            technicalDetail = "HTTP 504 Gateway Timeout : $serverMessage",
                        )
                    }

                    httpCode == 429 || httpCode >= 500 || apiCode >= 500 -> {
                        BarkApiResult.TemporaryFailure(
                            userMessageFr = "Serveur Bark temporairement indisponible (HTTP $httpCode). Nouvel essai prévu.",
                            technicalDetail = "HTTP $httpCode / API $apiCode : $serverMessage",
                        )
                    }

                    else -> {
                        val friendlyMsg = if (httpCode == 400 || httpCode == 404 || apiCode == 400 || apiCode == 404) {
                            "Requête refusée par Bark (clé d'appareil invalide ou introuvable, code $apiCode)."
                        } else {
                            "Erreur Bark (HTTP $httpCode / code $apiCode)."
                        }
                        BarkApiResult.PermanentFailure(
                            userMessageFr = friendlyMsg,
                            technicalDetail = "HTTP $httpCode / API $apiCode : $serverMessage",
                        )
                    }
                }
            }
        } catch (e: SocketTimeoutException) {
            val detail = sanitize("${e.javaClass.simpleName}: ${e.message}", cleanKey)
            val msgLower = e.message.orEmpty().lowercase()
            if (msgLower.contains("connect timed out") || msgLower.contains("failed to connect")) {
                BarkApiResult.TemporaryFailure(
                    userMessageFr = "Connexion impossible vers l'API Bark. Nouvel essai automatique prévu.",
                    technicalDetail = detail,
                )
            } else {
                BarkApiResult.UncertainTimeout(
                    userMessageFr = "Délai d'attente expiré : la requête a peut-être atteint Bark. Aucun renvoi automatique pour éviter un doublon.",
                    technicalDetail = detail,
                )
            }
        } catch (e: InterruptedIOException) {
            BarkApiResult.UncertainTimeout(
                userMessageFr = "Requête interrompue après envoi potentiel vers Bark. Résultat incertain ; aucun renvoi automatique.",
                technicalDetail = sanitize("${e.javaClass.simpleName}: ${e.message}", cleanKey),
            )
        } catch (e: EOFException) {
            BarkApiResult.UncertainTimeout(
                userMessageFr = "Réponse incomplète de Bark après envoi potentiel. Résultat incertain ; aucun renvoi automatique.",
                technicalDetail = sanitize("${e.javaClass.simpleName}: ${e.message}", cleanKey),
            )
        } catch (e: IOException) {
            BarkApiResult.TemporaryFailure(
                userMessageFr = "Erreur réseau temporaire vers l'API Bark. Nouvel essai automatique prévu.",
                technicalDetail = sanitize("${e.javaClass.simpleName}: ${e.message}", cleanKey),
            )
        } catch (e: Exception) {
            BarkApiResult.PermanentFailure(
                userMessageFr = "Erreur inattendue lors de l'envoi vers Bark.",
                technicalDetail = sanitize("${e.javaClass.simpleName}: ${e.message}", cleanKey),
            )
        }
    }

    companion object {
        const val OFFICIAL_BARK_ENDPOINT = "https://api.day.app/push"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildPayloadJson(request: BarkPushRequest): JSONObject = JSONObject().apply {
            put("device_key", request.deviceKey)
            put("title", request.title)
            put("body", request.body)
            put("group", request.group)
            put("sound", request.sound)
            put("url", request.url)
        }

        fun sanitize(text: String?, sensitiveKey: String): String {
            if (text.isNullOrBlank()) return ""
            if (sensitiveKey.isBlank()) return text
            return text.replace(sensitiveKey, "[REDACTED]")
        }
    }
}
