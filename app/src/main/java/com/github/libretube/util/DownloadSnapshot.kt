package com.github.libretube.util

object DownloadSnapshot {
    /**
     * A pending removal only applies to the download it was made for. Downloading the same video
     * again replaces its Download row, so the files get new item ids: that is a new download.
     */
    fun isSameDownload(snapshotItemIds: Collection<Int>, currentItemIds: Collection<Int>): Boolean =
        snapshotItemIds.toSet() == currentItemIds.toSet()

    /** [currentItemIds] is null when the video has no download row any more. */
    fun shouldDelete(snapshotItemIds: Collection<Int>, currentItemIds: Collection<Int>?): Boolean =
        currentItemIds == null || isSameDownload(snapshotItemIds, currentItemIds)
}
