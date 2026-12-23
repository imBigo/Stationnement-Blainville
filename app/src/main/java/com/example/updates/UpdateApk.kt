package com.example.updates

import com.example.data.network.GitHubReleaseInfo
import com.example.data.network.GitHubUpdateClient
import okhttp3.HttpUrl
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal class UpdateError(val explanation: String) : IOException(explanation)

internal data class UpdateApk(val url: String, val size: Long, val sha256: String) {
    companion object {
        // Only stage the named asset of the release the user actually selected.
        fun from(release: GitHubReleaseInfo, repo: String, selectedTag: String): UpdateApk {
            if (!release.isUpdateAvailable || selectedTag != release.tagName) {
                throw UpdateError("La version a changé. Vérifiez de nouveau les mises à jour.")
            }
            val file = GitHubUpdateClient.EXPECTED_APK_FILENAME
            val url = "https://github.com/$repo/releases/download/$selectedTag/$file"
            val digest = release.apkDigest.orEmpty()
            if (GitHubUpdateClient.normalizeRepoSlug(repo) != repo ||
                !selectedTag.matches(Regex("""[vV]?\d+(\.\d+)*""")) ||
                release.apkAssetName != file || !url.equals(release.apkDownloadUrl, ignoreCase = true) ||
                release.apkSize !in 1L..(256L * 1024 * 1024) ||
                !digest.matches(Regex("sha256:[0-9a-fA-F]{64}"))
            ) {
                throw UpdateError("Impossible de vérifier le fichier de mise à jour sur GitHub.")
            }
            return UpdateApk(requireNotNull(release.apkDownloadUrl), release.apkSize, digest.substringAfter(':'))
        }

        fun acceptsHost(url: HttpUrl): Boolean =
            url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
                url.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }

    // The destination is the PackageInstaller session itself. Only a small buffer lives in memory.
    fun copyVerified(input: InputStream, output: OutputStream, progress: (Int) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var written = 0L
        var percent = -1
        val invalid = "Le fichier est incomplet ou corrompu. Réessayez."
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (written + read > size) throw UpdateError(invalid)
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            written += read
            val next = (100 * written / size).toInt()
            if (percent != next) {
                percent = next
                progress(next)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (written != size || !actual.equals(sha256, ignoreCase = true)) throw UpdateError(invalid)
    }
}
