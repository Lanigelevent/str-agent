package com.stragent.data

import com.stragent.core.observability.OtelSpanContext
import com.stragent.core.observability.W3cTraceparent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** T-261：任务生命周期里的纯参数解析与错误码映射（从 McpTaskDispatch 拆出的「tasks」层）。 */
internal const val TASKS_EXTENSION_ID = "io.modelcontextprotocol/tasks"

internal fun clientDeclaresTasksExtension(params: JsonObject): Boolean {
    val meta = params["_meta"] as? JsonObject ?: return false
    val capabilities = meta["io.modelcontextprotocol/clientCapabilities"] as? JsonObject ?: return false
    val extensions = capabilities["extensions"] as? JsonObject ?: return false
    return extensions.containsKey(TASKS_EXTENSION_ID)
}

/** 取在途/未过期任务；不存在统一按 -32602 报「未知或已过期」 */
internal fun liveTask(taskStore: McpTaskStore, params: JsonObject, principal: String): McpTaskStore.Task {
    val taskId = taskIdOf(params)
    return taskStore.get(taskId, principal) ?: throw McpInvalidParamsException(unknownTaskMessage(taskId))
}

internal fun taskIdOf(params: JsonObject): String =
    (params["taskId"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        ?: throw McpInvalidParamsException("缺少 taskId（tasks/get|update|cancel 的必填参数）")  // lint:allow zh-first（用户面中文输出，迁自 McpBridge 原基线）

internal fun unknownTaskMessage(taskId: String): String =
    "未知或已过期的任务：$taskId（终态任务保留 ${McpTaskStore.DEFAULT_TTL_MS / 60_000} 分钟后清理）"  // lint:allow zh-first（用户面中文输出，迁自 McpBridge 原基线）

/**
 * 任务 TTL：`ttlMs` 数字优先，其次 `ttl` 的 ISO-8601 时长（`PT30M`）；
 * 都不给返回 null（交给 [McpTaskStore] 用默认值，`tasks/update` 即「续一期」）。
 */
internal fun taskTtlOf(params: JsonObject): Long? {
    (params["ttlMs"] as? JsonPrimitive)?.content?.toLongOrNull()?.let { return it }
    val iso = (params["ttl"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    return runCatching { java.time.Duration.parse(iso).toMillis() }.getOrElse {
        throw McpInvalidParamsException("ttl 不是合法的 ISO-8601 时长：$iso")  // lint:allow zh-first（用户面中文输出，迁自 McpBridge 原基线）
    }
}

/** 解析 `params._meta.traceparent`（W3C trace-context）；缺失/非法一律 null——不阻断调用 */
internal fun traceparentOf(params: JsonObject): OtelSpanContext? {
    val raw = ((params["_meta"] as? JsonObject)?.get("traceparent") as? JsonPrimitive)
        ?.takeIf { it.isString }?.content ?: return null
    return W3cTraceparent.parse(raw)?.toContext()
}

/**
 * T-166：任务失败时给官方 `error.code` 的 JSON-RPC 错误码（按异常类型映射）。
 * 客户端据此区分「改参数能好」（-32602）与「服务端故障」（-32603）。
 */
internal fun errorCodeOf(error: Throwable): Int = when (error) {
    is McpInvalidParamsException -> -32602
    is McpMethodNotFoundException -> -32601
    is McpHeaderMismatchException -> -32020
    is McpUnsupportedProtocolVersionException -> -32022
    is McpRequestCancelledException -> -32800
    else -> McpTaskStore.DEFAULT_ERROR_CODE
}
