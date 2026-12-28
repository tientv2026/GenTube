package com.github.libretube.ui.extensions

import android.app.Activity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.content.getSystemService
import com.github.libretube.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.snackbar.Snackbar

/** Shows the Snackbar above the bottom navigation bar instead of behind it. */
fun Snackbar.anchorAboveBottomNav(activity: Activity?): Snackbar {
    val nav = activity?.findViewById<View>(R.id.bottomNav)
    if (nav != null && nav.isShown) anchorView = nav
    return this
}

/** Search fields filter while typing, so the keyboard's search key only closes the keyboard. */
fun EditText.hideKeyboardOnSearchKey() {
    setOnEditorActionListener { view, actionId, event ->
        // soft keyboards send IME_ACTION_SEARCH, hardware keyboards an Enter key event
        val enterKey = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
        if (actionId != EditorInfo.IME_ACTION_SEARCH && !enterKey) return@setOnEditorActionListener false
        view.context.getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
        true
    }
}

/** Selects Trang chủ, or the first tab when Trang chủ was removed from the bottom bar. */
fun Activity.selectHomeOrFirstTab() {
    val nav = findViewById<BottomNavigationView>(R.id.bottomNav) ?: return
    val menu = nav.menu
    val home = menu.findItem(R.id.homeFragment)?.takeIf { it.isVisible }
    val target = home ?: (0 until menu.size()).map { menu.getItem(it) }.firstOrNull { it.isVisible }
    target?.let { nav.selectedItemId = it.itemId }
}
