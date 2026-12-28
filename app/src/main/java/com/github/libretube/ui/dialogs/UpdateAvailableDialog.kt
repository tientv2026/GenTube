package com.github.libretube.ui.dialogs

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import androidx.core.net.toUri
import androidx.fragment.app.DialogFragment
import com.github.libretube.R
import com.github.libretube.constants.IntentData.appUpdateApkUrl
import com.github.libretube.constants.IntentData.appUpdateChangelog
import com.github.libretube.constants.IntentData.appUpdateURL
import com.github.libretube.constants.IntentData.appUpdateVersion
import com.github.libretube.util.AppUpdateDownloader
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class UpdateAvailableDialog : DialogFragment() {
    private var changelog: String? = null
    private var releaseUrl: String? = null
    private var apkUrl: String? = null
    private var version: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.run {
            changelog = getString(appUpdateChangelog)
            releaseUrl = getString(appUpdateURL)
            apkUrl = getString(appUpdateApkUrl)
            version = getString(appUpdateVersion)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.update_available)
            .setMessage(changelog)
            .setPositiveButton(R.string.update_install) { _, _ ->
                val apk = apkUrl
                if (apk != null) {
                    // download here and open Android's install screen
                    AppUpdateDownloader.start(requireContext(), apk, version.orEmpty())
                } else {
                    // a release without an APK: show its page instead
                    releaseUrl?.let { startActivity(Intent(Intent.ACTION_VIEW, it.toUri())) }
                }
            }
            .setNegativeButton(R.string.tooltip_dismiss, null)
            .setCancelable(false)
            .show()
    }
}
