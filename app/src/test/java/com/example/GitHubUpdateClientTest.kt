package com.example

import com.example.data.network.GitHubUpdateCheckResult
import com.example.data.network.GitHubUpdateClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubUpdateClientTest {

    @Test
    fun `default repo and placeholder migration preserve valid custom repos while migrating placeholders`() {
        assertEquals("imBigo/Stationnement-Blainville", GitHubUpdateClient.DEFAULT_REPO_SLUG)
        assertEquals("Stationnement-Blainville.apk", GitHubUpdateClient.EXPECTED_APK_FILENAME)

        assertEquals(
            "imBigo/Stationnement-Blainville",
            GitHubUpdateClient.resolveEffectiveRepoSlug(""),
        )
        assertEquals(
            "imBigo/Stationnement-Blainville",
            GitHubUpdateClient.resolveEffectiveRepoSlug("   "),
        )
        assertEquals(
            "imBigo/Stationnement-Blainville",
            GitHubUpdateClient.resolveEffectiveRepoSlug("utilisateur/Stationnement-Blainville"),
        )
        assertEquals(
            "imBigo/Stationnement-Blainville",
            GitHubUpdateClient.resolveEffectiveRepoSlug("example/stationnement-blainville"),
        )
        assertEquals(
            "imBigo/Stationnement-Blainville",
            GitHubUpdateClient.resolveEffectiveRepoSlug("../invalid/path"),
        )
        // Valid custom repository must be preserved!
        assertEquals(
            "alice/stationnement-custom",
            GitHubUpdateClient.resolveEffectiveRepoSlug("https://github.com/alice/stationnement-custom"),
        )
    }

    @Test
    fun `normalizeRepoSlug accepts valid owner-repo and GitHub URLs and rejects traversal or non-GitHub hosts`() {
        assertEquals("imBigo/Stationnement-Blainville", GitHubUpdateClient.normalizeRepoSlug("imBigo/Stationnement-Blainville"))
        assertEquals("alice/stationnement-blainville", GitHubUpdateClient.normalizeRepoSlug("https://github.com/alice/stationnement-blainville"))
        assertEquals("alice/stationnement-blainville", GitHubUpdateClient.normalizeRepoSlug("https://github.com/alice/stationnement-blainville.git"))
        assertEquals("alice/stationnement-blainville", GitHubUpdateClient.normalizeRepoSlug("https://github.com/alice/stationnement-blainville/releases"))

        assertNull(GitHubUpdateClient.normalizeRepoSlug(""))
        assertNull(GitHubUpdateClient.normalizeRepoSlug("http://github.com/alice/repo"))
        assertNull(GitHubUpdateClient.normalizeRepoSlug("https://evil.example.com/alice/repo"))
        assertNull(GitHubUpdateClient.normalizeRepoSlug("../secret/repo"))
        assertNull(GitHubUpdateClient.normalizeRepoSlug("alice/repo?foo=bar"))
    }

    @Test
    fun `isRemoteVersionNewer and isRemoteReleaseNewer handle semantic numbers and versionCode accurately`() {
        // Numeric comparison (NOT lexicographical!)
        assertTrue(GitHubUpdateClient.isRemoteVersionNewer("v2.10", "2.9"))
        assertTrue(GitHubUpdateClient.isRemoteVersionNewer("v2.10.0", "v2.9.9"))
        assertTrue(GitHubUpdateClient.isRemoteVersionNewer("v2.1", "2.0"))
        assertTrue(GitHubUpdateClient.isRemoteVersionNewer("v2.0.1", "2.0"))
        assertTrue(GitHubUpdateClient.isRemoteVersionNewer("3.0", "2.9.9"))
        assertFalse(GitHubUpdateClient.isRemoteVersionNewer("v2.1.0", "2.1.0"))
        assertFalse(GitHubUpdateClient.isRemoteVersionNewer("v2.0", "2.0"))
        assertFalse(GitHubUpdateClient.isRemoteVersionNewer("v1.0", "2.0"))
        assertFalse(GitHubUpdateClient.isRemoteVersionNewer("1.9.9", "2.0"))

        // Authoritative versionCode when provided in release notes
        assertTrue(
            GitHubUpdateClient.isRemoteReleaseNewer(
                remoteTag = "v2.0",
                currentVersionName = "2.0",
                remoteVersionCode = 3,
                currentVersionCode = 2,
            ),
        )
        assertFalse(
            GitHubUpdateClient.isRemoteReleaseNewer(
                remoteTag = "v2.5",
                currentVersionName = "2.0",
                remoteVersionCode = 2,
                currentVersionCode = 2,
            ),
        )
    }

    @Test
    fun `checkLatestRelease selects exact Stationnement-Blainville apk and ignores debug, zip, and untrusted assets`() = runTest {
        val releaseJson = """
            {
              "tag_name": "v2.10",
              "name": "Stationnement Blainville v2.10",
              "body": "Améliorations visuelles.\nversionCode: 10",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/imBigo/Stationnement-Blainville/releases/tag/v2.10",
              "published_at": "2026-12-22T18:00:00Z",
              "assets": [
                {
                  "name": "source.zip",
                  "browser_download_url": "https://github.com/imBigo/Stationnement-Blainville/releases/download/v2.10/source.zip"
                },
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/imBigo/Stationnement-Blainville/releases/download/v2.10/app-debug.apk"
                },
                {
                  "name": "Stationnement-Blainville.apk",
                  "browser_download_url": "https://github.com/imBigo/Stationnement-Blainville/releases/download/v2.10/Stationnement-Blainville.apk"
                }
              ]
            }
        """.trimIndent()

        val client = GitHubUpdateClient(mockedOkHttp(200, releaseJson))
        val result = client.checkLatestRelease(
            rawRepoInput = "imBigo/Stationnement-Blainville",
            currentVersionName = "2.9",
            currentVersionCode = 9,
        )

        assertTrue(result is GitHubUpdateCheckResult.Success)
        val release = (result as GitHubUpdateCheckResult.Success).release
        assertEquals("v2.10", release.tagName)
        assertEquals(10, release.remoteVersionCode)
        assertTrue(release.isUpdateAvailable)
        assertEquals("Stationnement-Blainville.apk", release.apkAssetName)
        assertEquals(
            "https://github.com/imBigo/Stationnement-Blainville/releases/download/v2.10/Stationnement-Blainville.apk",
            release.apkDownloadUrl,
        )

        // Untrusted non-GitHub APK URL or mismatched APK filename must be ignored
        val untrustedAssetJson = """
            {
              "tag_name": "v2.11",
              "name": "v2.11",
              "draft": false,
              "prerelease": false,
              "html_url": "https://evil.example.com/fake",
              "assets": [
                {
                  "name": "evil.apk",
                  "browser_download_url": "https://evil.example.com/evil.apk"
                },
                {
                  "name": "Stationnement-Blainville.apk",
                  "browser_download_url": "https://evil.example.com/Stationnement-Blainville.apk"
                }
              ]
            }
        """.trimIndent()
        val untrustedClient = GitHubUpdateClient(mockedOkHttp(200, untrustedAssetJson))
        val untrustedResult = untrustedClient.checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(untrustedResult is GitHubUpdateCheckResult.Success)
        val safeRelease = (untrustedResult as GitHubUpdateCheckResult.Success).release
        assertNull(safeRelease.apkDownloadUrl)
        assertEquals(
            "https://github.com/imBigo/Stationnement-Blainville/releases/latest",
            safeRelease.releasePageUrl,
        )
    }

    @Test
    fun `checkLatestRelease rejects draft, prerelease, HTTP errors, invalid JSON, and network failures`() = runTest {
        val draftJson = """{"tag_name":"v3.0","draft":true,"prerelease":false,"assets":[]}"""
        assertTrue(
            GitHubUpdateClient(mockedOkHttp(200, draftJson))
                .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2) is GitHubUpdateCheckResult.Error,
        )

        val prereleaseJson = """{"tag_name":"v3.0-beta1","draft":false,"prerelease":true,"assets":[]}"""
        assertTrue(
            GitHubUpdateClient(mockedOkHttp(200, prereleaseJson))
                .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2) is GitHubUpdateCheckResult.Error,
        )

        val notFound = GitHubUpdateClient(mockedOkHttp(404, """{"message":"Not Found"}"""))
            .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(notFound is GitHubUpdateCheckResult.Error)

        val rateLimited = GitHubUpdateClient(mockedOkHttp(403, """{"message":"API rate limit exceeded"}"""))
            .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(rateLimited is GitHubUpdateCheckResult.Error)
        assertTrue((rateLimited as GitHubUpdateCheckResult.Error).messageFr.contains("Limite", ignoreCase = true))

        val tooMany = GitHubUpdateClient(mockedOkHttp(429, """{"message":"Too Many Requests"}"""))
            .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(tooMany is GitHubUpdateCheckResult.Error)

        val badJson = GitHubUpdateClient(mockedOkHttp(200, "not valid json {{{"))
            .checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(badJson is GitHubUpdateCheckResult.Error)

        val offlineClient = GitHubUpdateClient(
            OkHttpClient.Builder()
                .addInterceptor(Interceptor { throw IOException("Network unreachable") })
                .build(),
        )
        val offlineResult = offlineClient.checkLatestRelease("imBigo/Stationnement-Blainville", "2.0", 2)
        assertTrue(offlineResult is GitHubUpdateCheckResult.Error)
    }

    private fun mockedOkHttp(code: Int, jsonBody: String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("Mocked")
                    .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            },
        )
        .build()
}
