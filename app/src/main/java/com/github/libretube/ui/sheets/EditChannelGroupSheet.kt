package com.github.libretube.ui.sheets

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.asFlow
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.github.libretube.R
import com.github.libretube.api.obj.Subscription
import com.github.libretube.databinding.DialogEditChannelGroupBinding
import com.github.libretube.ui.adapters.SubscriptionGroupChannelsAdapter
import com.github.libretube.ui.models.SubscriptionsViewModel
import com.github.libretube.util.GroupNameError
import com.github.libretube.util.TextSearch
import com.github.libretube.util.validateGroupName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Creates a group ([SubscriptionsViewModel.groupToEdit] has an empty name) or edits one:
 * name, member channels and "Xoá nhóm". Deleting is handed to [ChannelGroupsSheet] through
 * [DELETE_REQUEST_KEY] so it can offer Undo.
 */
class EditChannelGroupSheet : ExpandedBottomSheet(R.layout.dialog_edit_channel_group) {
    private var _binding: DialogEditChannelGroupBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SubscriptionsViewModel by activityViewModels()
    private var channels = emptyList<Subscription>()
    private var channelsInGroup = emptyList<String>()
    private var nameTouched = false

    private lateinit var channelsAdapter: SubscriptionGroupChannelsAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = DialogEditChannelGroupBinding.bind(view)
        val original = viewModel.groupToEdit ?: run { dismiss(); return }
        val isNew = original.name.isEmpty()

        channelsInGroup = original.channels
        channelsAdapter = SubscriptionGroupChannelsAdapter(original.copy()) {
            channelsInGroup = it
            updateConfirmStatus(original.name.takeUnless { isNew })
        }

        binding.editTitle.setText(if (isNew) R.string.groups_create else R.string.group_edit_title)
        binding.channelsRV.adapter = channelsAdapter
        binding.channelsRV.layoutManager = LinearLayoutManager(context)
        binding.groupName.setText(original.name)

        binding.groupName.addTextChangedListener {
            nameTouched = true
            updateConfirmStatus(original.name.takeUnless { isNew })
        }
        binding.searchInput.addTextChangedListener {
            showChannels(channels, it?.toString())
        }

        binding.cancel.setOnClickListener { dismiss() }

        binding.deleteGroup.isVisible = !isNew
        binding.deleteGroup.setOnClickListener {
            parentFragmentManager.setFragmentResult(DELETE_REQUEST_KEY, bundleOf(GROUP_ID to original.id))
            dismiss()
        }

        updateConfirmStatus(original.name.takeUnless { isNew })
        binding.confirm.setOnClickListener {
            val name = binding.groupName.text.toString().trim()
            if (groupNameError(name, original.name.takeUnless { isNew }) != null) return@setOnClickListener
            save(isNew, name)
            dismiss()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch(Dispatchers.IO) {
                    viewModel.fetchSubscriptions(requireContext())
                }
                launch {
                    viewModel.subscriptions.asFlow().collectLatest { subscriptions ->
                        subscriptions?.let {
                            channels = it
                            showChannels(it, binding.searchInput.text?.toString())
                        }
                    }
                }
            }
        }
    }

    private fun save(isNew: Boolean, name: String) {
        val original = viewModel.groupToEdit ?: return
        val members = channelsInGroup
        val appContext = requireContext().applicationContext
        val viewModel = viewModel
        ChannelGroupOps.scope.launch {
            val result = runCatching {
                if (isNew) ChannelGroupOps.create(name, members)
                else ChannelGroupOps.update(original, name, members)
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { message ->
                    message?.let { Toast.makeText(appContext, it, Toast.LENGTH_SHORT).show() }
                }.onFailure {
                    Toast.makeText(appContext, R.string.unknown_error, Toast.LENGTH_SHORT).show()
                }
            }
            val renamed = (original.name to name).takeIf { !isNew && name != original.name }
            ChannelGroupOps.reload(viewModel, renamed)
        }
    }

    override fun onStart() {
        super.onStart()
        // full height, so the channel list scrolls between the name field and the buttons
        expand()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun showChannels(channels: List<Subscription>, query: String?) {
        val binding = _binding ?: return
        binding.subscriptionsContainer.isVisible = true
        binding.progress.isVisible = false

        val folded = TextSearch.fold(query.orEmpty())
        channelsAdapter.submitList(
            channels.filter { folded.isEmpty() || TextSearch.fold(it.name).contains(folded) }
        )
    }

    private fun groupNameError(name: String, editing: String?): GroupNameError? =
        validateGroupName(name, viewModel.groups.value.orEmpty().map { it.name }, editing)

    private fun updateConfirmStatus(editing: String?) {
        val binding = _binding ?: return
        val error = groupNameError(binding.groupName.text.toString(), editing)
        binding.groupNameLayout.error = when (error) {
            GroupNameError.EMPTY -> if (nameTouched) getString(R.string.group_name_required) else null
            GroupNameError.EXISTS -> getString(R.string.group_name_taken)
            null -> null
        }
        binding.confirm.isEnabled = error == null
    }

    companion object {
        const val DELETE_REQUEST_KEY = "edit_channel_group_delete"
        const val GROUP_ID = "groupId"
    }
}
