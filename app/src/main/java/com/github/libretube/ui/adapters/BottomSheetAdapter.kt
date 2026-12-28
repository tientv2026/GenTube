package com.github.libretube.ui.adapters

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.github.libretube.databinding.BottomSheetItemBinding
import com.github.libretube.obj.bottomsheetitem.BottomSheetItem
import com.github.libretube.obj.bottomsheetitem.BottomSheetItemTitle
import com.github.libretube.ui.adapters.callbacks.DiffUtilItemCallback
import com.github.libretube.ui.extensions.setDrawables
import com.github.libretube.ui.viewholders.BottomSheetViewHolder

class BottomSheetAdapter(
    private val listener: (index: Int) -> Unit
) : ListAdapter<BottomSheetItem, BottomSheetViewHolder>(
    DiffUtilItemCallback()
) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BottomSheetViewHolder {
        val binding = BottomSheetItemBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return BottomSheetViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BottomSheetViewHolder, position: Int) {
        val item = getItem(position)!!
        holder.binding.root.apply {
            val current = item.getCurrent()?.getText(context)
            val title = item.title.getText(context)
            text = if (current != null) {
                // the current value goes on a second, smaller line in the secondary colour
                SpannableStringBuilder(title).append('\n').also { sb ->
                    val start = sb.length
                    sb.append(current)
                    sb.setSpan(AbsoluteSizeSpan(13, true), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(
                        ForegroundColorSpan(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant)),
                        start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            } else {
                title
            }
            isSelected = item.isSelected
            setDrawables(start = item.drawable)

            setOnClickListener {
                val index = holder.bindingAdapterPosition
                if (index == RecyclerView.NO_POSITION) return@setOnClickListener
                getItem(index).onClick.invoke()
                listener.invoke(index)
            }
        }
    }
}
