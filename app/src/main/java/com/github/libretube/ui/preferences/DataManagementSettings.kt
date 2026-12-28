package com.github.libretube.ui.preferences

import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.github.libretube.R
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.constants.IntentData
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.db.DatabaseHolder.Database
import com.github.libretube.enums.SyncServerType
import com.github.libretube.sync.SyncEngine
import com.github.libretube.sync.SyncSession
import com.github.libretube.sync.shouldShowNeedsLogin
import com.github.libretube.extensions.toastFromMainThread
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.base.BasePreferenceFragment
import com.github.libretube.ui.dialogs.DeleteAccountDialog
import com.github.libretube.ui.dialogs.LoginDialog
import com.github.libretube.util.parseServerUrl
import com.github.libretube.util.toSyncServerValue
import com.github.libretube.ui.dialogs.LogoutDialog
import com.github.libretube.ui.dialogs.SelectInstanceDialog
import com.github.libretube.ui.sheets.ConnectAccountSheet
import com.github.libretube.util.StorageAction
import com.github.libretube.util.StorageChoice
import com.github.libretube.util.storageActionFor
import com.github.libretube.util.selectionAfterClose
import com.github.libretube.util.shouldRefreshOnFragmentGone
import com.github.libretube.util.storageChoiceOf
import com.github.libretube.util.syncServerValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class DataManagementSettings : BasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.account_settings, rootKey)

        val authInstance = findPreference<ListPreference>(PreferenceKeys.AUTH_INSTANCE)!!

        authInstance.summaryProvider = Preference.SummaryProvider<ListPreference> { preference ->
            preference.value
        }

        authInstance.setOnPreferenceChangeListener { _, _ ->
            RetrofitInstance.apiLazyMgr.reset()
            logoutAndUpdateUI(true)
            true
        }

        findPreference<Preference>(PreferenceKeys.DELETE_ACCOUNT)?.let { row ->
            row.title = SpannableString(row.title).apply {
                setSpan(
                    ForegroundColorSpan(requireContext().getColor(R.color.destructive_text)),
                    0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        val login = findPreference<Preference>(PreferenceKeys.LOGIN_REGISTER)
        val logout = findPreference<Preference>(PreferenceKeys.LOGOUT)
        val deleteAccount = findPreference<Preference>(PreferenceKeys.DELETE_ACCOUNT)

        childFragmentManager.setFragmentResultListener(
            INSTANCE_DIALOG_REQUEST_KEY,
            this
        ) { _, resultBundle ->
            val isLoggedIn = resultBundle.getBoolean(IntentData.loginTask)
            val isLoggedOut = resultBundle.getBoolean(IntentData.logoutTask)
            if (isLoggedIn) {
                toggleAuthAccountActionsUI(true)
                syncCards()
            } else if (isLoggedOut) {
                // signed out or account deleted: the data now lives only on this device
                logoutAndUpdateUI(true)
                PreferenceHelper.putString(PreferenceKeys.SYNC_SERVER_TYPE, syncServerValue(StorageChoice.LOCAL))
                RetrofitInstance.apiLazyMgr.reset()
                refreshStorageUI()
            }
        }

        // "Cần đăng nhập lại": tapping the row signs in again to the same server and account; the
        // kept queue of that owner is sent after SyncEngine.onLoggedIn() (called by the sheet)
        findPreference<Preference>("account_status")?.setOnPreferenceClickListener {
            if (needsLoginShown) {
                ConnectAccountSheet
                    .newInstance(false, RetrofitInstance.libretubeSyncServerUrl, false, PreferenceHelper.getUsername())
                    .show(childFragmentManager)
            }
            true
        }

        login?.setOnPreferenceClickListener {
            LoginDialog().show(childFragmentManager, LoginDialog::class.java.name)
            true
        }

        logout?.setOnPreferenceClickListener {
            LogoutDialog().show(childFragmentManager, LogoutDialog::class.java.name)
            true
        }

        deleteAccount?.setOnPreferenceClickListener {
            DeleteAccountDialog()
                .show(childFragmentManager, DeleteAccountDialog::class.java.name)
            true
        }

        val libretubeSyncServerInstance = findPreference<EditTextPreference>(PreferenceKeys.LIBRETUBE_SYNC_SERVER_URL)!!

        storagePref = findPreference(PreferenceKeys.SYNC_SERVER_TYPE)!!
        storagePref.onChoiceClicked = ::onStorageChoiceClicked
        refreshStorageUI()

        // Whatever the user tried (cancelled dialog, failed connection), the cards go back to
        // where the data really lives; a successful connection already stored the new type.
        childFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentDestroyed(fm: FragmentManager, f: Fragment) {
                    // rotation destroys the children too; that is not a cancel
                    if (!shouldRefreshOnFragmentGone(f.isRemoving)) return
                    if (f is SelectInstanceDialog && pipedInstancePicked) {
                        pipedInstancePicked = false
                        return
                    }
                    if (f is SelectInstanceDialog || f is ConnectAccountSheet || f is LogoutDialog) {
                        refreshStorageUI()
                    }
                }
            },
            false
        )

        childFragmentManager.setFragmentResultListener(ConnectAccountSheet.RESULT_KEY, this) { _, bundle ->
            if (bundle.getBoolean(ConnectAccountSheet.EXTRA_CONNECTED)) {
                RetrofitInstance.apiLazyMgr.reset()
                refreshStorageUI()
            }
        }

        libretubeSyncServerInstance.setOnPreferenceChangeListener { _, newValue ->
            val url = parseServerUrl(newValue.toString())
            if (url == null) {
                context?.toastFromMainThread(R.string.invalid_url)
                return@setOnPreferenceChangeListener false
            }

            val normalized = url.toSyncServerValue()
            if (normalized == RetrofitInstance.libretubeSyncServerUrl.trimEnd('/') + "/") {
                return@setOnPreferenceChangeListener false
            }
            logoutAndUpdateUI(true)
            libretubeSyncServerInstance.text = normalized
            RetrofitInstance.apiLazyMgr.reset()
            false // The normalized URL is already persisted.
        }

        // clear search history when history is disabled
        val searchHistory = findPreference<Preference>(PreferenceKeys.SEARCH_HISTORY_TOGGLE)
        searchHistory?.onPreferenceChangeListener = { _, newValue ->
            if (!(newValue as Boolean)) {
                lifecycleScope.launch(Dispatchers.IO) { Database.searchHistoryDao().deleteAll() }
            }
            true
        }
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference.key == PreferenceKeys.AUTH_INSTANCE) {
            showInstanceSelectionDialog(preference as ListPreference)
        } else {
            super.onDisplayPreferenceDialog(preference)
        }
    }

    override fun onDestroy() {
        @Suppress("DEPRECATION")
        if (UserDataRepositoryHelper.userDataRepository.requiresLogin && PreferenceHelper.getToken().isEmpty()) {
            context?.toastFromMainThread(R.string.missing_auth_falling_back)
            PreferenceHelper.putString(PreferenceKeys.SYNC_SERVER_TYPE, SyncServerType.NONE.name.lowercase())
        }

        super.onDestroy()
    }

    private fun showInstanceSelectionDialog(preference: ListPreference) {
        SelectInstanceDialog()
            .apply {
                arguments = bundleOf(
                    SelectInstanceDialog.SELECT_INSTANCE_TITLE_EXTRA to getString(R.string.auth_instance),
                    SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA to preference.value
                )
            }
            .show(childFragmentManager, null)
        childFragmentManager.setFragmentResultListener(
            SelectInstanceDialog.SELECT_INSTANCE_RESULT_KEY,
            this
        ) { _, bundle ->
            val apiUrl =
                bundle.getString(SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA)
            if (apiUrl != null && apiUrl != preference.value && preference.callChangeListener(apiUrl)) {
                preference.value = apiUrl
                resetForNewInstance()
            }
            childFragmentManager.clearFragmentResultListener(SelectInstanceDialog.SELECT_INSTANCE_RESULT_KEY)
        }
    }

    private lateinit var storagePref: StorageChoicePreference
    private var needsLoginJob: Job? = null
    private var needsLoginShown = false
    private var pipedInstancePicked = false

    private fun storedSyncType() = PreferenceHelper.getString(PreferenceKeys.SYNC_SERVER_TYPE, "none")

    private fun currentStorage() =
        storageChoiceOf(storedSyncType(), PreferenceHelper.getToken().isNotBlank())

    /** Cards back to the real place (tapped cards are only trials). */
    private fun syncCards() {
        if (!::storagePref.isInitialized) return
        storagePref.selected = selectionAfterClose(
            storagePref.selected, storedSyncType(), PreferenceHelper.getToken().isNotBlank()
        )
    }

    /** Cards, account rows and address rows from the real stored state. */
    private fun refreshStorageUI() {
        if (!::storagePref.isInitialized) return
        syncCards()
        toggleAuthAccountActionsUI(storedSyncType() != syncServerValue(StorageChoice.LOCAL))
    }

    private fun onStorageChoiceClicked(picked: StorageChoice) {
        val current = currentStorage()
        when (storageActionFor(current, picked)) {
            StorageAction.STAY, StorageAction.USE_LOCAL -> storagePref.selected = current
            StorageAction.CONFIRM_LOGOUT -> {
                storagePref.selected = picked
                LogoutDialog().show(childFragmentManager, LogoutDialog::class.java.name)
            }
            StorageAction.CONNECT_GENTUBE -> {
                storagePref.selected = picked
                ConnectAccountSheet
                    .newInstance(false, RetrofitInstance.libretubeSyncServerUrl, true)
                    .show(childFragmentManager)
            }
            StorageAction.CONNECT_PIPED -> {
                storagePref.selected = picked
                pipedInstancePicked = false
                SelectInstanceDialog()
                    .apply {
                        arguments = bundleOf(
                            SelectInstanceDialog.SELECT_INSTANCE_TITLE_EXTRA to getString(R.string.auth_instance),
                            SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA to
                                PreferenceHelper.getString(PreferenceKeys.AUTH_INSTANCE, "")
                        )
                    }
                    .show(childFragmentManager, null)
                childFragmentManager.setFragmentResultListener(
                    SelectInstanceDialog.SELECT_INSTANCE_RESULT_KEY,
                    this
                ) { _, bundle ->
                    childFragmentManager.clearFragmentResultListener(SelectInstanceDialog.SELECT_INSTANCE_RESULT_KEY)
                    val apiUrl = bundle.getString(
                        SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA
                    ) ?: return@setFragmentResultListener
                    pipedInstancePicked = true
                    // nothing is stored yet: the sheet persists instance, type and token after connecting
                    ConnectAccountSheet.newInstance(true, apiUrl, true).show(childFragmentManager)
                }
            }
        }
    }

    fun toggleAuthAccountActionsUI(hasAuthSupport: Boolean) {
        val loggedIn = PreferenceHelper.getToken().isNotBlank()
        val type = storedSyncType()
        findPreference<Preference>(PreferenceKeys.AUTH_INSTANCE)?.isVisible =
            loggedIn && type == syncServerValue(StorageChoice.PIPED)
        findPreference<Preference>(PreferenceKeys.LIBRETUBE_SYNC_SERVER_URL)?.isVisible =
            loggedIn && type == syncServerValue(StorageChoice.GENTUBE)

        findPreference<Preference>(PreferenceKeys.LOGIN_REGISTER)?.isVisible = !loggedIn && hasAuthSupport
        findPreference<Preference>(PreferenceKeys.LOGOUT)?.isVisible = loggedIn && hasAuthSupport
        updateStatusRow(loggedIn)
        findPreference<Preference>(PreferenceKeys.DELETE_ACCOUNT)?.isVisible = loggedIn && hasAuthSupport
    }

    /** Row under the cards: "name · service" with "Logged in", or "Not signed in" + local note. */
    private fun updateStatusRow(loggedIn: Boolean) {
        val status = findPreference<Preference>("account_status") ?: return
        needsLoginShown = false
        status.isSelectable = false
        if (loggedIn) {
            val service = if (storedSyncType() == syncServerValue(StorageChoice.PIPED)) {
                R.string.settings_service_piped
            } else {
                R.string.settings_service_gentube
            }
            val name = PreferenceHelper.getUsername()
            status.title = if (name.isBlank()) getString(service) else
                getString(R.string.settings_status_detail, name, getString(service))
            status.summary = getString(R.string.settings_status_logged_in)
            // 401: mã thông báo hết hạn / bị thu hồi — chỉ đổi dòng phụ này, không thông báo nào khác
            val owner = SyncSession.current()?.owner
            // lifecycleScope của chính Fragment (viewLifecycleOwner chưa có khi gọi từ onCreatePreferences)
            needsLoginJob?.cancel()
            needsLoginJob = null
            if (owner != null) {
                needsLoginJob = lifecycleScope.launch {
                    val needs = SyncEngine.needsLogin(owner)
                    if (shouldShowNeedsLogin(owner, SyncSession.current()?.owner, needs)) {
                        status.summary = getString(R.string.settings_status_needs_login)
                        needsLoginShown = true
                        status.isSelectable = true
                    }
                }
            }
        } else {
            needsLoginJob?.cancel()
            needsLoginJob = null
            status.title = getString(R.string.settings_status_not_logged_in)
            status.summary = getString(R.string.settings_status_local_note)
        }
    }

    private fun logoutAndUpdateUI(hasAuthSupport: Boolean) {
        if (PreferenceHelper.getToken().isNotBlank()) {
            Toast.makeText(context, getString(R.string.loggedout), Toast.LENGTH_SHORT).show()
            // chụp phiên cũ TRƯỚC khi xoá token: nền gửi nốt hàng đợi rồi xoá bản sao
            SyncSession.current()?.let(SyncEngine::logoutInBackground)
            PreferenceHelper.setToken("")
        }
        toggleAuthAccountActionsUI(hasAuthSupport)
        syncCards()
    }

    private fun resetForNewInstance() {
        RetrofitInstance.apiLazyMgr.reset()
        ActivityCompat.recreate(requireActivity())
    }

    companion object {
        const val INSTANCE_DIALOG_REQUEST_KEY = "instance_dialog_request_key"
    }
}
