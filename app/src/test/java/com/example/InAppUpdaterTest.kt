package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.network.GitHubUpdateClient
import com.example.updates.InAppUpdater
import com.example.updates.InstallState
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InAppUpdaterTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val repo = GitHubUpdateClient.DEFAULT_REPO_SLUG
    private val tag = "v99.0"
    private val asset = GitHubUpdateClient.EXPECTED_APK_FILENAME
    private val metadata = """
        {"tag_name":"$tag","assets":[{
          "name":"$asset","size":3,
          "browser_download_url":"https://github.com/$repo/releases/download/$tag/$asset",
          "digest":"sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        }]}
    """.trimIndent()

    private fun simulate(body: String): InAppUpdater {
        shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val data = if (request.url.host == "api.github.com") metadata else body
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(data.toResponseBody()).build()
        }.build()
        val updater = InAppUpdater(app, GitHubUpdateClient(http), http)
        updater.request(repo, tag)
        // Let the IO dispatcher complete and deliver its result on Android's main looper.
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (updater.status.value !is InstallState.Download) return updater
            Thread.sleep(10)
        }
        error("Update did not complete")
    }

    @Test
    fun verifiedTransferCommitsOnlyToAndroidAndWaitsForUserAction() {
        val installer = app.packageManager.packageInstaller
        val ids = mutableListOf<Int>()
        val callback = object : PackageInstaller.SessionCallback() {
            override fun onCreated(id: Int) { ids.add(id) }
            override fun onBadgingChanged(id: Int) {}
            override fun onActiveChanged(id: Int, active: Boolean) {}
            override fun onProgressChanged(id: Int, progress: Float) {}
            override fun onFinished(id: Int, success: Boolean) {}
        }
        installer.registerSessionCallback(callback)
        try {
            val updater = simulate("abc")
            assertEquals(InstallState.Installing, updater.status.value)
            val id = ids.single()
            val result = Intent("${app.packageName}.INSTALL_RESULT.$id")
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, Intent("android.intent.action.TEST"))
            updater.onResult(Intent(result).setAction("unrelated"))
            assertEquals(InstallState.Installing, updater.status.value)
            updater.onResult(result)
            assertTrue(updater.status.value is InstallState.Confirm)
            updater.onResult(result.putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED))
            assertEquals(InstallState.Idle, updater.status.value)
        } finally {
            installer.unregisterSessionCallback(callback)
        }
    }

    @Test
    fun corruptDownloadAbandonsSession() {
        val updater = simulate("xyz")
        val status = updater.status.value
        assertTrue(status is InstallState.Error && status.text.contains("corrompu"))
        assertTrue(app.packageManager.packageInstaller.mySessions.isEmpty())
    }
}
