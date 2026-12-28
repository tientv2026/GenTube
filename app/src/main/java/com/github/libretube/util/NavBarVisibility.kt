package com.github.libretube.util

/** Pure helpers over the (menu item id, isVisible) list of [com.github.libretube.helpers.NavBarHelper]. */
fun withItemVisible(
    items: List<Pair<Int, Boolean>>,
    itemId: Int,
    visible: Boolean
): List<Pair<Int, Boolean>> = items.map { if (it.first == itemId) it.first to visible else it }

fun isItemVisible(items: List<Pair<Int, Boolean>>, itemId: Int): Boolean =
    items.firstOrNull { it.first == itemId }?.second ?: false
