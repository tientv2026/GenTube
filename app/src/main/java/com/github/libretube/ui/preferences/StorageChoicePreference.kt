package com.github.libretube.ui.preferences

import android.content.Context
import android.util.AttributeSet
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.github.libretube.R
import com.github.libretube.ui.views.StorageChoiceGroup
import com.github.libretube.util.StorageChoice

/**
 * Settings row holding the three "where your data is kept" cards. Persists nothing itself:
 * the stored sync type changes only after a connection / sign-out succeeded.
 */
class StorageChoicePreference(context: Context, attrs: AttributeSet?) : Preference(context, attrs) {
    var selected: StorageChoice = StorageChoice.LOCAL
        set(value) {
            field = value
            group?.selected = value
        }

    var onChoiceClicked: ((StorageChoice) -> Unit)? = null

    private var group: StorageChoiceGroup? = null

    init {
        layoutResource = R.layout.preference_storage_choice
        isSelectable = false
        isPersistent = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val view = holder.itemView as StorageChoiceGroup
        group = view
        view.selected = selected
        view.onChoiceClicked = { onChoiceClicked?.invoke(it) }
    }
}
