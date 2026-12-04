package com.stragent.core.observability

/**
 * S2.4 · 标准评测事件出口（`gen_ai.evaluation.result`）。
 *
 * 行业背景：OTel GenAI semconv 定义了 `gen_ai.evaluation.result` 事件——门禁/评测
 * 结论挂到事件流上，比各家自造日志格式更通用（观测端一套查询吃所有评测源）。
 *
 * 失败处理（手册分支）：`Otel` 没有 `event` 方法（本仓 OTel 内核只有 span/metrics/
 * logs 三通道），按手册用**结构化日志接口发同名事件**——事件名与字段名保持
 * semconv 拼写，落进结构化日志行（观测端配日志导出即与 span 同流可见）。
 * 若将来 OTel 内核补上 event 通道，emit 改走该通道、字段不变。
 */
object EvalEvents {
    const val NAME = "gen_ai.evaluation.result"
    const val EVAL_NAME = "gen_ai.evaluation.name"
    const val SCORE_VALUE = "gen_ai.evaluation.score.value"
    const val SCORE_LABEL = "gen_ai.evaluation.score.label"

    fun emit(evalName: String, score: Double, label: String) {
        StructuredLogger.getLogger("EvalEvents").info(
            NAME,
            EVAL_NAME to evalName,
            SCORE_VALUE to score.toString(),
            SCORE_LABEL to label,
        )
    }
}
