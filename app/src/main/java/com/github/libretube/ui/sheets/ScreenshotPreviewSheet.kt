package com.github.libretube.ui.sheets

import android.graphics.Bitmap
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import androidx.core.os.bundleOf
import com.github.libretube.R
import com.github.libretube.databinding.SheetScreenshotPreviewBinding

/** Where the preview sheet gets the captured frame from (the player screen). */
interface ScreenshotSource {
    val screenshotBitmap: Bitmap?

    /** The sheet was closed without saving: drop the captured frame. */
    fun discardScreenshot()
}

/** Shows the frame captured from the video; "Lưu ảnh" asks the player screen to pick a save location. */
class ScreenshotPreviewSheet : ExpandedBottomSheet(R.layout.sheet_screenshot_preview) {
    private var saveRequested = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val source = parentFragment as? ScreenshotSource
        val bitmap = source?.screenshotBitmap
        if (bitmap == null) {
            dismiss()
            return
        }
        val binding = SheetScreenshotPreviewBinding.bind(view)
        binding.preview.setImageBitmap(bitmap)
        val position = requireArguments().getLong(POSITION_SECONDS)
        binding.frameAt.text = getString(R.string.capture_frame_at, DateUtils.formatElapsedTime(position))
        binding.save.setOnClickListener {
            saveRequested = true
            parentFragmentManager.setFragmentResult(SAVE_REQUEST_KEY, bundleOf())
            dismiss()
        }
    }

    override fun onDestroy() {
        if (!saveRequested) (parentFragment as? ScreenshotSource)?.discardScreenshot()
        super.onDestroy()
    }

    companion object {
        const val SAVE_REQUEST_KEY = "screenshot_save"
        private const val POSITION_SECONDS = "positionSeconds"

        fun newInstance(positionSeconds: Long) = ScreenshotPreviewSheet().apply {
            arguments = bundleOf(POSITION_SECONDS to positionSeconds)
        }
    }
}
