package app.chuan

/** Destination is the final slot, whether this is a new shortcut or an existing one. */
internal fun placeShortcut(order: List<String>, id: String, slot: Int): List<String> =
    (order - id).toMutableList().apply { add(slot.coerceIn(0, size), id) }

internal fun savedShortcuts(order: List<String>?, defaults: List<String>): List<String> {
    if (order == null) return defaults
    val valid = order.filter { it in defaults || it.startsWith("sample-") }.distinct()
    return if (order.isNotEmpty() && valid.isEmpty()) defaults else valid
}
