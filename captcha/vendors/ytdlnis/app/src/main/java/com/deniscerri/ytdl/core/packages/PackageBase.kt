package com.deniscerri.ytdl.core.packages

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.core.RuntimeManager
import com.deniscerri.ytdl.core.ZipUtils
import com.deniscerri.ytdl.database.models.GithubReleaseAsset
import com.deniscerri.ytdl.util.FileUtil
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.io.FileUtils
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

abstract class PackageBase {
    protected abstract val executableName: String      // e.g., "ffmpeg"
    protected abstract val packageFolderName: String      // e.g., "ffmpeg"
    protected abstract val bundledZipName: String   // e.g., "libffmpeg.zip.so"
    protected abstract val canUninstall: Boolean   // set false if library is essential
    protected abstract val githubRepo: String  // e.g deniscerri/ytdlnis-packages
    protected abstract val githubPackageName: String  // e.g ffmpeg
    abstract val apkPackage: String // e.g. com.deniscerri.ytdl.ffmpeg
    fun getInstance(): PackageBase = this

    abstract val bundledVersion: String?
    var downloadedVersion: String? = null

    @Serializable
    data class PackageRelease(
        @SerializedName(value = "tag_name")
        var tag_name: String,
        @SerialName("published_at")
        val published_at: String,
        @SerializedName(value = "assets")
        var assets: List<GithubReleaseAsset>,
        @SerializedName(value = "body")
        val body: String,
        var version: String = "",
        var downloadSize: Long = 0,
        var isInstalled: Boolean = false,
        var isBundled: Boolean = false,
        var oldVersion: Boolean = false
    )

    data class PackageLocation(
        val binDir: File,
        val ldDir: File,
        val executable: File,
        val isDownloaded: Boolean,
        val isBundled: Boolean,
        val isAvailable: Boolean,
        val canUninstall: Boolean
    )

    // Preferences Keys
    private val downloadedVersionKey = "${executableName}_downloaded_ver"
    private val bundledVerKey = "${executableName}_bundled_ver"

    private val packagesRoot = "packages"
    private val downloadedPackagesRoot = "downloaded_packages"


    lateinit var location: PackageLocation

    companion object {
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .build()
        }
    }

    fun init(context: Context) {
        val baseDir = File(context.noBackupFilesDir, RuntimeManager.BASENAME)
        val packageDir = File(baseDir, "$packagesRoot/$packageFolderName")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        //try init bundled
        val bundledZip = File(context.applicationInfo.nativeLibraryDir, bundledZipName)
        initBundled(context, bundledZip, packageDir)
        if (apkPackage.isNotBlank()) {
            //try init from package apk
            try {
                context.packageManager.getApplicationInfo(apkPackage, 0)
            } catch(e: Exception) {
                null
            }?.apply {
                val apkBundledZip = File(this.nativeLibraryDir, bundledZipName)
                initBundled(context, apkBundledZip, getDownloadedDir(context), packageApkVersion = getDownloadedPackageAppVersion(context))
            }
        }

        location = getLocation(context, baseDir)
        downloadedVersion = if (location.isDownloaded) {
            prefs.getString(downloadedVersionKey, null)
        } else {
            ""
        }
    }

    private fun initBundled(context: Context, bundledZip: File, targetDir: File, packageApkVersion: String? = null) {
        if (!bundledZip.exists()) return

        // 1H-F21 (fix-audit-3 Lane F, 2026-12-02): key the extraction on
        // a SHA-256 content hash of the bundled zip, not its file size —
        // two different bundle contents with the same size used to leave
        // a stale extraction in place. A stored size value from an older
        // install mismatches the hash once and triggers one re-extraction.
        val currentHash = bundledZip.inputStream().use { input ->
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) digest.update(buffer, 0, read)
            digest.digest().joinToString("") { "%02x".format(it) }
        }
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)

        val bundleVerKey = prefs.getString(bundledVerKey, "")
        val downloadedVerKey = prefs.getString(downloadedVersionKey, "")

        val hashMismatch = if (packageApkVersion != null) downloadedVerKey != packageApkVersion else bundleVerKey != currentHash

        if (!targetDir.exists() || hashMismatch) {
            FileUtils.deleteQuietly(targetDir)
            targetDir.mkdirs()
            try {
                ZipUtils.unzip(bundledZip, targetDir)
                // 1H-F20: the extracted runtime binaries need their exec
                // bits (Android assets lose them on extraction).
                applyExecutablePermissions(targetDir)
                prefs.edit {
                    if (packageApkVersion != null) {
                        putString(downloadedVersionKey, packageApkVersion)
                    } else {
                        putString(bundledVerKey, currentHash)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun getDownloadedDir(context: Context) : File {
        val baseDir = File(context.noBackupFilesDir, RuntimeManager.BASENAME)
        return File(baseDir, "$downloadedPackagesRoot/$packageFolderName")
    }

    /**
     * Returns the location set by init, or resolves it directly if init failed or hasn't reached this package yet
     */
    fun getOrResolveLocation(context: Context): PackageLocation {
        if (!::location.isInitialized) {
            location = getLocation(context, File(context.noBackupFilesDir, RuntimeManager.BASENAME))
        }
        return location
    }

    fun getLocation(context: Context, baseDir: File): PackageLocation {
        //downloaded apk location
        var packageBinDir: String? = null
        if (apkPackage.isNotBlank()) {
            try {
                packageBinDir = context.packageManager.getApplicationInfo(apkPackage, 0).nativeLibraryDir
            } catch (e: Exception) {}
        }
        val downloadedBinDir = File(packageBinDir ?: "")
        val downloadedLDDir = getDownloadedDir(context)
        val downloadedExe = File(packageBinDir, "lib$executableName.so")

        //bundled location
        val bundledBinDir = File(context.applicationInfo.nativeLibraryDir)
        val bundledLDDir = File(File(baseDir, packagesRoot), packageFolderName)
        val bundledExe = File(bundledBinDir, "lib$executableName.so")

        val isPackageActive = downloadedExe.exists()
        val isBundleActive = bundledExe.exists()

        val finalExe: File
        val binDir: File
        val ldDir: File

        if (isPackageActive) {
            finalExe = downloadedExe
            binDir = downloadedBinDir
            ldDir = downloadedLDDir
        } else {
            finalExe = bundledExe
            binDir = bundledBinDir
            ldDir = bundledLDDir
        }

        return PackageLocation(
            binDir = binDir,
            ldDir = ldDir,
            executable = finalExe,
            isDownloaded = isPackageActive,
            isBundled = isBundleActive,
            isPackageActive || isBundleActive,
            canUninstall
        )
    }

    // DA-164: this downloads an executable APK from a GitHub release
    // asset URL and returns it with NO checksum or signature verification
    // anywhere in this vendored code — the package manager's signature
    // check is the only backstop, and only if the install goes through
    // it. Vendored reference bulk that Bawa never executes; do not copy
    // this download path into product code, and do not execute a
    // downloaded runtime without verifying it against a hash published
    // by the release author.
    @SuppressLint("UnspecifiedRegisterReceiverFlag", "Range")
    suspend fun downloadReleaseApk(release: PackageRelease, onProgress: (Long) -> Unit) : Result<File> {
        return withContext(Dispatchers.IO) {
            try {
                File(FileUtil.getDefaultApksPath()).mkdirs()
                // 1H-F19 (fix-audit-3 Lane F, 2026-12-02): sanitise the
                // version before using it in a file name — a version
                // containing a path separator would escape the APK dir.
                val safeVersion = release.version.replace(".", "").replace(Regex("[^A-Za-z0-9_-]"), "_")
                val tempApk = File(FileUtil.getDefaultApksPath(), "${packageFolderName}_${safeVersion}.apk")
                tempApk.delete()

                // 1H-F16 (fix-audit-3 Lane F, 2026-12-02): a release with
                // no asset for this architecture has nothing to download.
                val downloadUrl = release.assets.firstOrNull()?.browser_download_url
                    ?: return@withContext Result.failure(Throwable("No downloadable asset for this architecture in release ${release.tag_name}"))
                val request = Request.Builder()
                    .url(downloadUrl)
                    .build()

                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).mkdirs()
                val response = sharedClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Throwable(response.body.string()))
                }

                val body = response.body
                val totalBytes = body.contentLength()
                var bytesDownloaded = 0L

                body.byteStream().use { inputStream ->
                    tempApk.outputStream().use { outputStream ->
                        val buffer = ByteArray(8192)
                        var bytesRead: Int

                        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                            if (!isActive) throw CancellationException("Download cancelled by user")

                            outputStream.write(buffer, 0, bytesRead)
                            bytesDownloaded += bytesRead
                            // 1H-F18 (fix-audit-3 Lane F, 2026-12-02): a
                            // server that omits the length reports -1
                            // (progress would go negative) and a zero
                            // length would throw ArithmeticException.
                            // Only report progress when the length is known.
                            if (totalBytes > 0) {
                                val progress = ((bytesDownloaded * 100) / totalBytes)
                                onProgress(progress)
                            }
                        }
                    }
                }

                Result.success(tempApk)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun uninstallDownloadedRuntimeDir(context: Context): Result<Unit> {
        return kotlin.runCatching {
            val runtimeDir = getDownloadedDir(context)

            if (runtimeDir.exists()) {
                val deleted = runtimeDir.deleteRecursively()
                if (!deleted) {
                    throw Exception("Failed to delete runtime directory at ${runtimeDir.path}")
                }
            }

            Result.success(Unit)
        }.getOrElse {
            Result.failure(it)
        }
    }

    private fun applyExecutablePermissions(file: File) {
        Runtime.getRuntime().exec(arrayOf("chmod", "-R", "755", file.absolutePath)).waitFor()
    }

    private fun saveState(context: Context, version: String) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit {
            putString(downloadedVersionKey, version)
        }
    }

    suspend fun getReleases() : Result<List<PackageRelease>> {
        if (githubRepo.isEmpty()) return Result.success(listOf())

        val request = Request.Builder()
            .url("https://api.github.com/repos/${githubRepo}/releases")
            .build()

        return withContext(Dispatchers.IO) {
            try {
                val response = sharedClient.newCall(request).execute()
                val jsonString = response.body.string()
                val json = Json { ignoreUnknownKeys = true }
                if (response.isSuccessful && jsonString.isNotEmpty()) {
                    val supportedArch = getArchSuffix()

                    val releases = json.decodeFromString<List<PackageRelease>>(jsonString)
                        .filter {
                            it.tag_name.contains(githubPackageName)
                        }
                        .onEach {
                            // e.g. nodejs-1.0.0-arm64-v8a
                            it.version = it.tag_name.split("-")[1]
                            it.assets = it.assets.filter { a -> a.name.contains(supportedArch) }
                            // 1H-F16 (fix-audit-3 Lane F, 2026-12-02): the
                            // arch filter can empty the asset list; first()
                            // threw and failed the whole release check.
                            it.downloadSize = it.assets.firstOrNull()?.size ?: 0L
                            it.isInstalled = downloadedVersion == "v${it.version}"
                            it.isBundled = location.isBundled && bundledVersion == "v${it.version}"

                            // 1H-F17 (fix-audit-3 Lane F, 2026-12-02): a
                            // non-numeric version (e.g. a beta tag) used to
                            // throw and fail the whole release check.
                            val bundledRaw = (bundledVersion ?: "0").ifEmpty{ "0" }.replace("[v.]".toRegex(), "").toIntOrNull() ?: 0
                            val downloadedRaw = (downloadedVersion ?: "0").ifEmpty{ "0" }.replace("[v.]".toRegex(), "").toIntOrNull() ?: 0

                            val latestVersion = bundledRaw.coerceAtLeast(downloadedRaw)
                            it.oldVersion = latestVersion > (it.version.replace(".", "").toIntOrNull() ?: 0)
                        }
                        // 1H-F16: drop releases with no asset for this
                        // architecture instead of failing the whole call.
                        .filter { it.assets.isNotEmpty() }

                    Result.success(releases)
                } else {
                    Result.failure(Throwable(JSONObject(jsonString).getString("message")))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun getDownloadedPackageAppVersion(context: Context): String? {
        if (apkPackage.isBlank()) return null
        return try {
            val packageManager = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val info = packageManager.getPackageInfo(apkPackage, PackageManager.PackageInfoFlags.of(0))
                "v${info.versionName}"
            } else {
                @Suppress("DEPRECATION")
                val info = packageManager.getPackageInfo(apkPackage, 0)
                "v${info.versionName}"
            }
        } catch (e: PackageManager.NameNotFoundException) {
            null // Package not installed
        }
    }

    fun isPackageAppInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(apkPackage, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }


    fun getArchSuffix(): String {
        val abi = Build.SUPPORTED_ABIS[0]
        return when {
            abi.startsWith("arm64") -> "arm64-v8a"
            abi.startsWith("armeabi") -> "armeabi-v7a"
            abi.startsWith("x86_64") -> "x86_64"
            else -> "arm64-v8a"
        }
    }
}