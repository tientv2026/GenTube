package com.github.libretube.ui.sheets

import java.util.concurrent.atomic.AtomicBoolean

/** Lets exactly one caller through; used so a double tap on a sheet item acts once. */
class OneShot {
    private val claimed = AtomicBoolean(false)

    fun tryClaim() = claimed.compareAndSet(false, true)
}
