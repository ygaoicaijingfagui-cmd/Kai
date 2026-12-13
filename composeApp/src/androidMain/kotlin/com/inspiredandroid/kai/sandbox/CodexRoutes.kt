package com.inspiredandroid.kai.sandbox

import com.inspiredandroid.kai.CodexSource
import com.inspiredandroid.kai.data.DataRepository
import com.inspiredandroid.kai.data.Service
import java.net.URI
import java.security.MessageDigest

internal class CodexRoute(val id: String, val service: Service, val base: String) {
    val fingerprint = MessageDigest.getInstance("SHA-256").digest("${service.id}:$base".toByteArray()).joinToString("") { "%02x".format(it) }
    fun source(repo: DataRepository): CodexSource {
        val listed = repo.getInstanceModels(id, service).value
        val models = listOfNotNull(
            "deepseek-flash".takeIf { service == Service.DeepSeek },
            repo.getInstanceCustomModelId(id).takeIf { repo.getInstanceUseCustomModel(id) },
            listed.find { it.isSelected }?.id, service.defaultModel,
        ) + listed.map { it.id }
        return CodexSource(id, "${service.displayName} · ${URI(base).authority} · ${id.takeLast(5)}",
            models.filter { it.isNotBlank() }.distinct(), service == Service.DeepSeek || service == Service.OpenAI, fingerprint)
    }
}

internal fun DataRepository.codexRoutes() = getConfiguredServiceInstances().mapNotNull { account ->
    val service = Service.fromId(account.serviceId)
    if (service == Service.Free || !service.chatUrl.endsWith("/chat/completions")) return@mapNotNull null
    val id = account.instanceId
    val base = if (service == Service.OpenAICompatible) {
        getInstanceBaseUrl(id, service).trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/responses")
    } else service.chatUrl.removeSuffix("/chat/completions")
    val uri = runCatching { URI(base) }.getOrNull() ?: return@mapNotNull null
    if (uri.host == null || uri.userInfo != null || uri.query != null || uri.fragment != null || '\\' in base) return@mapNotNull null
    if (uri.scheme != "https" && !(uri.scheme == "http" && uri.host in setOf("localhost", "127.0.0.1", "[::1]"))) return@mapNotNull null
    CodexRoute(id, service, base)
}
