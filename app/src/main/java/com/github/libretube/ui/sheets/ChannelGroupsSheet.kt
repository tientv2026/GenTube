package com.github.libretube.ui.sheets

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import com.github.libretube.R
import com.github.libretube.util.reselectGroup
import com.github.libretube.databinding.DialogSubscriptionGroupsBinding
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.ui.adapters.SubscriptionGroupsAdapter
import com.github.libretube.ui.models.SubscriptionsViewModel
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Quản lý nhóm": every group with its channel count; tap to edit, "Tạo nhóm" to add. */
class ChannelGroupsSheet : ExpandedBottomSheet(R.layout.dialog_subscription_groups) {
    private val viewModel: SubscriptionsViewModel by activityViewModels()
    private var binding: DialogSubscriptionGroupsBinding? = null
    private val adapter = SubscriptionGroupsAdapter { group -> edit(group) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener(
            EditChannelGroupSheet.DELETE_REQUEST_KEY, this
        ) { _, result ->
            result.getString(EditChannelGroupSheet.GROUP_ID)?.let { deleteGroup(it) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = DialogSubscriptionGroupsBinding.bind(view)
        this.binding = binding
        binding.groupsRV.adapter = adapter

        binding.newGroup.setOnClickListener { edit(SubscriptionGroup("", mutableListOf(), 0)) }
        binding.confirm.setOnClickListener { dismiss() }

        viewModel.groups.observe(viewLifecycleOwner) { groups ->
            val list = groups.orEmpty()
            adapter.submitList(list)
            binding.groupsEmpty.isVisible = list.isEmpty()
        }
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun edit(group: SubscriptionGroup) {
        viewModel.groupToEdit = group
        EditChannelGroupSheet().show(parentFragmentManager, null)
    }

    /** Deletes right away and offers Undo, which recreates the group with the same channels. */
    private fun deleteGroup(groupId: String) {
        val groups = viewModel.groups.value.orEmpty()
        val index = groups.indexOfFirst { it.id == groupId }
        if (index < 0) return
        val group = groups[index]
        val remaining = groups - group
        val selected = viewModel.selectedGroup.value
        viewModel.groups.value = remaining
        viewModel.selectGroup(reselectGroup(selected, groups.map { it.name }, remaining.map { it.name }))

        val appContext = requireContext().applicationContext
        val viewModel = viewModel
        ChannelGroupOps.scope.launch {
            runCatching { ChannelGroupOps.delete(group) }.onFailure {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, R.string.unknown_error, Toast.LENGTH_SHORT).show()
                }
                // the group is still there: put the filter back where it was
                ChannelGroupOps.reload(viewModel, before = groups, selected = selected)
            }
        }

        val root = binding?.root ?: return
        Snackbar.make(root, R.string.group_deleted_kept, UNDO_DURATION_MS)
            .setAction(R.string.undo) {
                ChannelGroupOps.scope.launch {
                    val message = runCatching { ChannelGroupOps.create(group.name, group.channels) }
                        .getOrDefault(R.string.unknown_error)
                    if (message != R.string.group_created) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                    ChannelGroupOps.reload(viewModel)
                }
            }
            .show()
    }

    companion object {
        private const val UNDO_DURATION_MS = 5500
    }
}
