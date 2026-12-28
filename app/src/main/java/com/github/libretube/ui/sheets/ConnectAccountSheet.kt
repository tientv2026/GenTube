package com.github.libretube.ui.sheets

import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import com.github.libretube.R
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.databinding.SheetConnectAccountBinding
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.sync.SyncEngine
import com.github.libretube.api.PipedAuthApi
import com.github.libretube.api.ltsync.LibreTubeSyncServerApi
import com.github.libretube.enums.SyncServerType
import com.github.libretube.repo.LibreTubeSyncServerUserDataRepository
import com.github.libretube.repo.PipedUserDataRepository
import com.github.libretube.repo.UserDataRepository
import com.github.libretube.util.parseServerUrl
import com.github.libretube.util.syncServerValueToStore
import com.github.libretube.util.AccountInputError
import com.github.libretube.util.ServerAccountError
import com.github.libretube.util.serverAccountError
import com.github.libretube.util.validateAccountInput
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * "Kết nối" sheet of the welcome screen: server address, username and password for a
 * GenTube (LibreTube-sync) or Piped account. Errors are shown on the fields.
 * Reports success via [RESULT_KEY] / [EXTRA_CONNECTED]; persists nothing before that.
 */
class ConnectAccountSheet : ExpandedBottomSheet(R.layout.sheet_connect_account) {
    private var _binding: SheetConnectAccountBinding? = null
    private val binding get() = _binding!!
    private var busy = false

    private val piped get() = requireArguments().getBoolean(EXTRA_PIPED)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = SheetConnectAccountBinding.bind(view)
        // let the sheet scroll above the keyboard and keep it fully expanded
        expand()

        binding.switchWarning.isVisible = requireArguments().getBoolean(EXTRA_WARN)
        if (savedInstanceState == null) {
            binding.server.setText(requireArguments().getString(EXTRA_SERVER).orEmpty())
            binding.user.setText(requireArguments().getString(EXTRA_USER).orEmpty())
        }

        listOf(
            binding.server to binding.serverLayout,
            binding.user to binding.userLayout,
            binding.password to binding.passwordLayout
        ).forEach { (edit, layout) -> edit.addTextChangedListener { layout.error = null } }

        binding.login.setOnClickListener { submit(registering = false) }
        binding.register.setOnClickListener { submit(registering = true) }
        binding.password.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit(registering = false)
                true
            } else false
        }
    }

    private fun submit(registering: Boolean) {
        if (busy) return
        val server = binding.server.text?.toString().orEmpty().trim()
        val user = binding.user.text?.toString().orEmpty().trim()
        val password = binding.password.text?.toString().orEmpty()

        binding.serverLayout.error = null
        binding.userLayout.error = null
        binding.passwordLayout.error = null

        when (validateAccountInput(server, user, password, registering)) {
            AccountInputError.SERVER ->
                return binding.serverLayout.showError(R.string.connect_error_server)
            AccountInputError.USER ->
                return binding.userLayout.showError(R.string.connect_error_user)
            AccountInputError.PASSWORD_SHORT ->
                return binding.passwordLayout.showError(R.string.connect_error_password)
            null -> Unit
        }
        if (password.isEmpty()) {
            return binding.passwordLayout.showError(R.string.connect_error_password_empty)
        }

        if (registering && Patterns.EMAIL_ADDRESS.matcher(user).matches()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.privacy_alert)
                .setMessage(R.string.username_email)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.proceed) { _, _ -> send(server, user, password, true) }
                .show()
        } else {
            send(server, user, password, registering)
        }
    }

    private fun send(server: String, user: String, password: String, registering: Boolean) {
        val url = parseServerUrl(server)
        if (url == null) {
            binding.serverLayout.showError(R.string.connect_error_server)
            return
        }
        // Nothing is persisted until the connection succeeded: the request goes through a
        // repository bound to the typed address, so cancelling, rotating or failing leaves the
        // stored sync type, server and token untouched.
        val piped = piped
        // same server as now: keep the stored address as is (the sync owner is derived from it)
        val storedServer = if (piped) server else syncServerValueToStore(url, RetrofitInstance.libretubeSyncServerUrl)

        setBusy(true)
        // the sheet may be dismissed while the request runs: the work is tied to the view
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val repository: UserDataRepository = if (piped) {
                        PipedUserDataRepository(
                            RetrofitInstance.buildRetrofitInstance<PipedAuthApi>(storedServer)
                        )
                    } else {
                        LibreTubeSyncServerUserDataRepository(
                            RetrofitInstance.buildRetrofitInstance<LibreTubeSyncServerApi>(storedServer)
                        )
                    }
                    if (registering) repository.register(user, password)
                    else repository.login(user, password)
                }
            }
            if (_binding == null) return@launch
            setBusy(false)

            val failure = result.exceptionOrNull()
            if (failure == null) {
                PreferenceHelper.putString(
                    if (piped) PreferenceKeys.AUTH_INSTANCE else PreferenceKeys.LIBRETUBE_SYNC_SERVER_URL,
                    storedServer
                )
                PreferenceHelper.putString(
                    PreferenceKeys.SYNC_SERVER_TYPE,
                    (if (piped) SyncServerType.PIPED else SyncServerType.LIBRETUBE).name.lowercase()
                )
                RetrofitInstance.apiLazyMgr.reset()
                // tên trước token: lúc token xuất hiện, owner của phiên đã đúng tài khoản mới
                PreferenceHelper.setUsername(user)
                PreferenceHelper.setToken(result.getOrThrow())
                SyncEngine.onLoggedIn()
                setFragmentResult(RESULT_KEY, bundleOf(EXTRA_CONNECTED to true))
                dismiss()
            } else if (failure is CancellationException) {
                throw failure
            } else if (failure is IOException) {
                binding.serverLayout.error = getString(R.string.connect_error_network)
            } else {
                // never show the server's English text (B5)
                binding.passwordLayout.error = getString(
                    when (serverAccountError(failure.message)) {
                        ServerAccountError.WRONG_CREDENTIALS -> R.string.connect_error_wrong_credentials
                        ServerAccountError.NAME_TAKEN -> R.string.connect_error_name_taken
                        ServerAccountError.PASSWORD_TOO_SHORT -> R.string.connect_error_password
                        ServerAccountError.PASSWORD_BREACHED -> R.string.connect_error_password_breached
                        ServerAccountError.REGISTRATION_DISABLED -> R.string.connect_error_registration_disabled
                        ServerAccountError.UNKNOWN -> {
                            // keep the raw text for debugging; the user sees the generic copy
                            Log.w(TAG, "Account request failed: ${failure.message}")
                            R.string.connect_error_unknown
                        }
                    }
                )
            }
        }
    }

    private fun setBusy(value: Boolean) {
        busy = value
        binding.progress.isVisible = value
        binding.login.isEnabled = !value
        binding.register.isEnabled = !value
    }

    private fun com.google.android.material.textfield.TextInputLayout.showError(res: Int) {
        error = getString(res)
        editText?.requestFocus()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val RESULT_KEY = "connect_account_result"
        const val EXTRA_CONNECTED = "connected"
        private const val EXTRA_PIPED = "piped"
        private const val EXTRA_SERVER = "server"
        private const val EXTRA_WARN = "warn"
        private const val EXTRA_USER = "user"
        private const val TAG = "ConnectAccountSheet"

        /** [user] prefills the username, e.g. when signing in again after "Cần đăng nhập lại". */
        fun newInstance(piped: Boolean, server: String, warn: Boolean, user: String = "") = ConnectAccountSheet().apply {
            arguments = bundleOf(EXTRA_PIPED to piped, EXTRA_SERVER to server, EXTRA_WARN to warn, EXTRA_USER to user)
        }
    }
}
