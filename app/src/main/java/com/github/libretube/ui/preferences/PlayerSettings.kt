package com.github.libretube.ui.preferences

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import java.text.DecimalFormat
import androidx.navigation.fragment.findNavController
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.github.libretube.R
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.helpers.LocaleHelper
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.util.DefaultQuality
import com.github.libretube.ui.base.BasePreferenceFragment

class PlayerSettings : BasePreferenceFragment() {
    private companion object {
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    }

    override fun onResume() {
        super.onResume()
        // the Audio/Video page can change the stored qualities
        findPreference<ListPreference>(PreferenceKeys.DEFAULT_RESOLUTION)?.let {
            it.summaryProvider = it.summaryProvider
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.player_settings, rootKey)

        setupTopRows()

        findPreference<Preference>("audio_video")?.setOnPreferenceClickListener {
            findNavController().navigate(R.id.action_global_audioVideoSettings)
            true
        }

        val defaultSubtitle = findPreference<ListPreference>(PreferenceKeys.DEFAULT_SUBTITLE)
        defaultSubtitle?.let { setupSubtitlePref(it) }

        val captionSettings = findPreference<Preference>(PreferenceKeys.CAPTION_SETTINGS)
        captionSettings?.setOnPreferenceClickListener {
            try {
                val captionSettingsIntent = Intent(Settings.ACTION_CAPTIONING_SETTINGS)
                startActivity(captionSettingsIntent)
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(activity, R.string.error, Toast.LENGTH_SHORT).show()
            }
            true
        }

        val alternativePipControls =
            findPreference<SwitchPreferenceCompat>(PreferenceKeys.ALTERNATIVE_PIP_CONTROLS)
    }

    /** "Chất lượng mặc định" and "Tốc độ phát": the same values as the playback options sheet (spec 4.1). */
    private fun setupTopRows() {
        // one row sets all four stored values (wifi/mobile x fullscreen/inline); the detailed
        // choices stay in Audio/Video and show up here as "custom" when they differ
        findPreference<ListPreference>(PreferenceKeys.DEFAULT_RESOLUTION)?.let { quality ->
            quality.summaryProvider = Preference.SummaryProvider<ListPreference> { pref ->
                val common = DefaultQuality.commonValue(
                    DefaultQuality.KEYS.map { PreferenceHelper.getString(it, "") }
                )
                if (common == null) {
                    getString(R.string.quality_mixed)
                } else {
                    pref.entries.getOrNull(pref.entryValues.indexOf(common)) ?: common
                }
            }
            quality.setOnPreferenceChangeListener { pref, newValue ->
                DefaultQuality.valuesToWrite(newValue.toString()).forEach { (key, value) ->
                    PreferenceHelper.putString(key, value)
                }
                // the summary reads the four keys, so re-evaluate it
                pref.summaryProvider = pref.summaryProvider
                true
            }
        }

        findPreference<ListPreference>(PreferenceKeys.PLAYBACK_SPEED)?.let { speed ->
            val format = DecimalFormat("0.##")
            // same format as PlaybackOptionsSheet stores ("1.0", "2.0", "1.25")
            speed.entryValues = SPEEDS.map { it.toString() }.toTypedArray()
            speed.value?.toFloatOrNull()?.let { stored ->
                SPEEDS.firstOrNull { it == stored }?.let { speed.value = it.toString() }
            }
            speed.entries = SPEEDS.map { "${format.format(it)}×" }.toTypedArray()
            speed.summaryProvider = Preference.SummaryProvider<ListPreference> {
                it.entry ?: it.value?.toFloatOrNull()?.let { value -> "${format.format(value)}×" }
            }
        }
    }

    private fun setupSubtitlePref(preference: ListPreference) {
        val locales = LocaleHelper.getAvailableLocales()
        val localeNames = locales.map { it.name }
            .toMutableList()
        localeNames.add(0, requireContext().getString(R.string.none))

        val localeCodes = locales.map { it.code }
            .toMutableList()
        localeCodes.add(0, "")

        preference.entries = localeNames.toTypedArray()
        preference.entryValues = localeCodes.toTypedArray()
        preference.summaryProvider =
            Preference.SummaryProvider<ListPreference> {
                it.entry
            }
    }
}
