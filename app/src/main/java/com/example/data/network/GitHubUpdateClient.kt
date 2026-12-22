package com.example.data.network

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val notesPreview: String,
    val fullReleaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val apkAssetName: String?,
    val publishedAtIso: String?,
    val remoteVersionCode: Int?,
    val isUpdateAvailable: Boolean,
    val checkedAtEpochMillis: Long = System.currentTimeMillis(),
)

sealed interface GitHubUpdateCheckResult {
    data class Success(val release: GitHubReleaseInfo) : GitHubUpdateCheckResult
    data class Error(val messageFr: String) : GitHubUpdateCheckResult
}

interface AppUpdateChecker {
    suspend fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): GitHubUpdateCheckResult
}

/**
 * Checks GitHub Releases over HTTPS using the shared OkHttpClient and returns verified
 * https://github.com links so updates can be downloaded via Android's browser & standard
 * package installer without requiring REQUEST_INSTALL_PACKAGES.
 */
class GitHubUpdateClient(
    private val okHttpClient: OkHttpClient,
    private val apiBaseUrl: String = GITHUB_API_BASE,
) : AppUpdateChecker {

    init {
        require(apiBaseUrl.startsWith("https://", ignoreCase = true)) {
            "L'API GitHub doit obligatoirement utiliser HTTPS."
        }
    }

    override suspend fun checkLatestRelease(
        rawRepoInput: String,
        currentVersionName: String,
        currentVersionCode: Int,
    ): GitHubUpdateCheckResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepoInput)
            ?: return@withContext GitHubUpdateCheckResult.Error(
                "Source de mise à jour invalide. Utilisez le format « propriétaire/dépôt ».",
            )

        if (isPlaceholderRepoSlug(repoSlug)) {
            return@withContext GitHubUpdateCheckResult.Error(
                "Le dépôt configuré est un exemple invalide. Restaurez la source officielle.",
            )
        }

        val request = Request.Builder()
            .url("${apiBaseUrl.trimEnd('/')}/repos/$repoSlug/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "StationnementBlainvilleAndroid/$currentVersionName")
            .get()
            .build()

        try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body?.string().orEmpty()

                if (code == 404) {
                    return@withContext GitHubUpdateCheckResult.Error(
                        "Aucune version stable publiée n'a été trouvée pour « $repoSlug ».",
                    )
                }
                if (code == 403 || code == 429) {
                    return@withContext GitHubUpdateCheckResult.Error(
                        "Limite de requêtes GitHub temporairement atteinte. Réessayez plus tard.",
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext GitHubUpdateCheckResult.Error(
                        "Impossible de vérifier les mises à jour pour le moment (HTTP $code).",
                    )
                }

                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext GitHubUpdateCheckResult.Error(
                        "Métadonnées de version invalides reçues de GitHub.",
                    )

                if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) {
                    return@withContext GitHubUpdateCheckResult.Error(
                        "Aucune version stable n'est actuellement disponible (brouillon ou préversion ignorée).",
                    )
                }

                val tagName = json.optString("tag_name").trim()
                if (tagName.isEmpty()) {
                    return@withContext GitHubUpdateCheckResult.Error(
                        "La dernière release GitHub ne contient pas de numéro de version valide.",
                    )
                }

                val releaseName = json.optString("name").trim().ifEmpty { tagName }
                val rawNotes = json.optString("body").trim()
                val notesPreview = if (rawNotes.length > 260) {
                    rawNotes.take(257).trimEnd() + "…"
                } else {
                    rawNotes
                }

                val fallbackReleaseUrl = buildLatestReleasePageUrl(repoSlug)
                val htmlUrl = json.optString("html_url").trim()
                    .takeIf { isTrustedGitHubHttpsUrl(it) }
                    ?: fallbackReleaseUrl

                val (apkUrl, apkName) = selectCompatibleApkAsset(json)
                val publishedAt = json.optString("published_at").trim().ifEmpty { null }
                val remoteVersionCode = extractVersionCodeMetadata(rawNotes, releaseName)
                val updateAvailable = isRemoteReleaseNewer(
                    remoteTag = tagName,
                    currentVersionName = currentVersionName,
                    remoteVersionCode = remoteVersionCode,
                    currentVersionCode = currentVersionCode,
                )

                GitHubUpdateCheckResult.Success(
                    GitHubReleaseInfo(
                        tagName = tagName,
                        releaseName = releaseName,
                        notesPreview = notesPreview,
                        fullReleaseNotes = rawNotes,
                        releasePageUrl = htmlUrl,
                        apkDownloadUrl = apkUrl,
                        apkAssetName = apkName,
                        publishedAtIso = publishedAt,
                        remoteVersionCode = remoteVersionCode,
                        isUpdateAvailable = updateAvailable,
                        checkedAtEpochMillis = System.currentTimeMillis(),
                    ),
                )
            }
        } catch (_: IOException) {
            GitHubUpdateCheckResult.Error(
                "Connexion impossible à GitHub. Vérifiez votre accès Internet.",
            )
        } catch (_: Exception) {
            GitHubUpdateCheckResult.Error(
                "Erreur lors de la vérification des mises à jour.",
            )
        }
    }

    private fun selectCompatibleApkAsset(json: JSONObject): Pair<String?, String?> {
        val assets = json.optJSONArray("assets") ?: return null to null
        var exactMatch: Pair<String, String>? = null
        var fallbackCompatibleApk: Pair<String, String>? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name").trim()
            val downloadUrl = asset.optString("browser_download_url").trim()
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (!isTrustedGitHubHttpsUrl(downloadUrl)) continue
            if (isUnrelatedOrDebugApk(name)) continue

            if (name.equals(EXPECTED_APK_FILENAME, ignoreCase = true)) {
                exactMatch = downloadUrl to name
                break
            } else if (fallbackCompatibleApk == null) {
                fallbackCompatibleApk = downloadUrl to name
            }
        }

        val chosen = exactMatch ?: fallbackCompatibleApk
        return if (chosen != null) chosen.first to chosen.second else null to null
    }

    companion object {
        const val GITHUB_API_BASE = "https://api.github.com"
        const val DEFAULT_REPO_SLUG: String = BuildConfig.DEFAULT_GITHUB_REPO
        const val EXPECTED_APK_FILENAME: String = BuildConfig.EXPECTED_APK_FILENAME
        const val OFFICIAL_ISSUE_REPORT_URL =
            "https://github.com/imBigo/Stationnement-Blainville/issues/new"

        private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
        private val GITHUB_URL_PREFIX_REGEX =
            Regex("^https://github\\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)(?:/.*)?$")
        private val VERSION_NUMBER_REGEX = Regex("\\d+")
        private val VERSION_CODE_METADATA_REGEX =
            Regex("""(?i)version[_\s-]?code\s*[:=]\s*(\d+)""")

        private val PLACEHOLDER_TOKENS = setOf(
            "your_username",
            "your_repository",
            "owner",
            "repo",
            "utilisateur",
            "proprietaire",
            "propriétaire",
            "depot",
            "dépôt",
            "example",
        )

        fun buildRepoPageUrl(repoSlug: String = DEFAULT_REPO_SLUG): String {
            val safe = resolveEffectiveRepoSlug(repoSlug)
            return "https://github.com/$safe"
        }

        fun buildLatestReleasePageUrl(repoSlug: String = DEFAULT_REPO_SLUG): String {
            val safe = resolveEffectiveRepoSlug(repoSlug)
            return "https://github.com/$safe/releases/latest"
        }

        fun isDefaultRepository(repoSlug: String): Boolean =
            resolveEffectiveRepoSlug(repoSlug).equals(DEFAULT_REPO_SLUG, ignoreCase = true)

        /**
         * Resolves the effective repository slug:
         * - Fresh installs, empty values, invalid formats, or placeholder slugs automatically
         *   migrate to DEFAULT_REPO_SLUG ("imBigo/Stationnement-Blainville").
         * - Valid custom user repositories are preserved.
         */
        fun resolveEffectiveRepoSlug(storedValue: String?): String {
            if (storedValue.isNullOrBlank()) return DEFAULT_REPO_SLUG
            val normalized = normalizeRepoSlug(storedValue) ?: return DEFAULT_REPO_SLUG
            if (isPlaceholderRepoSlug(normalized)) return DEFAULT_REPO_SLUG
            return normalized
        }

        fun isPlaceholderRepoSlug(repoSlug: String): Boolean {
            val parts = repoSlug.split("/")
            if (parts.size != 2) return true
            return parts.any { it.lowercase() in PLACEHOLDER_TOKENS }
        }

        /**
         * Normalizes either "owner/repo" or "https://github.com/owner/repo(.git)" into "owner/repo",
         * rejecting path traversal ("..") or non-GitHub hosts.
         */
        fun normalizeRepoSlug(rawInput: String): String? {
            val trimmed = rawInput.trim().removeSuffix("/")
            if (trimmed.isEmpty() || trimmed.contains("..")) return null

            val rawCandidate = when {
                trimmed.startsWith("https://", ignoreCase = true) -> {
                    val match = GITHUB_URL_PREFIX_REGEX.matchEntire(trimmed) ?: return null
                    match.groupValues[1]
                }
                trimmed.contains("://") -> return null
                else -> trimmed
            }
            val candidate = rawCandidate.removeSuffix(".git")

            if (candidate.contains("..")) return null
            return candidate.takeIf { REPO_SLUG_REGEX.matches(it) }
        }

        fun isTrustedGitHubHttpsUrl(url: String): Boolean {
            if (!url.startsWith("https://github.com/", ignoreCase = false)) return false
            if (url.contains(" ") || url.contains("\n") || url.contains("\r")) return false
            return true
        }

        fun isUnrelatedOrDebugApk(assetName: String): Boolean {
            val lower = assetName.lowercase()
            if (!lower.endsWith(".apk")) return true
            if (lower.equals(EXPECTED_APK_FILENAME.lowercase())) return false
            return lower.contains("debug") || lower.contains("unsigned") || lower.contains("androidtest")
        }

        fun extractVersionCodeMetadata(notes: String, releaseName: String = ""): Int? {
            val combined = "$releaseName\n$notes"
            return VERSION_CODE_METADATA_REGEX.find(combined)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()
        }

        /**
         * Authoritative upgrade comparison:
         * 1. When remoteVersionCode metadata is present, compare integer versionCode first.
         * 2. Otherwise compare numeric semantic version segments (so v2.10 > v2.9 and v2.1.0 == 2.1).
         */
        fun isRemoteReleaseNewer(
            remoteTag: String,
            currentVersionName: String,
            remoteVersionCode: Int? = null,
            currentVersionCode: Int = BuildConfig.VERSION_CODE,
        ): Boolean {
            if (remoteVersionCode != null && remoteVersionCode > 0 && currentVersionCode > 0) {
                return remoteVersionCode > currentVersionCode
            }
            return isRemoteVersionNewer(remoteTag = remoteTag, currentVersion = currentVersionName)
        }

        /**
         * Numeric semantic version comparison supporting v2.0, v2.1, v2.10, v2.1.0, 2.1.0.
         * Ensures v2.10 > v2.9 and ignores non-numeric prefixes.
         */
        fun isRemoteVersionNewer(remoteTag: String, currentVersion: String): Boolean {
            val remoteParts = extractNumericParts(remoteTag)
            val currentParts = extractNumericParts(currentVersion)
            if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun extractNumericParts(version: String): List<Int> =
            VERSION_NUMBER_REGEX.findAll(version)
                .mapNotNull { it.value.toIntOrNull() }
                .toList()
    }
}
