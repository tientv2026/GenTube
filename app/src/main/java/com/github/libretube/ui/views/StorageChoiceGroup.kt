package com.github.libretube.ui.views

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.github.libretube.R
import com.github.libretube.util.StorageChoice
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.radiobutton.MaterialRadioButton

/**
 * Three cards "where your data is kept" (local / GenTube account / Piped under "Advanced").
 * Only draws [selected] and reports taps; what a tap means is decided by the owner.
 */
class StorageChoiceGroup(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private class Item(val card: MaterialCardView, val label: TextView, val radio: MaterialRadioButton)

    private val items: Map<StorageChoice, Item>

    var onChoiceClicked: ((StorageChoice) -> Unit)? = null

    var selected: StorageChoice = StorageChoice.LOCAL
        set(value) {
            field = value
            render()
        }

    init {
        orientation = VERTICAL
        contentDescription = context.getString(R.string.storage_place_title)
        LayoutInflater.from(context).inflate(R.layout.view_storage_choice, this, true)

        fun item(card: Int, label: Int, radio: Int) =
            Item(findViewById(card), findViewById(label), findViewById(radio))

        items = mapOf(
            StorageChoice.LOCAL to item(R.id.choice_local, R.id.choice_local_label, R.id.choice_local_radio),
            StorageChoice.GENTUBE to item(R.id.choice_gentube, R.id.choice_gentube_label, R.id.choice_gentube_radio),
            StorageChoice.PIPED to item(R.id.choice_piped, R.id.choice_piped_label, R.id.choice_piped_radio)
        )
        items.forEach { (choice, item) ->
            item.card.setOnClickListener { onChoiceClicked?.invoke(choice) }
            ViewCompat.setAccessibilityDelegate(item.card, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = choice == selected
                }
            })
        }
        render()
    }

    private fun render() {
        items.forEach { (choice, item) ->
            val on = choice == selected
            item.radio.isChecked = on
            item.label.setTextColor(
                if (on) context.getColor(R.color.gentube_text_red) else MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface)
            )
            val outlined = choice == StorageChoice.PIPED && !on
            item.card.setCardBackgroundColor(
                when {
                    on -> context.getColor(R.color.gentube_selected_bg)
                    outlined -> context.getColor(android.R.color.transparent)
                    else -> context.getColor(R.color.gentube_secondary_bg)
                }
            )
            item.card.strokeColor = context.getColor(R.color.gentube_divider)
            item.card.strokeWidth = if (outlined) (resources.displayMetrics.density).toInt().coerceAtLeast(1) else 0
        }
    }
}
