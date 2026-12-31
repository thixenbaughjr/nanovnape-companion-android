package com.nanovnape.companion.diagnostics

/**
 * Bounded rolling activity log capped at 200 entries (NFR-03).
 */
class ActivityLogBuffer(
    private val maxEntries: Int = MAX_ENTRIES
) {
    companion object {
        const val MAX_ENTRIES = 200
    }

    private val entries = ArrayDeque<String>(maxEntries)

    @Synchronized
    fun append(entry: String) {
        if (maxEntries <= 0) return
        if (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(entry)
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
