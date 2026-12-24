package com.bawa.wallet.history

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Android side of S4: write the pure [CsvExport] output to the
 * app's cache and hand it to the system share sheet.
 *
 * The file lives only under `cacheDir/history_exports/` and is
 * exposed through the app's FileProvider — no broad file access,
 * no backend, and no copy kept anywhere else by the app.
 */
object CsvExportShare {
    const val AUTHORITY_SUFFIX = ".fileprovider"
    const val DIRECTORY_NAME = "history_exports"
    const val FILE_NAME = "bawa-wallet-history.csv"

    fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX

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
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Bawa wallet transaction history")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Export CSV").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }

    fun shareHistory(
        context: Context,
        items: List<HistoryItem>,
        exportContext: HistoryCsvContext,
    ) {
        share(context, CsvExport.build(items, exportContext))
    }
}
