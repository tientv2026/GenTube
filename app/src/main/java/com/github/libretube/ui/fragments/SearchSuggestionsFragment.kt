package com.github.libretube.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.github.libretube.R
import com.github.libretube.api.SubscriptionHelper
import com.github.libretube.api.obj.Subscription
import com.github.libretube.constants.IntentData
import com.github.libretube.databinding.FragmentSearchSuggestionsBinding
import com.github.libretube.databinding.SearchChannelSuggestionRowBinding
import com.github.libretube.extensions.toID
import com.github.libretube.db.DatabaseHolder
import com.github.libretube.helpers.ImageHelper
import com.github.libretube.ui.activities.MainActivity
import com.github.libretube.ui.adapters.SearchSuggestionsAdapter
import com.github.libretube.ui.extensions.anchorAboveBottomNav
import com.github.libretube.ui.extensions.setOnBackPressed
import com.github.libretube.ui.extensions.show
import com.github.libretube.ui.models.SearchViewModel
import com.github.libretube.util.safeIoScope
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchSuggestionsFragment : Fragment(R.layout.fragment_search_suggestions) {
    private var _binding: FragmentSearchSuggestionsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: SearchViewModel by activityViewModels()
    private val mainActivity get() = activity as MainActivity

    private var typing = false
    private var historyEmpty = true
    private var channels: List<Subscription> = emptyList()

    private val suggestionsAdapter = SearchSuggestionsAdapter(
        onRootClickListener = { suggestion ->
            mainActivity.setQuery(suggestion, true)
        },
        onArrowClickListener = { suggestion ->
            mainActivity.setQuery(suggestion, false)
        },
        onSearchHistoryItemDeleted = { historyItem ->
            lifecycleScope.launch(Dispatchers.IO) {
                DatabaseHolder.Database.searchHistoryDao().delete(historyItem)
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.setQuery(arguments?.getString(IntentData.query))
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentSearchSuggestionsBinding.bind(view)
        super.onViewCreated(view, savedInstanceState)
        binding.suggestionsRecycler.adapter = suggestionsAdapter

        binding.recentHeader.sectionTitle.setText(R.string.search_recent)
        binding.recentHeader.sectionAction.apply {
            setText(R.string.search_clear_all)
            isVisible = true
            setOnClickListener {
                // the keyboard would cover the Snackbar with Hoàn tác
                mainActivity.clearSearchViewFocus()
                clearHistoryWithUndo()
            }
        }
        binding.channelsHeader.sectionTitle.setText(R.string.search_suggested_channels)
        binding.historyEmpty.show(R.drawable.ic_search, R.string.search_history_none)

        setOnBackPressed {
            if (!mainActivity.clearSearchViewFocus()) findNavController().popBackStack()
        }

        loadSuggestedChannels()

        lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.searchSuggestions.collectLatest { result ->
                        suggestionsAdapter.submitSearchSuggestions(
                            result.historyList,
                            result.suggestionList
                        ) {
                            _binding?.suggestionsRecycler?.scrollToPosition(0)
                        }
                    }
                }

                launch {
                    viewModel.shouldShowEmptyHistoryMessage.collectLatest {
                        historyEmpty = it
                        updateSections()
                    }
                }

                launch {
                    viewModel.currentQuery.collectLatest {
                        typing = !it.isNullOrBlank()
                        updateSections()
                    }
                }
            }
        }
    }

    /**
     * Empties the history at once and offers Hoàn tác, which puts the same entries back in the
     * same order. Nothing is waiting on a timer, so the button can never outlive the data.
     */
    private fun clearHistoryWithUndo() {
        val root = _binding?.root ?: return
        val dao = DatabaseHolder.Database.searchHistoryDao()
        safeIoScope().launch {
            val removed = dao.getAll() // oldest first
            if (removed.isEmpty()) return@launch
            dao.deleteAll()
            withContext(Dispatchers.Main) {
                Snackbar.make(root, R.string.search_history_cleared, UNDO_DURATION_MS)
                    .anchorAboveBottomNav(activity)
                    .setAction(R.string.undo) {
                        // oldest first again, so the newest entry keeps the highest rowid
                        safeIoScope().launch { dao.insertAll(removed) }
                    }
                    .show()
            }
        }
    }

    /** Up to 6 channels, newest subscription first, from the existing subscriptions data. */
    private fun loadSuggestedChannels() {
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val dates = SubscriptionHelper.getSubscriptionDates()
                    SubscriptionHelper.getSubscriptions()
                        .sortedByDescending { dates[it.url.toID()] ?: 0L }
                        .take(MAX_SUGGESTED_CHANNELS)
                }.getOrDefault(emptyList())
            }
            val binding = _binding ?: return@launch
            channels = loaded
            binding.channelsContainer.removeAllViews()
            loaded.forEach { channel ->
                val row = SearchChannelSuggestionRowBinding.inflate(
                    LayoutInflater.from(requireContext()), binding.channelsContainer, false
                )
                row.channelName.text = channel.name
                ImageHelper.loadImage(channel.avatar, row.channelAvatar)
                row.root.setOnClickListener {
                    mainActivity.openChannelFromSearch(channel.url)
                }
                binding.channelsContainer.addView(row.root)
            }
            updateSections()
        }
    }

    private fun updateSections() {
        val binding = _binding ?: return
        binding.recentHeader.root.isVisible = !typing && !historyEmpty
        binding.historyEmpty.root.isVisible = !typing && historyEmpty
        val showChannels = !typing && channels.isNotEmpty()
        binding.channelsHeader.root.isVisible = showChannels
        binding.channelsContainer.isVisible = showChannels
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val MAX_SUGGESTED_CHANNELS = 6
        private const val UNDO_DURATION_MS = 5500
    }
}
