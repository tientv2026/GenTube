package com.github.libretube.ui.sheets

import android.os.Bundle
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.annotation.LayoutRes
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.github.libretube.R
import com.github.libretube.databinding.BottomSheetBinding
import com.github.libretube.extensions.dpToPx
import com.github.libretube.obj.bottomsheetitem.BottomSheetItem
import com.github.libretube.obj.bottomsheetitem.BottomSheetItemTitle
import com.github.libretube.ui.adapters.BottomSheetAdapter
import com.github.libretube.ui.extensions.onSystemInsets
import kotlinx.coroutines.launch


open class BaseBottomSheet(@LayoutRes layoutResId: Int = R.layout.bottom_sheet) : ExpandedBottomSheet(layoutResId) {

    private var title: String? = null
    private lateinit var items: List<BottomSheetItem>
    private lateinit var listener: (index: Int) -> Unit

    private var recycler: RecyclerView? = null

    protected var autoDismiss: Boolean = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // recreated after the process was killed: sheets built with `BaseBottomSheet().apply {}`
        // lost their items and listener, so there is nothing to show
        if (!::items.isInitialized || !::listener.isInitialized) {
            dismissAllowingStateLoss()
            return
        }
        val binding = BottomSheetBinding.bind(view)

        if (title != null) {
            binding.bottomSheetTitleLayout.isVisible = true

            binding.bottomSheetTitle.text = title
            binding.bottomSheetTitle.textSize = titleTextSize
            binding.bottomSheetTitle.updateLayoutParams<MarginLayoutParams> {
                marginStart = titleMargin
                marginEnd = titleMargin
            }
        }

        binding.optionsRecycler.layoutManager = LinearLayoutManager(requireContext())

        recycler = binding.optionsRecycler
        showItems()

        // add bottom padding to the list, to ensure that the last item is not overlapped by the system bars
        binding.optionsRecycler.onSystemInsets { v, systemInsets ->
            v.setPadding(
                v.paddingLeft,
                v.paddingTop,
                v.paddingRight,
                systemInsets.bottom
            )
        }

    }

    fun setItems(
        items: List<BottomSheetItem>,
        listener: (suspend (index: Int) -> Unit)?
    ) = apply {
        this.items = items

        // a second tap before the first was handled must not run the action again
        // (sheets that stay open after a click, autoDismiss = false, keep taking taps)
        val oneShot = OneShot()
        this.listener = { index ->
            if (!autoDismiss || oneShot.tryClaim()) {
                lifecycleScope.launch {
                    dialog?.hide()
                    listener?.invoke(index)
                    runCatching {
                        if (autoDismiss) dismiss()
                    }
                }
            }
        }

        // if the caller calls `setItems` while the sheet is already visible, update the existing list
        showItems()
    }

    /**
     * Shows [items] with a fresh adapter. Diffing into the old adapter left rows on screen whose
     * text and click index belonged to the previous list (tapping one option ran another).
     */
    private fun showItems() {
        val recycler = recycler ?: return
        recycler.adapter = BottomSheetAdapter(listener).also { it.submitList(items) }
    }

    override fun onDestroyView() {
        recycler = null
        super.onDestroyView()
    }

    fun setTitle(title: String?) {
        this.title = title
    }

    fun setSimpleItems(
        titles: List<String>,
        preselectedItem: String? = null,
        listener: (suspend (index: Int) -> Unit)?
    ) = apply {
        setItems(titles.map {
            BottomSheetItem(
                BottomSheetItemTitle.Text(it),
                isSelected = it == preselectedItem
            )
        }, listener = listener)
    }

    companion object {
        private val titleTextSize = 7f.dpToPx().toFloat()
        private val titleMargin = 24f.dpToPx()
    }
}
