package com.stragent.core.context

import com.stragent.core.ports.LlmClient
import java.security.MessageDigest

/**
 * core 的显式上下文契约（the upstream host project context-v1 本地补丁）。
 *
 * 宿主把策略、用户指令、数据集、工具结果、历史与运行事实作为带摘要的块传入；core 在入口校验，
 * 并由 [ContextMessageClient] 把信任标签消息插到现有 system 提示之后、user/tool 消息之前。
 * 空 context = 不包装客户端，既有调用零行为差异。
 */
enum class ContextTrust { TRUSTED_POLICY, USER_INSTRUCTION, DATASET, TOOL_RESULT, HISTORY, RUNTIME_FACT }

data class ContextPin(
    val datasetId: String,
    val datasetDigest: String,
    val reportId: String? = null,
    val reportDigest: String? = null,
)

data class ContextBlock(
    val id: String,
    val trust: ContextTrust,
    val content: String,
    /**
     * 正文的 SHA-256。**只用于损坏检测（正文与记录不一致即拒），不是身份认证**：
     * 内容与摘要由同一调用方提供，能改内容的人也能改摘要；防伪造需要签名/MAC，
     * 不在本契约范围内（如实标注，见 T-235）。
     */
    val digest: String = ContextDigest.sha256(content),
)

data class ContextEnvelope(
    val policyHash: String,
    val pin: ContextPin?,
    val blocks: List<ContextBlock>,
)

object ContextDigest {
    fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

object ContextContract {
    fun validate(envelope: ContextEnvelope) {
        requireSha256(envelope.policyHash)
        require(envelope.blocks.map { it.id }.distinct().size == envelope.blocks.size) { "上下文块编号不得重复" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
        val policy = envelope.blocks.filter { it.trust == ContextTrust.TRUSTED_POLICY }
        require(policy.size == 1 && policy.single().digest == envelope.policyHash) { "上下文必须有且只有一份当前策略" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
        envelope.blocks.forEach { block ->
            require(block.id.isNotBlank()) { "上下文块编号不能为空" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
            require(block.digest == ContextDigest.sha256(block.content)) { "上下文块摘要与正文不一致" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
            require(BOUNDARY_TOKENS.none { it in block.content }) { "上下文正文不得伪造信任边界" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
        }
        validatePin(envelope.pin)
    }

    fun messages(envelope: ContextEnvelope): List<Pair<String, String>> {
        validate(envelope)
        return envelope.blocks.map { block ->
            val role = if (block.trust == ContextTrust.TRUSTED_POLICY) "system" else "user"
            role to render(block)
        }
    }

    private fun render(block: ContextBlock): String = buildString {
        append("[[CONTEXT_TRUST=").append(block.trust.name).append(" id=").append(block.id)
        append(" digest=").append(block.digest).append("]]\n")
        append(kotlinx.serialization.json.JsonPrimitive(block.content).toString()).append("\n[[/CONTEXT_TRUST]]")
    }

    private fun validatePin(pin: ContextPin?) {
        if (pin == null) return
        require(pin.datasetId.isNotBlank()) { "上下文固定缺数据集编号" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
        requireSha256(pin.datasetDigest)
        if (pin.reportId != null || pin.reportDigest != null) {
            require(!pin.reportId.isNullOrBlank()) { "上下文固定缺报告编号" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
            requireSha256(requireNotNull(pin.reportDigest))
        }
    }

    private fun requireSha256(value: String) {
        require(value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }) { "摘要必须是 64 位小写 SHA-256" }  // lint:allow zh-first（用户面中文错误文案，D19/D21 语言定位）
    }

    // 开标签与**闭标签**都禁：只挡开标签时，正文里的 `[[/CONTEXT_TRUST]]` 会提前闭合
    // 包装，把后续内容挤到信任标签之外（T-235 负向对照钉住这条）。不整段禁 `[[`——
    // 合法材料里可能出现 wiki 链接等 `[[…]]` 文本，误伤面大于收益。
    private val BOUNDARY_TOKENS = listOf("[[CONTEXT_TRUST=", "[[/CONTEXT_TRUST")
}

/** 在 core 的每次模型调用前注入显式上下文；只包消息，不改变重试、取消或 fallback。 */
class ContextMessageClient(
    private val context: ContextEnvelope,
    private val inner: LlmClient,
) : LlmClient {
    init { ContextContract.validate(context) }

    override fun chat(model: String, messages: List<Pair<String, String>>, temperature: Double, maxTokens: Int) =
        inner.chat(model, merge(messages), temperature, maxTokens)

    override fun streamChat(
        model: String,
        messages: List<Pair<String, String>>,
        temperature: Double,
        maxTokens: Int,
        onToken: ((String) -> Unit)?,
    ) = inner.streamChat(model, merge(messages), temperature, maxTokens, onToken)

    private fun merge(messages: List<Pair<String, String>>): List<Pair<String, String>> {
        val injected = ContextContract.messages(context)
        val firstUser = messages.indexOfFirst { it.first != "system" }
        return if (firstUser < 0) messages + injected
        else messages.take(firstUser) + injected + messages.drop(firstUser)
    }
}
