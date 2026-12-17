package com.mxlfall.pandora

/** A short, bounded cooldown for unsuccessful thumbnail decodes.
 * Keys include file path, modification time and size. No originals or bitmaps
 * are retained. Use monotonic time so changing the system clock has no effect.
 */
internal class PandoraThumbnailCooldown(
    private val capacity: Int = 512,
    private val delayNanos: Long = 15_000_000_000L,
    private val now: () -> Long = System::nanoTime
) {
    init {
        require(capacity > 0 && delayNanos > 0)
    }

    private val failures = LinkedHashMap<String, Long>(16, 0.75f, true)

    @Synchronized fun blocked(key: String): Boolean {
        val since = failures[key] ?: return false
        if (now() - since < delayNanos) return true
        failures.remove(key)
        return false
    }

    @Synchronized fun record(key: String) {
        failures[key] = now()
        while (failures.size > capacity) failures.remove(failures.keys.first())
    }

    @Synchronized fun forget(key: String) { failures.remove(key) }
    @Synchronized fun clear() { failures.clear() }
}
