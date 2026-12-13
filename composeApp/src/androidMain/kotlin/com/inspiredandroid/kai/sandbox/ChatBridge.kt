package com.inspiredandroid.kai.sandbox

import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.serialization.json.*

private fun JsonObject.str(name: String) = this[name]?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonElement.text() = if (this is JsonPrimitive) content else jsonArray.joinToString("") {
    require(it.jsonObject.str("type") in setOf("input_text", "output_text", "text"))
    it.jsonObject.str("text")
}

/** One per terminal. Only ordinary function tools are exposed to Chat providers. */
internal class ChatBridge(private val echoReasoning: Boolean) {
    private val reasoning = linkedMapOf<String, String>()

    fun request(body: JsonObject): JsonObject = buildJsonObject {
        put("model", body.getValue("model"))
        put("stream", true)
        putJsonArray("messages") {
            fun message(role: String, text: String) = addJsonObject {
                put("role", role); put("content", text)
            }
            body.str("instructions").takeIf { it.isNotBlank() }?.let { message("system", it) }
            val pending = mutableListOf<JsonObject>()
            fun flushCalls() {
                if (pending.isEmpty()) return
                addJsonObject {
                    put("role", "assistant")
                    reasoning[pending.first().str("call_id")]?.let { put("reasoning_content", it) }
                    putJsonArray("tool_calls") {
                        for (call in pending) addJsonObject {
                            put("id", call.str("call_id")); put("type", "function")
                            putJsonObject("function") {
                                put("name", call.str("name")); put("arguments", call.str("arguments"))
                            }
                        }
                    }
                }
                pending.clear()
            }
            val input = body.getValue("input")
            if (input is JsonPrimitive) message("user", input.content) else for (item in input.jsonArray) {
                val obj = item.jsonObject
                when (obj.str("type")) {
                    "reasoning" -> continue
                    "function_call" -> pending.add(obj)
                    "function_call_output" -> {
                        flushCalls()
                        addJsonObject {
                            put("role", "tool"); put("tool_call_id", obj.str("call_id"))
                            put("content", obj.getValue("output").text())
                        }
                    }
                    "message", "" -> {
                        flushCalls()
                        message(obj.str("role").let { if (it == "developer") "system" else it }, obj.getValue("content").text())
                    }
                    else -> error("Unsupported Codex input")
                }
            }
            flushCalls()
        }
        val functions = body["tools"]?.jsonArray.orEmpty().map { it.jsonObject }.filter { it.str("type") == "function" }
        if (functions.isNotEmpty()) putJsonArray("tools") {
            for (fn in functions) addJsonObject {
                put("type", "function")
                put("function", JsonObject(fn.filterKeys { it in setOf("name", "description", "parameters") }))
            }
        }
    }

    private class Call {
        var id = ""
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    fun stream(input: InputStream, out: OutputStream) {
        val uid = UUID.randomUUID().toString()
        val text = StringBuilder()
        val thought = StringBuilder()
        val calls = sortedMapOf<Int, Call>()
        val items = mutableListOf<JsonObject>()
        var seq = 0
        fun event(type: String, fields: JsonObjectBuilder.() -> Unit) {
            val payload = buildJsonObject { put("type", type); put("sequence_number", seq++); fields() }
            out.write("event: $type\ndata: $payload\n\n".toByteArray())
            out.flush()
        }
        fun response(status: String) = buildJsonObject {
            put("id", "resp_$uid"); put("object", "response"); put("status", status); put("output", JsonArray(items))
        }
        fun part() = buildJsonObject {
            put("type", "output_text"); put("text", text.toString()); putJsonArray("annotations") {}
        }
        fun message(done: Boolean) = buildJsonObject {
            put("type", "message"); put("id", "msg_$uid"); put("role", "assistant")
            put("status", if (done) "completed" else "in_progress")
            putJsonArray("content") { if (done) add(part()) }
        }
        fun finish(item: JsonObject) {
            event("response.output_item.done") { put("output_index", items.size); put("item", item) }
            items.add(item)
        }
        event("response.created") { put("response", response("in_progress")) }
        val reader = input.bufferedReader()
        var reason = ""
        while (true) {
            val line = reader.readLine() ?: break
            if (!line.startsWith("data:")) continue
            val data = line.drop(5).trim()
            if (data == "[DONE]") break
            if (data.isEmpty()) continue
            val chunk = Json.parseToJsonElement(data).jsonObject
            require("error" !in chunk)
            val choice = chunk.getValue("choices").jsonArray.firstOrNull()?.jsonObject ?: continue
            val delta = choice["delta"] as? JsonObject ?: JsonObject(emptyMap())
            if (echoReasoning) thought.append(delta.str("reasoning_content"))
            val fragment = delta.str("content")
            if (fragment.isNotEmpty()) {
                if (text.isEmpty()) {
                    event("response.output_item.added") { put("output_index", 0); put("item", message(false)) }
                    event("response.content_part.added") {
                        put("item_id", "msg_$uid"); put("output_index", 0); put("content_index", 0); put("part", part())
                    }
                }
                text.append(fragment)
                event("response.output_text.delta") {
                    put("item_id", "msg_$uid"); put("output_index", 0); put("content_index", 0); put("delta", fragment)
                }
            }
            for (piece in (delta["tool_calls"] as? JsonArray).orEmpty()) {
                val obj = piece.jsonObject
                val call = calls.getOrPut(obj["index"]?.jsonPrimitive?.int ?: 0) { Call() }
                if (obj.str("id").isNotEmpty()) call.id = obj.str("id")
                val fn = obj["function"] as? JsonObject ?: continue
                call.name.append(fn.str("name")); call.arguments.append(fn.str("arguments"))
            }
            reason = choice.str("finish_reason")
            if (reason.isNotEmpty()) break
        }
        if (reason !in setOf("stop", "tool_calls") || (text.isEmpty() && calls.isEmpty())) {
            event("response.failed") {
                put("response", buildJsonObject {
                    put("id", "resp_$uid"); put("status", "failed")
                    putJsonObject("error") { put("code", "incomplete"); put("message", "模型回复不完整，请检查协议和输出长度。") }
                })
            }
            return
        }
        if (text.isNotEmpty()) {
            event("response.output_text.done") {
                put("item_id", "msg_$uid"); put("output_index", 0); put("content_index", 0); put("text", text.toString())
            }
            event("response.content_part.done") {
                put("item_id", "msg_$uid"); put("output_index", 0); put("content_index", 0); put("part", part())
            }
            finish(message(true))
        }
        for ((index, call) in calls) {
            require(call.name.isNotEmpty())
            val id = call.id.ifEmpty { "call_${uid}_$index" }
            val args = call.arguments.toString().ifEmpty { "{}" }
            Json.parseToJsonElement(args).jsonObject
            if (thought.isNotEmpty()) {
                reasoning[id] = thought.toString()
                if (reasoning.size > 128) reasoning.remove(reasoning.keys.first())
            }
            fun function(done: Boolean) = buildJsonObject {
                put("type", "function_call"); put("id", "fc_${uid}_$index"); put("call_id", id)
                put("name", call.name.toString()); put("arguments", if (done) args else "")
                put("status", if (done) "completed" else "in_progress")
            }
            event("response.output_item.added") { put("output_index", items.size); put("item", function(false)) }
            finish(function(true))
        }
        event("response.completed") { put("response", response("completed")) }
    }
}
