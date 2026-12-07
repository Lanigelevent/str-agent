package com.stragent.host

import com.stragent.core.ports.AgentTool
import com.stragent.agent.plugin.StrAgentPlugin
import com.stragent.core.observability.StrAgentMetrics
import com.stragent.data.AbilityDatasets
import com.stragent.data.McpRequestCancellation
import com.stragent.data.StoredChart
import com.stragent.core.trace.stepIndicesMentioning
import com.stragent.core.report.ReportLanguage
import com.stragent.core.report.ReportLib
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * T-067：数据面注入信号——数据集 + 召回记忆 + 语义术语一起扫。
 * 纪律：命中 ≠ 拦截（数据仍是数据，统计与白名单零改动），只做回执可见性。
 */
internal fun collectInjectionSignals(
    dataset: com.stragent.core.dataset.Dataset,
    recalled: List<com.stragent.core.memory.MemoryFact>,
    semanticTerms: List<com.stragent.core.semantic.SemanticTerm>,
): List<com.stragent.core.security.InjectionSignal> = buildList {
    addAll(com.stragent.core.security.PromptInjectionHeuristics.scanDataset(dataset).signals)
    recalled.forEachIndexed { index, fact ->
        addAll(com.stragent.core.security.PromptInjectionHeuristics.scanText(fact.text, "记忆[$index]"))  // lint:allow zh-first（用户面中文输出，D19/D21）
    }
    semanticTerms.forEach { term ->
        addAll(com.stragent.core.security.PromptInjectionHeuristics.scanText(term.name, "语义术语[${term.name.take(20)}]"))  // lint:allow zh-first（用户面中文输出，D19/D21）
        addAll(com.stragent.core.security.PromptInjectionHeuristics.scanText(term.definition, "语义术语定义[${term.name.take(20)}]"))  // lint:allow zh-first（用户面中文输出，D19/D21）
    }
}

/** 信号 → 回执字段（紧凑字符串：`R2(系统标记伪装)@第5行[列:备注]: sample…`；只带前 10 条） */
internal fun injectionSignalsJson(signals: List<com.stragent.core.security.InjectionSignal>): JsonArray =
    JsonArray(
        signals.take(10).map { signal ->
            JsonPrimitive("${signal.rule}(${signal.ruleName})@${signal.location}: ${signal.sample}")
        },
    )


/** 取字符串参数（JSON 字符串或原始字面量都认） */
internal fun JsonObject.stringArg(key: String): String? {
    val element = this[key] ?: return null
    val primitive = element as? JsonPrimitive ?: return null
    if (!primitive.isString) return null
    return primitive.content.takeIf { it.isNotBlank() }
}

/** 抽样口径 → JSON（报告/追问回包共用）：数字是样本口径这件事必须随回包可见，不藏在提示词里 */
internal fun samplingJson(info: com.stragent.core.dataset.SamplingInfo, sampleRows: Int): JsonObject = buildJsonObject {
    put("method", info.method)
    put("step", info.step)
    put("targetRows", info.targetRows)
    put("sampleRows", sampleRows)
    put("totalRows", info.totalRows)
    put("fingerprint", info.fingerprint)
    put(
        "notice",
        "本结果基于源文件 ${info.totalRows} 行的确定性系统抽样（每 ${info.step} 行取 1 行，共 $sampleRows 行），" +  // lint:allow zh-first（用户面中文输出，D19/D21）
            "是样本口径、不是全量；明细行回链见 stragent_list_rows 的 sourceRow 字段。",  // lint:allow zh-first（用户面中文输出，D19/D21）
    )
}
