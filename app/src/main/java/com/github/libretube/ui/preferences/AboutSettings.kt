package com.github.libretube.ui.preferences

import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import androidx.core.text.HtmlCompat
import androidx.core.text.parseAsHtml
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.BuildConfig
import com.github.libretube.R
import com.github.libretube.helpers.ClipboardHelper
import com.github.libretube.helpers.IntentHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.constants.AppLinks
import com.github.libretube.ui.base.BasePreferenceFragment
import com.github.libretube.ui.dialogs.ErrorDialog
import com.github.libretube.util.UpdateChecker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Spec 9 "Giới thiệu": header (logo, name, three lines) + the old About links, update check and crashlog. */
class AboutSettings : BasePreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.about_settings, rootKey)

        val update = findPreference<Preference>("update")
        update?.summary = "v${BuildConfig.VERSION_NAME}"
        update?.setOnPreferenceClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                UpdateChecker(requireContext()).checkUpdate(true)
            }
            true
        }

        val crashlog = findPreference<Preference>("crashlog")
        crashlog?.isVisible = PreferenceHelper.getErrorLog().isNotEmpty() && BuildConfig.DEBUG
        crashlog?.setOnPreferenceClickListener {
            ErrorDialog().show(childFragmentManager, null)
            crashlog.isVisible = false
            true
        }

        mapOf(
            "about_donate" to AppLinks.DONATE_URL,
            "about_website" to AppLinks.WEBSITE_URL,
            "about_github" to AppLinks.GITHUB_URL
        ).forEach { (key, link) ->
            findPreference<Preference>(key)?.setOnPreferenceClickListener {
                IntentHelper.openLinkFromHref(requireContext(), parentFragmentManager, link)
                true
            }
        }

        findPreference<Preference>("about_license")?.setOnPreferenceClickListener {
            showLicense()
            true
        }
        findPreference<Preference>("about_device")?.setOnPreferenceClickListener {
            showDeviceInfo()
            true
        }
    }

    private fun showLicense() {
        val licenseHtml = requireContext().assets.open("gpl3.html")
            .bufferedReader()
            .use { it.readText() }
            .parseAsHtml(HtmlCompat.FROM_HTML_SEPARATOR_LINE_BREAK_PARAGRAPH)

        MaterialAlertDialogBuilder(requireContext())
            .setPositiveButton(getString(R.string.okay)) { _, _ -> }
            .setMessage(licenseHtml)
            .show()
    }

    private fun showDeviceInfo() {
        val metrics = Resources.getSystem().displayMetrics

        val text = "GenTube: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Manufacturer: ${Build.MANUFACTURER}\n" +
            "Board: ${Build.BOARD}\n" +
            "Arch: ${Build.SUPPORTED_ABIS[0]}\n" +
            "Android SDK: ${Build.VERSION.SDK_INT}\n" +
            "OS: Android ${Build.VERSION.RELEASE}\n" +
            "Display: ${metrics.widthPixels}x${metrics.heightPixels}\n" +
            "Font scale: ${Resources.getSystem().configuration.fontScale}"

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.device_info)
            .setMessage(text)
            .setNegativeButton(R.string.copy_tooltip) { _, _ ->
                ClipboardHelper.save(requireContext(), text = text)
            }
            .setPositiveButton(R.string.okay, null)
            .show()
    }

    private val longClickLinks = mapOf(
        "about_donate" to AppLinks.DONATE_URL,
        "about_website" to AppLinks.WEBSITE_URL,
        "about_github" to AppLinks.GITHUB_URL,
        "about_license" to AppLinks.LICENSE_URL
    )

    // long press on a link row: copy it and offer to open it (old About page behaviour)
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        return object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val link = longClickLinks[getItem(position)?.key]
                if (link == null) {
                    holder.itemView.setOnLongClickListener(null)
                    holder.itemView.isLongClickable = false
                } else {
                    holder.itemView.setOnLongClickListener {
                        copyLink(link)
                        true
                    }
                }
            }
        }
    }

    private fun copyLink(link: String) {
        ClipboardHelper.save(requireContext(), text = link)
        Snackbar.make(requireView(), R.string.copied_to_clipboard, Snackbar.LENGTH_LONG)
            .setAction(R.string.open_copied) {
                IntentHelper.openLinkFromHref(requireContext(), parentFragmentManager, link)
            }
            .setAnimationMode(Snackbar.ANIMATION_MODE_FADE)
            .show()
    }
}
