package com.github.libretube.ui.extensions

import androidx.core.view.isVisible
import com.github.libretube.R
import com.github.libretube.util.QueueLabel
import com.google.android.material.button.MaterialButton

/** Shows the queue button as "Danh sách · Tập i/tổng", "Tiếp theo · n" or hides it. */
fun MaterialButton.showQueueLabel(label: QueueLabel) {
    when (label) {
        QueueLabel.Hidden -> isVisible = false
        is QueueLabel.Playlist -> {
            text = context.getString(R.string.queue_playlist_position, label.position, label.total)
            contentDescription = context.getString(R.string.queue_playlist_cd, label.position, label.total)
            isVisible = true
        }
        is QueueLabel.Upcoming -> {
            text = context.getString(R.string.queue_count, label.count)
            contentDescription = context.getString(R.string.queue_upcoming_cd, label.count)
            isVisible = true
        }
    }
}
