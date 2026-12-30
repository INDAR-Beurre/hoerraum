package de.hoerraum

import androidx.annotation.StringRes

enum class SwipeAction(val id: String, @param:StringRes val label: Int) {
    MarkHeard("heard", R.string.swipe_heard),
    MarkUnheard("unheard", R.string.swipe_unheard),
    ToggleSave("save", R.string.swipe_save),
    ToggleQueue("queue", R.string.queue),
    None("none", R.string.swipe_none)
}

internal val defaultSwipeStart = SwipeAction.MarkHeard
internal val defaultSwipeEnd = SwipeAction.MarkUnheard

internal fun swipeAction(value: String?, fallback: SwipeAction): SwipeAction =
    SwipeAction.entries.firstOrNull { it.id == value } ?: fallback
