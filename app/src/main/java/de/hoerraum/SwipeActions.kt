package de.hoerraum

enum class SwipeAction(val id: String, val label: String) {
    MarkHeard("heard", "Als gehört"),
    MarkUnheard("unheard", "Als ungehört"),
    ToggleSave("save", "Merkliste"),
    ToggleQueue("queue", "Warteschlange"),
    None("none", "Keine Aktion")
}

internal val defaultSwipeStart = SwipeAction.MarkHeard
internal val defaultSwipeEnd = SwipeAction.MarkUnheard

internal fun swipeAction(value: String?, fallback: SwipeAction): SwipeAction =
    SwipeAction.entries.firstOrNull { it.id == value } ?: fallback
