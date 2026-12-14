package com.inspiredandroid.kai.tools

import com.inspiredandroid.kai.data.MediaKind
import com.inspiredandroid.kai.data.MediaServiceConfig
import com.inspiredandroid.kai.data.MediaStore
import com.inspiredandroid.kai.data.currentConversationIdOrNull
import com.inspiredandroid.kai.network.tools.ParameterSchema
import com.inspiredandroid.kai.network.tools.Tool
import com.inspiredandroid.kai.network.tools.ToolInfo
import com.inspiredandroid.kai.network.tools.ToolSchema
import kotlin.time.Duration.Companion.minutes

internal class MediaRequest(
    val conversationId: String,
    val choices: List<MediaServiceConfig>,
    val initial: MediaServiceConfig,
    val prompt: String,
    val count: Int,
    val folder: String,
    val stillEnabled: (MediaServiceConfig) -> Boolean,
)

internal fun mediaError(reason: String): Map<String, Any> = mapOf(
    "success" to false,
    "error" to reason,
    "retry" to false,
)

internal object MediaTools {
    private val image = ToolInfo("generate_image", "生成图片", "在聊天中确认后调用已配置的生图服务")
    private val video = ToolInfo("generate_video", "生成视频", "在聊天中确认后调用已配置的视频服务")
    val definitions = listOf(image, video)
    val names = definitions.map { it.id }.toSet()

    fun available(
        store: MediaStore,
        enabled: (String) -> Boolean,
        confirm: suspend (MediaRequest) -> Map<String, Any>,
    ): List<Tool> {
        val kinds = store.services().map { it.kind }
        return MediaKind.entries.mapNotNull { kind ->
            val isImage = kind == MediaKind.IMAGE
            val id = if (isImage) image.id else video.id
            if (kind !in kinds || !enabled(id)) return@mapNotNull null
            val target = if (isImage) "images" else "one video"
            object : Tool {
                override val timeout = 45.minutes
                override val schema = ToolSchema(
                    name = id,
                    description = "Generate $target from text using the user's configured service. Only on explicit user request. " +
                        "The app asks for confirmation and saves locally. Report saved paths. Never retry automatically.",
                    parameters = buildMap {
                        put("prompt", ParameterSchema("string", "Complete visual prompt, no unrelated chat context", true))
                        put("model", ParameterSchema("string", "Exact model ID only if named by the user, otherwise omit", false))
                        if (isImage) put("count", ParameterSchema("integer", "Image count 1 to 8, default 1", false))
                    },
                )

                override suspend fun execute(args: Map<String, Any>): Any {
                    val conversation = currentConversationIdOrNull()?.takeIf { it.isNotBlank() }
                        ?: return mediaError("需要在聊天中确认生成。")
                    if (!enabled(id)) return mediaError("工具已关闭。")
                    val prompt = (args["prompt"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return mediaError("缺少提示词。")
                    if (args.keys.any { it !in schema.parameters }) return mediaError("请只使用工具支持的参数。")
                    val count = if (isImage && "count" in args) {
                        args["count"].toString().toIntOrNull()?.takeIf { it in 1..8 }
                            ?: return mediaError("图片张数应为 1 至 8。")
                    } else 1
                    val choices = store.services().filter { it.kind == kind }
                    val model = (args["model"] as? String)?.trim().orEmpty()
                    val initial = choices.firstOrNull { model.isBlank() || it.model == model }
                        ?: return mediaError("没有匹配的媒体服务，请检查设置 → 媒体。")
                    val folder = store.folder()
                    return confirm(MediaRequest(conversation, choices, initial, prompt, count, folder) { selected ->
                        enabled(id) && selected in choices && selected in store.services() && folder == store.folder()
                    })
                }
            }
        }
    }
}
