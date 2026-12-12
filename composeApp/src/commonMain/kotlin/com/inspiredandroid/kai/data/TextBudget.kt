package com.inspiredandroid.kai.data

// Approximate text tokens only. Never use as provider billing data.
internal fun estimatedTextTokens(text: String): Long {
    var quarters = 0L
    for (ch in text) {
        quarters += when {
            ch.code < 128 -> 1L
            ch.code in 0x2E80..0x9FFF || ch.code in 0xFF00..0xFFEF -> 4L
            else -> 2L
        }
    }
    return (quarters + 3L) / 4L
}
