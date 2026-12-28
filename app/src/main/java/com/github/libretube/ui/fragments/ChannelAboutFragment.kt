package com.github.libretube.ui.fragments

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.github.libretube.R
import com.github.libretube.databinding.FragmentChannelAboutBinding
import com.github.libretube.ui.extensions.show

/** The "About" tab of the channel page: shows the channel description. */
class ChannelAboutFragment : Fragment(R.layout.fragment_channel_about) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentChannelAboutBinding.bind(view)
        val description = requireArguments().getString(ARG_DESCRIPTION).orEmpty()

        binding.aboutScroll.isVisible = description.isNotBlank()
        binding.noDescription.root.isVisible = description.isBlank()
        if (description.isBlank()) {
            binding.noDescription.show(R.drawable.ic_info, R.string.channel_about_empty)
        } else {
            binding.channelDescription.text = description
            // show the whole text; tapping still toggles the collapsed state
            binding.channelDescription.maxLines = Int.MAX_VALUE
        }
    }

    companion object {
        const val ARG_DESCRIPTION = "description"
    }
}
