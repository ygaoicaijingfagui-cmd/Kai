package com.inspiredandroid.kai.data

/**
 * Wire protocol a service instance talks to its provider with.
 *
 * [AUTO] is the historical behaviour: chat completions everywhere except the server/model pairs
 * that [requiresResponsesApi] detects. [CHAT] and [RESPONSES] let the user force a protocol for
 * sites that only implement one of them (Responses-only relays are the common case).
 */
enum class ApiProtocol(val key: String) {
    AUTO("auto"),
    CHAT("chat"),
    RESPONSES("responses"),
    ;

    companion object {
        fun fromKey(key: String?): ApiProtocol = entries.firstOrNull { it.key == key } ?: AUTO
    }
}
