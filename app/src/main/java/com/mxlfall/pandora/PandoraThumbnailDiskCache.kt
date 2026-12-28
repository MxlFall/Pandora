package com.mxlfall.pandora

import java.io.File

/** App-owned thumbnail cache. One initial catalogue, then incremental accounting;
 * batched LRU eviction avoids repeatedly enumerating thousands of files. */
internal class PandoraThumbnailDiskCache(
    private val directory: File,
    private val reserveBytes: Long = 256L * 1024 * 1024
) {
    private val validName = Regex("[a-f0-9-]{36}(\\.px\\d+)?")
    private val entries = LinkedHashMap<String, Long>(64, .75f, true)
    private var indexed = false
    private var total = 0L
    private fun initialize() {
        if (indexed) return
        directory.mkdirs()
        val files = directory.listFiles()?.filter { validName.matches(it.name) && it.isFile }
            ?.sortedBy { it.lastModified() }.orEmpty()
        for (file in files) { val size = file.length(); entries[file.name] = size; total += size }
        indexed = true
    }
    private fun maxEntries(limit: Long): Int = if (limit <= 0) 0 else
        (limit / 4096).coerceIn(1024L, 65536L).toInt()

    @Synchronized fun read(key: String, limit: Long): ByteArray? {
        if (limit <= 0 || !validName.matches(key)) return null
        val file = File(directory, key)
        if (!file.isFile || file.length() !in 1L..2_000_000L) return null
        val bytes = file.readBytes()
        if (indexed) entries[key] // update in-memory LRU without filesystem enumeration
        val now = System.currentTimeMillis()
        if (now - file.lastModified() > 3600000L) file.setLastModified(now)
        return bytes
    }

    private fun evict(limit: Long, batch: Boolean) {
        val countLimit = maxEntries(limit)
        if (total <= limit && entries.size <= countLimit) return
        val targetBytes = if (batch) limit * 9 / 10 else limit
        val targetCount = if (batch) countLimit * 9 / 10 else countLimit
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && (total > targetBytes || entries.size > targetCount)) {
            val entry = iterator.next()
            val file = File(directory, entry.key)
            if (!file.exists() || file.delete()) { total -= entry.value; iterator.remove() }
        }
    }

    @Synchronized fun write(key: String, bytes: ByteArray, limit: Long) {
        if (limit <= 0 || bytes.isEmpty() || bytes.size > 2_000_000 ||
            bytes.size.toLong() > limit || !validName.matches(key)) return
        initialize()
        if (directory.usableSpace < reserveBytes) return
        val file = File(directory, key)
        if (file.isFile && file.length() in 1L..2_000_000L) {
            if (!entries.containsKey(key)) { entries[key] = file.length(); total += file.length() }
            else entries[key]
        } else {
            val temp = File(directory, "$key.part")
            try {
                temp.writeBytes(bytes)
                if (temp.renameTo(file)) {
                    total += bytes.size - (entries.remove(key) ?: 0L)
                    entries[key] = bytes.size.toLong()
                }
            } finally { temp.delete() }
        }
        evict(limit, true)
    }

    @Synchronized fun prune(limit: Long) {
        initialize()
        evict(limit, false)
    }
}
