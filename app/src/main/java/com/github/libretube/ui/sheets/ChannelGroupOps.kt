package com.github.libretube.ui.sheets

import com.github.libretube.util.safeIoScope
import com.github.libretube.R
import com.github.libretube.db.obj.SubscriptionGroup
import com.github.libretube.repo.UserDataRepositoryHelper
import com.github.libretube.ui.models.SubscriptionsViewModel
import com.github.libretube.ui.sheets.AddChannelToGroupSheet.Companion.applyChannelGroupsDiff
import com.github.libretube.util.reselectGroup
import com.github.libretube.util.validateGroupName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Writes to channel groups run here, one at a time and outside any screen, so a delete and its
 * Undo can never interleave and closing a sheet never drops a write.
 */
object ChannelGroupOps {
    val scope = safeIoScope()
    private val lock = Mutex()
    private val repo get() = UserDataRepositoryHelper.userDataRepository

    /** Creates the group with its channels and returns the feedback message. */
    suspend fun create(name: String, channels: List<String>): Int = lock.withLock {
        // check against the stored groups: the list on screen may not be loaded yet, and a
        // same-name create would replace the existing group and drop its channels
        val existing = repo.getSubscriptionGroups().map { it.name }
        if (validateGroupName(name, existing, editing = null) != null) return@withLock R.string.group_name_taken
        val id = repo.createSubscriptionGroup(name)
        applyChannelGroupsDiff(id, emptyList(), channels)
        R.string.group_created
    }

    /** Applies member changes, then the new name; returns the feedback message, if any. */
    suspend fun update(original: SubscriptionGroup, name: String, channels: List<String>): Int? =
        lock.withLock {
            if (name != original.name) {
                val existing = repo.getSubscriptionGroups().map { it.name }
                if (validateGroupName(name, existing, editing = original.name) != null) {
                    return@withLock R.string.group_name_taken
                }
            }
            applyChannelGroupsDiff(original.id, original.channels, channels)
            if (name != original.name) {
                repo.renameSubscriptionGroup(original.id, name)
                R.string.group_renamed
            } else {
                null
            }
        }

    suspend fun delete(group: SubscriptionGroup) = lock.withLock {
        repo.deleteSubscriptionGroup(group.id)
    }

    /**
     * Reloads the groups and keeps the feed filter on the same group, since the filter is stored
     * as a position and writes can reorder the list. [before]/[selected] default to what is on
     * screen. Failures (e.g. sync server unreachable) leave the screen as it is.
     */
    suspend fun reload(
        viewModel: SubscriptionsViewModel,
        renamed: Pair<String, String>? = null,
        before: List<SubscriptionGroup>? = null,
        selected: Int? = null
    ) {
        val groups = runCatching { repo.getSubscriptionGroups() }.getOrNull() ?: return
        withContext(Dispatchers.Main) {
            val shown = before ?: viewModel.groups.value
            val current = selected ?: viewModel.selectedGroup.value
            viewModel.groups.value = groups
            if (shown == null) return@withContext
            val next = reselectGroup(current, shown.map { it.name }, groups.map { it.name }, renamed)
            if (next != viewModel.selectedGroup.value) viewModel.selectGroup(next)
        }
    }
}
