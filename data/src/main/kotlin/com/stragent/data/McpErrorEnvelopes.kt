package com.stragent.data

import com.stragent.core.i18n.Messages
import com.stragent.core.ports.ErrorActions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T-261：`tools/call` 的错误信封（从 McpTaskDispatch 拆出的「errors」层）。
 * 行为与拆分前逐字一致：执行错误是 Result（isError:true），不是协议错误帧。
 */

/**
 * T-079（W-3）：把工具执行异常包装成 `isError` 结果回执（MCP 规范：执行错误进结果、
 * 协议错误走 JSON-RPC error）。回执三件套：
 *   content text    = 错误消息 + 「下一步：动作」（客户端只展示 text 也能看到动作）
 *   structuredContent = {ok:false, error, nextAction}（客户端程序化取动作）
 *   isError = true
 * 调用点在 [tracedTool] 外层——metrics/追踪已按异常记完 error 状态，这里只包装。
 */
internal fun toolErrorEnvelope(e: Exception): JsonObject {
    val message = e.message ?: e.javaClass.simpleName
    val nextAction = ErrorActions.nextAction(message)
    val text = Messages.get("error.next_action_prefix").replace("{0}", "$message\n$nextAction")
    return buildJsonObject {
        // T-163：执行错误也是 Result（isError:true），不是协议错误帧——同样带判别字段
        put("resultType", "complete")
        put(
            "content",
            JsonArray(
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", text)
                    },
                ),
            ),
        )
        put(
            "structuredContent",
            buildJsonObject {
                put("ok", false)
                put("error", message)
                put("nextAction", nextAction)
            },
        )
        put("isError", true)
    }
}
