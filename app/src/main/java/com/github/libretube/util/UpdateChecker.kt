package com.github.libretube.util

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.fragment.app.FragmentActivity
import com.github.libretube.BuildConfig
import com.github.libretube.R
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.constants.IntentData.appUpdateApkUrl
import com.github.libretube.constants.IntentData.appUpdateChangelog
import com.github.libretube.constants.IntentData.appUpdateURL
import com.github.libretube.constants.IntentData.appUpdateVersion
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.extensions.TAG
import com.github.libretube.extensions.toastFromMainDispatcher
import com.github.libretube.ui.dialogs.UpdateAvailableDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class UpdateChecker(private val context: Context) {
    /** The automatic check: at most once a day, see [UpdateRules.isCheckDue]. */
    suspend fun checkUpdateIfDue() {
        val now = System.currentTimeMillis()
        val last = PreferenceHelper.getLong(PreferenceKeys.LAST_UPDATE_CHECK, 0L)
        if (!UpdateRules.isCheckDue(last, now)) return
        if (checkUpdate(false)) PreferenceHelper.putLong(PreferenceKeys.LAST_UPDATE_CHECK, now)
    }

    /** Returns whether GitHub answered. */
    suspend fun checkUpdate(isManualCheck: Boolean = false): Boolean {
        try {
            val response = RetrofitInstance.externalApi.getLatestRelease()
            // the release name is "GenTube 32.2", the app's version name "32.1"
            if (UpdateRules.isNewer(response.name, BuildConfig.VERSION_NAME)) {
                withContext(Dispatchers.Main) {
                    showUpdateAvailableDialog(
                        response.body,
                        response.htmlUrl,
                        UpdateRules.apkUrl(response.assets),
                        response.name
                    )
                }
                Log.i(TAG(), response.toString())
            } else if (isManualCheck) {
                context.toastFromMainDispatcher(R.string.app_uptodate)
            }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            if (isManualCheck) context.toastFromMainDispatcher(R.string.update_check_failed)
            return false
        }
    }

    private fun showUpdateAvailableDialog(
        changelog: String,
        url: String,
        apkUrl: String?,
        version: String
    ) {
        val dialog = UpdateAvailableDialog()
        val args =
            Bundle().apply {
                putString(appUpdateChangelog, sanitizeChangelog(changelog))
                putString(appUpdateURL, url)
                putString(appUpdateApkUrl, apkUrl)
                putString(appUpdateVersion, version)
            }
        dialog.arguments = args
        val fragmentManager = (context as? FragmentActivity)?.supportFragmentManager
        fragmentManager?.let {
            dialog.show(it, UpdateAvailableDialog::class.java.simpleName)
        }
    }

    private fun sanitizeChangelog(changelog: String): String {
        return UpdateRules.notesForApp(changelog).substringBeforeLast("**Full Changelog**")
            .replace(Regex("in https://github\\.com/\\S+"), "")
            .lines().joinToString("\n") { line ->
                if (line.startsWith("##")) line.uppercase(Locale.ROOT) + " :" else line
            }
            .replace("## ", "")
            .replace(">", "")
            .replace("*", "•")
            .lines()
            .joinToString("\n") { it.trim() }
    }
}
