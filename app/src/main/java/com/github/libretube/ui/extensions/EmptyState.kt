package com.github.libretube.ui.extensions

import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.github.libretube.databinding.ViewEmptyStateBinding

/**
 * Fills the shared empty-state view (`view_empty_state.xml`); parts passed as null are hidden.
 * Named `show` (not `bind`) so it does not clash with the generated static `bind(View)`.
 */
fun ViewEmptyStateBinding.show(
    @DrawableRes icon: Int,
    @StringRes title: Int,
    @StringRes body: Int? = null,
    @StringRes primary: Int? = null,
    onPrimary: (() -> Unit)? = null,
    @StringRes secondary: Int? = null,
    onSecondary: (() -> Unit)? = null
) {
    emptyIcon.setImageResource(icon)
    emptyTitle.setText(title)

    emptyBody.isVisible = body != null
    body?.let { emptyBody.setText(it) }

    emptyPrimary.isVisible = primary != null
    primary?.let { emptyPrimary.setText(it) }
    emptyPrimary.setOnClickListener(onPrimary?.let { cb -> View.OnClickListener { cb() } })

    emptySecondary.isVisible = secondary != null
    secondary?.let { emptySecondary.setText(it) }
    emptySecondary.setOnClickListener(onSecondary?.let { cb -> View.OnClickListener { cb() } })
}
