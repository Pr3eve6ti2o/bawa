package com.bawa.wallet.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import java.io.File

/**
 * S6-2: the Android side of device trust — collects the local
 * signals [DeviceTrustPolicy] judges. Every check is a local
 * file / Build-field / package-presence probe: no network, no
 * backend, no Play Integrity token (see the policy's header
 * for why that is out of scope rather than faked).
 *
 * Package-presence checks rely on the <queries> declarations
 * in AndroidManifest.xml — without them Android 11+ package
 * visibility would make every root-manager lookup silently
 * answer "absent", a false OK this probe refuses to risk:
 * the file-path checks below cover the same managers from a
 * second direction.
 */
/**
 * DEEP-FIX (DL-059): a process-lifetime memoizer for the
 * probe's STABLE legs. Double-checked, synchronized on
 * first compute; every later read is a volatile read.
 * JVM-pinned by DeviceTrustCacheTest.
 */
internal class StableSignalCache<T>(private val compute: () -> T) {
    @Volatile
    private var cached: T? = null

    fun get(): T = cached ?: synchronized(this) {
        cached ?: compute().also { cached = it }
    }
}

object DeviceTrustProbe {

    private val SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/su",
        "/system/bin/.ext/.su",
        "/system/usr/we-need-root/su",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
    )

    private val ROOT_MANAGER_PACKAGES = listOf(
        "com.topjohnwu.magisk",
        "eu.chainfire.supersu",
        "com.noshufou.android.su",
        "com.koushikdutta.superuser",
        "me.phh.superuser",
    )

    private val ROOT_MANAGER_PATHS = listOf(
        "/data/adb/magisk",
        "/data/adb/modules",
        "/sbin/.magisk",
    )

    // DEEP-FIX (DL-059): the expensive legs (12+ file checks,
    // the SELinux read, 5 package queries, the emulator pipe
    // checks) are device-stable within a process lifetime and
    // are computed ONCE, then cached. The volatile leg — the
    // debugger check — is read live on every collect(), and
    // the signing-time re-check in requireSignable still runs
    // collect() and re-judges the full signal set every time:
    // same signals, same verdict logic, only the cost moved.
    @Volatile
    private var stableCache: StableSignalCache<DeviceTrustSignals>? = null

    fun collect(context: Context): DeviceTrustSignals {
        val cache = stableCache ?: synchronized(this) {
            stableCache ?: StableSignalCache { collectStable(context) }
                .also { stableCache = it }
        }
        return cache.get().copy(
            debuggerAttached = Debug.isDebuggerConnected() || Debug.waitingForDebugger(),
        )
    }

    @Suppress("DEPRECATION")
    private fun collectStable(context: Context): DeviceTrustSignals {
        val su = SU_PATHS.any { File(it).exists() }
        val managerPackage = ROOT_MANAGER_PACKAGES.any { pkg ->
            try {
                context.packageManager.getPackageInfo(pkg, 0)
                true
            } catch (e: Exception) {
                false
            }
        }
        val manager = managerPackage || ROOT_MANAGER_PATHS.any { File(it).exists() }
        val selinuxPermissive = try {
            File("/sys/fs/selinux/enforce").readText().trim() == "0"
        } catch (e: java.io.IOException) {
            // B10: unreadable node; plain false preserved.
            false
        } catch (e: SecurityException) {
            // An unreadable node is not evidence either way.
            false
        }
        return DeviceTrustSignals(
            suBinaryFound = su,
            rootManagerFound = manager,
            selinuxPermissive = selinuxPermissive,
            testKeysBuild = Build.TAGS?.contains("test-keys") == true,
            emulator = looksLikeEmulator(),
            // Placeholder — collect() overwrites this leg live.
            debuggerAttached = false,
            debuggableBuild = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )
    }

    /** The standard Build-field heuristics, plus the
     *  emulator's device pipes. Any one is enough — this is a
     *  WARN-only signal whose job is also to arm the policy's
     *  emulator cap, so it errs toward detecting. */
    private fun looksLikeEmulator(): Boolean {
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val model = Build.MODEL.orEmpty()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        return fingerprint.startsWith("generic") ||
            fingerprint.startsWith("unknown") ||
            fingerprint.contains("emulator") ||
            fingerprint.contains("sdk_gphone") ||
            model.contains("Emulator") ||
            model.contains("Android SDK") ||
            model.contains("sdk_gphone") ||
            manufacturer.contains("Genymotion") ||
            hardware in setOf("goldfish", "ranchu", "vbox86", "vbox86p") ||
            product.contains("sdk") && product.contains("emulator") ||
            product.startsWith("sdk_gphone") ||
            File("/dev/qemu_pipe").exists() ||
            File("/dev/goldfish_pipe").exists()
    }
}
