package com.github.libretube.ui.preferences

import android.os.Bundle
import androidx.navigation.fragment.findNavController
import androidx.preference.Preference
import com.github.libretube.R
import com.github.libretube.ui.base.BasePreferenceFragment

class MainSettings : BasePreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings, rootKey)

        // update check and crashlog live on the About page now
        listOf(
            "general" to R.id.action_global_generalSettings,
            "appearance" to R.id.action_global_appearanceSettings,
            "player" to R.id.action_global_playerSettings,
            "sponsorblock" to R.id.action_global_sponsorBlockSettings,
            "notifications" to R.id.action_global_notificationSettings,
            "account" to R.id.action_global_instanceSettings,
            "backup_restore" to R.id.action_global_backupRestoreSettings,
            "about" to R.id.action_global_aboutSettings
        ).forEach { (preferenceKey, actionId) ->
            findPreference<Preference>(preferenceKey)?.setOnPreferenceClickListener { _ ->
                findNavController().navigate(actionId)
                true
            }
        }
    }
}
