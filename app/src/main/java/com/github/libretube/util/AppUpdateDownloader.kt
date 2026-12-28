package com.github.libretube.util

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.github.libretube.R
import com.github.libretube.extensions.toastFromMainThread
import java.io.File

/**
 * Downloads the APK of a new GenTube with the system downloader (progress shows in the
 * notification bar, survives leaving the app), then opens Android's install screen.
 * The first time, Android asks to allow GenTube to install apps; the install screen goes on after.
 */
object AppUpdateDownloader {
    private const val FILE_NAME = "GenTube-update.apk"
    private const val APK_TYPE = "application/vnd.android.package-archive"

    fun start(context: Context, apkUrl: String, version: String) {
        val app = context.applicationContext
        val downloads = app.getSystemService<DownloadManager>()
        if (downloads == null) {
            openInBrowser(app, apkUrl)
            return
        }
        // an older update left behind would make the new file "GenTube-update-1.apk"
        app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, FILE_NAME).delete() }

        val request = DownloadManager.Request(apkUrl.toUri())
            .setTitle(app.getString(R.string.update_download_title, version))
            .setMimeType(APK_TYPE)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, FILE_NAME)
        val id = runCatching { downloads.enqueue(request) }.getOrElse {
            Log.e("AppUpdateDownloader", "enqueue failed", it)
            openInBrowser(app, apkUrl)
            return
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                runCatching { app.unregisterReceiver(this) }
                val apk = if (succeeded(downloads, id)) downloads.getUriForDownloadedFile(id) else null
                if (apk == null) {
                    app.toastFromMainThread(R.string.update_download_failed)
                    return
                }
                install(app, apk)
            }
        }
        // the "download complete" broadcast comes from the downloads app, not from Android itself
        ContextCompat.registerReceiver(
            app,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        app.toastFromMainThread(R.string.update_downloading)
    }

    private fun succeeded(downloads: DownloadManager, id: Long): Boolean {
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return false
            val column = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            return column >= 0 && cursor.getInt(column) == DownloadManager.STATUS_SUCCESSFUL
        }
        return false
    }

    private fun install(context: Context, apk: Uri) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apk, APK_TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            Log.e("AppUpdateDownloader", "install screen failed", it)
            context.toastFromMainThread(R.string.update_download_failed)
        }
    }

    private fun openInBrowser(context: Context, url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
