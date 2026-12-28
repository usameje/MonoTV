package tv.own.owntv.core.update

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import tv.own.owntv.core.CoreBuildInfo
import java.io.File
import java.io.IOException

/**
 * In-app updates straight from GitHub Releases: checks the repo's latest release, compares its tag
 * with the installed version, downloads the release APK, and hands it to the system installer.
 * No server of our own — each app's releases CI already publishes one APK per ABI flavour per tag
 * (`OwnTV-vX.Y.Z.apk` / `OwnTV-x86_64-vX.Y.Z.apk` on the television, `OwnTV-Mobile-…` on the phone),
 * and the asset matching this device's ABI is chosen, so updates also work on an x86_64 emulator.
 * **Which repository is asked is the host app's to say** — see [CoreBuildInfo.releaseRepo].
 */
class UpdateManager(
    private val context: Context,
    private val client: OkHttpClient,
    private val settings: tv.own.owntv.core.settings.SettingsRepository,
) {
    data class UpdateInfo(val version: String, val notes: String, val apkUrl: String)

    sealed interface Failure {
        data class CheckHttp(val code: Int) : Failure
        data object NoCompatibleApk : Failure
        data object InvalidReleaseResponse : Failure
        data object CheckNetwork : Failure
        data class DownloadHttp(val code: Int) : Failure
        data object EmptyDownload : Failure
        data object DownloadNetwork : Failure
        data object Install : Failure

        /** Internal storage cannot hold the APK twice (download + install session). */
        data class NotEnoughSpace(val requiredBytes: Long) : Failure

        /** The file that arrived is truncated or not a readable OwnTV package — never install it. */
        data object DamagedDownload : Failure

        /** The system installer refused the package; [message] is its own wording when it gave one. */
        data class InstallRejected(val message: String?) : Failure
    }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val info: UpdateInfo) : State
        data class Downloading(val percent: Int) : State

        /** Downloaded and checked, waiting for [openInstaller]. Only the television stops here. */
        data class Ready(val info: UpdateInfo) : State
        data class Failed(val failure: Failure, val retryInfo: UpdateInfo? = null) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private class CheckHttpException(val code: Int) : IOException()
    private class DownloadHttpException(val code: Int) : IOException()
    private class NoCompatibleApkException : IOException()
    private class InvalidReleaseResponseException : IOException()
    private class EmptyDownloadException : IOException()
    private class NotEnoughSpaceException(val requiredBytes: Long) : IOException()
    private class DamagedDownloadException(reason: String) : IOException(reason)

    private fun failureFor(error: Throwable, checking: Boolean): Failure = when (error) {
        is CheckHttpException -> Failure.CheckHttp(error.code)
        is DownloadHttpException -> Failure.DownloadHttp(error.code)
        is NoCompatibleApkException -> Failure.NoCompatibleApk
        is InvalidReleaseResponseException -> Failure.InvalidReleaseResponse
        is EmptyDownloadException -> Failure.EmptyDownload
        is NotEnoughSpaceException -> Failure.NotEnoughSpace(error.requiredBytes)
        is DamagedDownloadException -> Failure.DamagedDownload
        else -> if (checking) Failure.CheckNetwork else Failure.DownloadNetwork
    }

    val currentVersion: String = CoreBuildInfo.versionName

    /** Queries GitHub Releases; selects the newest non-draft/non-prerelease with a matching APK. */
    fun check() {
        if (_state.value is State.Checking || _state.value is State.Downloading || _state.value is State.Ready) return
        _state.value = State.Checking
        scope.launch {
            runCatching {
                val request = Request.Builder()
                    .url("https://api.github.com/repos/${CoreBuildInfo.releaseRepo}/releases?per_page=20")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "MonoTV")
                    .build()
                run {
                    val body = latestReleaseBody(request)
                    if (body.isBlank()) throw InvalidReleaseResponseException()
                    val info = selectUpdateFromReleases(
                        body = body,
                        assetPrefix = CoreBuildInfo.releaseAssetPrefix,
                        supportedAbis = android.os.Build.SUPPORTED_ABIS ?: emptyArray(),
                    )
                    settings.recordUpdateCheck(System.currentTimeMillis())
                    if (isNewer(info.version, currentVersion)) {
                        _state.value = State.Available(info)
                    } else {
                        apkFile.delete() // the update this version came from
                        _state.value = State.UpToDate
                    }
                }
            }.onFailure { error ->
                Log.w(TAG, "update check failed: ${error.message}", error)
                _state.value = State.Failed(failureFor(error, checking = true))
            }
        }
    }

    /**
     * The latest-release answer. A 5xx is GitHub itself briefly failing — it happens for a few
     * seconds at a time — so it is asked again before the user is shown the code; anything else
     * (a 403 rate limit, a 404) would answer the same again and fails at once.
     */
    private suspend fun latestReleaseBody(request: Request): String {
        var attempt = 0
        while (true) {
            val (code, retryAfter, body) = client.newCall(request).execute().use { resp ->
                Triple(resp.code, resp.header("Retry-After"), if (resp.isSuccessful) resp.body.string() else null)
            }
            if (body != null) return body
            val wait = checkRetryDelayMs(code, retryAfter, attempt) ?: throw CheckHttpException(code)
            Log.i(TAG, "update check got HTTP $code — asking again in $wait ms")
            delay(wait)
            attempt++
        }
    }

    private val apkFile get() = File(File(context.filesDir, UPDATES_DIR), "owntv-update.apk")

    /** The phone's way: downloads the release APK with progress, then installs it. */
    fun downloadAndInstall() = download(copies = COPIES_SESSION) { info, apk ->
        install(apk)
        _state.value = State.Available(info) // dialog stays sane if the user cancels install
    }

    /**
     * The television's way: downloads the release APK in the background and waits in [State.Ready]. One that
     * was downloaded before and put off is used as it is.
     */
    fun downloadInBackground() = download(copies = COPIES_INSTALLER, reuse = true) { info, _ ->
        _state.value = State.Ready(info)
    }

    /** [copies] is how many times the APK is on the device at once until it is installed. */
    private fun download(copies: Int, reuse: Boolean = false, onDone: (UpdateInfo, File) -> Unit) {
        val info = (_state.value as? State.Available)?.info ?: return
        _state.value = State.Downloading(0)
        scope.launch {
            runCatching {
                val out = apkFile
                if (!(reuse && holds(out, info.version))) {
                    try {
                        fetchApk(info, out, copies)
                        verifyApk(out)
                    } catch (e: Throwable) {
                        out.delete() // a bad file must not linger and be retried as-is
                        throw e
                    }
                }
                onDone(info, out)
            }.onFailure { error ->
                Log.w(TAG, "update download failed: ${error.message}", error)
                val failure = if (error is InstallException) Failure.Install else failureFor(error, checking = false)
                _state.value = State.Failed(failure, retryInfo = info)
            }
        }
    }

    private fun fetchApk(info: UpdateInfo, out: File, copies: Int) {
        val dir = requireNotNull(out.parentFile).apply { mkdirs() }
        out.delete() // never build on top of a previous half-download
        val request = Request.Builder().url(info.apkUrl).header("User-Agent", "MonoTV").build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw DownloadHttpException(resp.code)
            val body = resp.body
            val total = body.contentLength()
            // The APK is written once here and copied again for the install. Checking up front turns a
            // silent short write — which reaches the installer as "App not installed" — into a real message.
            if (total > 0 && dir.usableSpace < total * copies) throw NotEnoughSpaceException(total * copies)
            var copied = 0L
            body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        copied += n
                        if (total > 0) _state.value = State.Downloading((copied * 100 / total).toInt())
                    }
                }
            }
            if (copied == 0L) throw EmptyDownloadException()
            if (total > 0 && copied != total) throw DamagedDownloadException("truncated: got $copied of $total bytes")
        }
    }

    /** True when [apk] is this app in [version], complete enough for the system to read it. */
    private fun holds(apk: File, version: String): Boolean {
        val found = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0) ?: return false
        return found.packageName == context.packageName && found.versionName == version
    }

    /** False until the user has let this app install apps; Android's installer then asks for that first. */
    val mayInstall: Boolean get() = context.packageManager.canRequestPackageInstalls()

    /**
     * Opens Android's own installer screen on the downloaded update. It outlives this app, which Android
     * closes while it swaps the package, and offers "Open" at the end. The file stays until the new version
     * finds itself up to date, so a declined install can be taken up again.
     */
    fun openInstaller() {
        val info = (_state.value as? State.Ready)?.info ?: return
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            try {
                // Reaches the system's installer only; ACTION_VIEW may also match file managers.
                @Suppress("DEPRECATION")
                context.startActivity(installerIntent(Intent.ACTION_INSTALL_PACKAGE, uri))
            } catch (_: ActivityNotFoundException) {
                context.startActivity(installerIntent(Intent.ACTION_VIEW, uri))
            }
        }.onFailure { error ->
            Log.w(TAG, "installer did not open: ${error.message}", error)
            _state.value = State.Failed(Failure.Install, retryInfo = info)
        }
    }

    private fun installerIntent(action: String, apk: Uri): Intent = Intent(action)
        .setDataAndType(apk, APK_MIME)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Refuses anything the system cannot read back as this app's package. A truncated or corrupted
     * APK is otherwise only rejected by the installer itself, which reports nothing to us and shows
     * the user a bare "App not installed" — the failure this whole guard exists to explain.
     */
    private fun verifyApk(apk: File) {
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
            ?: throw DamagedDownloadException("unparseable APK (${apk.length()} bytes)")
        if (info.packageName != context.packageName) {
            throw DamagedDownloadException("wrong package ${info.packageName}")
        }
    }

    /**
     * The phone installs through [PackageInstaller] rather than an `ACTION_VIEW` intent on a FileProvider URI.
     * Two reasons: the session reads the APK from our own storage (no cross-app URI grant to go wrong
     * on older TV installers), and its status broadcast carries the real reason a package was refused
     * — insufficient storage, a signature conflict, a bad file — instead of the system's silent
     * "App not installed".
     */
    private fun install(apk: File) {
        registerInstallReceiver()
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = try {
            installer.createSession(params)
        } catch (e: IOException) {
            throw InstallException(e)
        }
        installer.openSession(sessionId).use { session ->
            session.openWrite(SESSION_ENTRY, 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            val intent = Intent(installStatusAction).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            session.commit(PendingIntent.getBroadcast(context, 0, intent, flags).intentSender)
        }
        apk.delete() // the session owns its own copy now
    }

    private val installStatusAction: String = "${context.packageName}.UPDATE_INSTALL_STATUS"

    /** Registered once, for the app's lifetime: the confirmation round trip outlives any one call. */
    private fun registerInstallReceiver() {
        if (installReceiverRegistered) return
        installReceiverRegistered = true
        ContextCompat.registerReceiver(
            context,
            installStatusReceiver,
            IntentFilter(installStatusAction),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private var installReceiverRegistered = false

    private val installStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            when (status) {
                // The user still has to approve the install — this is the system prompt, not a failure.
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                    confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { confirm?.let { context.startActivity(it) } }
                        .onFailure { _state.value = State.Failed(Failure.Install) }
                }
                PackageInstaller.STATUS_SUCCESS -> Log.i(TAG, "update installed")
                // Declining the system prompt is a choice, not an error — leave the dialog as it was.
                PackageInstaller.STATUS_FAILURE_ABORTED -> Log.i(TAG, "install cancelled by user")
                else -> {
                    Log.w(TAG, "install refused status=$status message=$message")
                    _state.value = State.Failed(Failure.InstallRejected(message?.takeIf { it.isNotBlank() }))
                }
            }
        }
    }

    /** Retries the failed phase without losing a successfully resolved release asset. */
    fun retry(download: () -> Unit = ::downloadAndInstall) {
        val failed = _state.value as? State.Failed ?: return
        val info = failed.retryInfo
        if (info != null && failed.failure !is Failure.CheckHttp && failed.failure !is Failure.NoCompatibleApk &&
            failed.failure !is Failure.InvalidReleaseResponse && failed.failure !is Failure.CheckNetwork
        ) {
            _state.value = State.Available(info)
            download()
        } else {
            check()
        }
    }

    fun reset() {
        if (_state.value !is State.Downloading && _state.value !is State.Ready) _state.value = State.Idle
    }

    /** Numeric segment-wise compare: "1.10.0" > "1.9.3"; non-numeric junk compares as 0. */
    private fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val l = local.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private class InstallException(cause: Throwable) : IOException(cause)

    companion object {
        private const val TAG = "UpdateManager"
        private const val UPDATES_DIR = "updates"
        private const val APK_MIME = "application/vnd.android.package-archive"

        /** Ours and the install session's. */
        private const val COPIES_SESSION = 2

        /** Ours, the installer screen's and its session's. */
        private const val COPIES_INSTALLER = 3
        private const val SESSION_ENTRY = "monotv-update"

        /**
         * Selects the newest stable release from a `/releases` JSON array that contains a
         * compatible `.apk` asset for [assetPrefix] and [supportedAbis].
         *
         * Throws [InvalidReleaseResponseException] on malformed JSON or [NoCompatibleApkException]
         * when no release offers a matching APK.
         */
        internal fun selectUpdateFromReleases(
            body: String,
            assetPrefix: String,
            supportedAbis: Array<String>,
        ): UpdateInfo {
            val releases = runCatching { JSONArray(body) }.getOrElse { throw InvalidReleaseResponseException() }
            for (i in 0 until releases.length()) {
                val o = releases.optJSONObject(i) ?: continue
                if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) continue
                val version = o.optString("tag_name").removePrefix("v").takeIf { it.isNotBlank() } ?: continue
                val notes = o.optString("body").take(16_000)
                val assets = o.optJSONArray("assets") ?: continue
                val apkUrl = selectMatchingAssetUrl(assets, assetPrefix, supportedAbis) ?: continue
                return UpdateInfo(version = version, notes = notes, apkUrl = apkUrl)
            }
            throw NoCompatibleApkException()
        }

        private fun selectMatchingAssetUrl(
            assets: JSONArray,
            assetPrefix: String,
            supportedAbis: Array<String>,
        ): String? {
            data class Candidate(val url: String, val abiRank: Int)
            val candidates = ArrayList<Candidate>()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (!name.startsWith(assetPrefix, ignoreCase = true) ||
                    !name.endsWith(".apk", ignoreCase = true) ||
                    url.isBlank()
                ) {
                    continue
                }
                val rank = assetAbiRank(name, supportedAbis) ?: continue
                candidates += Candidate(url, rank)
            }
            return candidates.minByOrNull { it.abiRank }?.url
        }

        /**
         * Returns the lowest index in [supportedAbis] satisfied by [assetName], or null when
         * incompatible (so 32-bit devices never pick an `arm64-v8a` APK).
         */
        private fun assetAbiRank(assetName: String, supportedAbis: Array<String>): Int? {
            val lower = assetName.lowercase()
            val explicitAbi = when {
                lower.contains("arm64-v8a") -> "arm64-v8a"
                lower.contains("armeabi-v7a") -> "armeabi-v7a"
                lower.contains("x86_64") -> "x86_64"
                Regex("""(^|[-_.])x86([-_.]|$)""").containsMatchIn(lower) -> "x86"
                else -> null
            }
            if (explicitAbi != null) {
                val idx = supportedAbis.indexOf(explicitAbi)
                return idx.takeIf { it >= 0 }
            }
            // Combined ARM build (e.g. MonoTV-tv-arm-1.0.0.apk) ships both arm64-v8a and armeabi-v7a.
            val armIndices = listOf("arm64-v8a", "armeabi-v7a")
                .map { supportedAbis.indexOf(it) }
                .filter { it >= 0 }
            return armIndices.minOrNull()
        }

        /** Two more tries after the first answer, so a short outage costs a few seconds, not a failure. */
        private const val CHECK_RETRIES = 2
        private const val CHECK_RETRY_BASE_MS = 1_500L
        /** A `Retry-After` longer than this is not waited out behind a "Checking…" card. */
        private const val CHECK_RETRY_MAX_MS = 10_000L

        /**
         * How long to wait before asking again after HTTP [code] on try [attempt] (0 = the first), or
         * null to give up: only a 5xx is retried, at most [CHECK_RETRIES] times, after the server's own
         * `Retry-After` seconds when it gives them, else a growing pause.
         */
        internal fun checkRetryDelayMs(code: Int, retryAfter: String?, attempt: Int): Long? {
            if (code !in 500..599 || attempt >= CHECK_RETRIES) return null
            val asked = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.times(1_000)
            return (asked ?: (CHECK_RETRY_BASE_MS * (attempt + 1))).coerceAtMost(CHECK_RETRY_MAX_MS)
        }
    }
}
