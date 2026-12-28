package com.github.libretube.ui.activities

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.os.bundleOf
import com.github.libretube.R
import com.github.libretube.api.RetrofitInstance
import com.github.libretube.constants.PreferenceKeys
import com.github.libretube.databinding.ActivityWelcomeBinding
import com.github.libretube.enums.SyncServerType
import com.github.libretube.helpers.PreferenceHelper
import com.github.libretube.ui.base.BaseActivity
import com.github.libretube.ui.dialogs.SelectInstanceDialog
import com.github.libretube.ui.models.WelcomeViewModel
import com.github.libretube.ui.preferences.BackupRestoreSettings
import com.github.libretube.ui.sheets.ConnectAccountSheet
import com.github.libretube.util.StorageAction
import com.github.libretube.util.storageActionFor

class WelcomeActivity : BaseActivity() {
    private val viewModel by viewModels<WelcomeViewModel> { WelcomeViewModel.Factory }

    private val restoreFilePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult
            viewModel.restoreAdvancedBackup(this, uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val binding = ActivityWelcomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // HACK: check if user already used app before by checking if they already loaded the subscriptions feed
        val userAlreadyUsedAppBefore = PreferenceHelper.getLastCheckedFeedTime(false) != 0L

        binding.restore.setOnClickListener {
            restoreFilePicker.launch(BackupRestoreSettings.JSON)
        }

        // tapping a card only changes the trial selection; "Continue" acts on it
        binding.storageChoices.selected = viewModel.selectedStorage
        binding.storageChoices.onChoiceClicked = {
            viewModel.selectedStorage = it
            binding.storageChoices.selected = it
        }

        binding.continueButton.setOnClickListener {
            when (storageActionFor(null, binding.storageChoices.selected)) {
                StorageAction.USE_LOCAL -> {
                    viewModel.setSyncServerType(SyncServerType.NONE)
                    Toast.makeText(this, R.string.welcome_local_saved, Toast.LENGTH_SHORT).show()
                    viewModel.refreshAndNavigate()
                }

                StorageAction.CONNECT_GENTUBE -> ConnectAccountSheet
                    .newInstance(false, RetrofitInstance.libretubeSyncServerUrl, userAlreadyUsedAppBefore)
                    .show(supportFragmentManager)

                StorageAction.CONNECT_PIPED -> SelectInstanceDialog()
                    .apply {
                        arguments = bundleOf(
                            SelectInstanceDialog.SELECT_INSTANCE_TITLE_EXTRA to this@WelcomeActivity.getString(R.string.auth_instance),
                            SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA to
                                this@WelcomeActivity.viewModel.uiState.value?.selectedPipedInstance
                        )
                    }
                    .show(supportFragmentManager, null)

                else -> Unit
            }
        }

        supportFragmentManager.setFragmentResultListener(
            SelectInstanceDialog.SELECT_INSTANCE_RESULT_KEY,
            this
        ) { _, bundle ->
            val apiUrl =
                bundle.getString(SelectInstanceDialog.SELECT_INSTANCE_CURRENT_INSTANCE_API_URL_EXTRA)
                    ?: return@setFragmentResultListener
            // nothing is stored yet: the sheet persists instance, type and token after connecting
            ConnectAccountSheet
                .newInstance(true, apiUrl, userAlreadyUsedAppBefore)
                .show(supportFragmentManager)
        }

        supportFragmentManager.setFragmentResultListener(
            ConnectAccountSheet.RESULT_KEY,
            this
        ) { _, bundle ->
            if (bundle.getBoolean(ConnectAccountSheet.EXTRA_CONNECTED)) {
                viewModel.setLoggedIn(true)
                viewModel.refreshAndNavigate()
            }
        }

        viewModel.uiState.observe(this) { state ->
            state.navigateToMain?.let {
                PreferenceHelper.putBoolean(PreferenceKeys.WELCOME_ACTIVITY_FINISHED, true)

                val mainActivityIntent = Intent(this, MainActivity::class.java)
                startActivity(mainActivityIntent)
                finish()
                viewModel.onNavigated()
            }
        }
    }

    override fun requestOrientationChange() {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
    }
}
