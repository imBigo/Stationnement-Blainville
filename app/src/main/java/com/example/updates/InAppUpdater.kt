package com.example.updates

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.example.BuildConfig
import com.example.StationnementApplication
import com.example.data.network.AppUpdateChecker
import com.example.data.network.GitHubUpdateCheckResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

internal sealed interface InstallState {
    data object Idle : InstallState
    data class Permission(val repo: String, val tag: String) : InstallState
    data class Download(val percent: Int? = null) : InstallState
    data class Confirm(val intent: Intent) : InstallState
    data object Installing : InstallState
    data class Error(val text: String) : InstallState
}

/** One user-initiated update at a time, independent of screen rotations or parking checks. */
internal class InAppUpdater(
    private val context: Context,
    private val checker: AppUpdateChecker,
    http: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = MutableStateFlow<InstallState>(InstallState.Idle)
    val status = state.asStateFlow()
    private val installer get() = context.packageManager.packageInstaller
    private var job: Job? = null
    private var download: Call? = null
    private var pendingId: Int? = null
    private val client = http.newBuilder()
        .callTimeout(5, TimeUnit.MINUTES)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            if (!UpdateApk.acceptsHost(chain.request().url)) {
                throw UpdateError("Redirection de téléchargement non autorisée.")
            }
            chain.proceed(chain.request())
        }
        .build()

    private fun allowed() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun request(repo: String, tag: String) {
        if (state.value != InstallState.Idle) return
        if (allowed()) start(repo, tag) else state.value = InstallState.Permission(repo, tag)
    }

    fun afterSettings() {
        val request = state.value as? InstallState.Permission ?: return
        if (allowed()) start(request.repo, request.tag)
        else state.value = InstallState.Error("Installation non autorisée. Aucune mise à jour effectuée.")
    }

    fun dismiss() {
        job?.cancel()
        download?.cancel()
        pendingId?.let { abandon(it) }
        pendingId = null
        state.value = InstallState.Idle
    }

    private fun abandon(id: Int) {
        runCatching { installer.abandonSession(id) }
    }

    private fun start(repo: String, tag: String) {
        state.value = InstallState.Download()
        job = scope.launch {
            try {
                // Cached metadata can outlive a release. Recheck before allocating any space.
                val result = checker.checkLatestRelease(repo, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                val release = when (result) {
                    is GitHubUpdateCheckResult.Error -> throw UpdateError(result.messageFr)
                    is GitHubUpdateCheckResult.Success -> result.release
                }
                val apk = UpdateApk.from(release, repo, tag)
                val call = client.newCall(Request.Builder().url(apk.url).build())
                download = call
                stage(apk, call)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                state.value = InstallState.Error(when (e) {
                    is UpdateError -> e.explanation
                    is SecurityException -> "Android a bloqué l’installation. Vérifiez l’autorisation."
                    is IOException -> "Téléchargement impossible. Vérifiez la connexion et l’espace disponible."
                    else -> "Impossible de préparer la mise à jour. Réessayez."
                })
            } finally {
                if (job == coroutineContext[Job]) download = null
            }
        }
    }

    private suspend fun stage(apk: UpdateApk, call: Call) = withContext(Dispatchers.IO) {
        call.execute().use { response ->
            val body = response.body ?: throw UpdateError("Fichier de mise à jour absent.")
            if (response.code != 200 || (body.contentLength() >= 0 && body.contentLength() != apk.size)) {
                throw UpdateError("Le fichier de mise à jour est indisponible ou incomplet.")
            }
            ensureActive()
            // A process killed mid-transfer may have left an uncommitted session.
            installer.mySessions.filter { it.appPackageName == context.packageName }.forEach {
                abandon(it.sessionId)
            }
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.size)
                if (Build.VERSION.SDK_INT >= 31) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }
            val id = installer.createSession(params)
            var committed = false
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, apk.size).use { out ->
                        apk.copyVerified(body.byteStream(), out) { percent ->
                            ensureActive()
                            state.update { current ->
                                if (isActive && current is InstallState.Download) InstallState.Download(percent)
                                else current
                            }
                        }
                        session.fsync(out)
                    }
                    // Serialize the final handoff with Cancel and the receiver on the main thread.
                    withContext(Dispatchers.Main.immediate) {
                        val callback = Intent(context, InstallResultReceiver::class.java)
                            .setAction("${context.packageName}.INSTALL_RESULT.$id")
                        // PackageInstaller must fill in status and the system confirmation intent.
                        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                        val receiver = PendingIntent.getBroadcast(context, id, callback, mutable)
                        session.commit(receiver.intentSender)
                        committed = true
                        pendingId = id
                        state.value = InstallState.Installing
                    }
                }
            } finally {
                if (!committed) abandon(id)
            }
        }
    }

    @Suppress("DEPRECATION")
    fun onResult(result: Intent) {
        val id = pendingId ?: return
        if (result.action != "${context.packageName}.INSTALL_RESULT.$id") return
        val code = result.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = result.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (confirm == null) return systemUiUnavailable()
            state.value = InstallState.Confirm(confirm)
            return
        }
        pendingId = null
        state.value = when (code) {
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> InstallState.Idle
            PackageInstaller.STATUS_FAILURE_STORAGE -> InstallState.Error("Espace insuffisant pour installer la mise à jour.")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> InstallState.Error("Android a bloqué l’installation.")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> InstallState.Error("Signature ou version incompatible. Votre application est conservée.")
            else -> InstallState.Error("Android n’a pas pu installer la mise à jour.")
        }
    }

    fun launchConfirmation(confirm: InstallState.Confirm) {
        if (!state.compareAndSet(confirm, InstallState.Installing)) return
        try {
            context.startActivity(confirm.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            systemUiUnavailable()
        }
    }

    fun systemUiUnavailable() {
        dismiss()
        state.value = InstallState.Error("Impossible d’ouvrir l’installateur ou les paramètres Android.")
    }
}

// Explicit, non-exported target for the mutable PendingIntent. Never launch an activity in the background.
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as StationnementApplication).container.updater.onResult(intent)
    }
}
