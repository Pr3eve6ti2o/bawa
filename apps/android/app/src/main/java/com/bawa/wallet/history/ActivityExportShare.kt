package com.bawa.wallet.history

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Android side of G19's [ActivityExport]: mirrors [CsvExportShare]
 * — write the pure builder's output to the app's cache and hand it
 * to the system share sheet through the app's FileProvider. It
 * shares S4's FileProvider-exposed cache directory (the provider
 * config names that root) but uses its own file name, so the two
 * paths never overwrite each other.
 */
object ActivityExportShare {
    const val DIRECTORY_NAME = CsvExportShare.DIRECTORY_NAME
    const val FILE_NAME = "bawa-wallet-activity.csv"

    fun cacheFile(context: Context): File =
        File(File(context.cacheDir, DIRECTORY_NAME), FILE_NAME)

    fun writeToCache(context: Context, csv: String): File {
        val file = cacheFile(context)
        file.parentFile?.mkdirs()
        file.writeText(csv, Charsets.UTF_8)
        return file
    }

    fun share(context: Context, csv: String) {
        val file = writeToCache(context, csv)
        val uri = FileProvider.getUriForFile(context, CsvExportShare.authority(context), file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Bawa wallet activity export")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Export activity").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }
}
