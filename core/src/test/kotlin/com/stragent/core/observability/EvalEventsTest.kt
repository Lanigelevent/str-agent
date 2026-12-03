package com.stragent.core.observability

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S2.4 · 评测事件出口（`gen_ai.evaluation.result`）。
 *
 * 断言口径：事件名与三个字段按 semconv 拼写落在结构化日志行里（手册失败处理分支：
 * Otel 无 event 通道 → 结构化日志接口发同名事件，字段名保持一致）。
 */
class EvalEventsTest {

    private val captured = mutableListOf<String>()
    private var originalSink: (String) -> Unit = {}

    @BeforeTest
    fun captureSink() {
        captured.clear()
        originalSink = StructuredLogger.globalOut()
        StructuredLogger.setGlobalOut { line -> captured.add(line) }
    }

    @AfterTest
    fun restoreSink() {
        StructuredLogger.setGlobalOut(originalSink)
    }

    @Test
    fun `emit 事件名与字段按 semconv 拼写落进日志行`() {
        EvalEvents.emit("report_gate", 0.0, "failed:hard=2,revisions=2")
        assertEquals(1, captured.size, "一次 emit 一行日志：$captured")
        val line = captured.single()
        assertTrue(line.contains(EvalEvents.NAME), "事件名：$line")
        assertTrue(line.contains(EvalEvents.EVAL_NAME + "\":\"report_gate\""), "评测名：$line")
        assertTrue(line.contains(EvalEvents.SCORE_VALUE + "\":\"0.0\""), "分数：$line")
        assertTrue(line.contains(EvalEvents.SCORE_LABEL + "\":\"failed:hard=2,revisions=2\""), "标签：$line")
    }

    @Test
    fun `常量名与 semconv 拼写一致`() {
        assertEquals("gen_ai.evaluation.result", EvalEvents.NAME)
        assertEquals("gen_ai.evaluation.name", EvalEvents.EVAL_NAME)
        assertEquals("gen_ai.evaluation.score.value", EvalEvents.SCORE_VALUE)
        assertEquals("gen_ai.evaluation.score.label", EvalEvents.SCORE_LABEL)
    }

    @Test
    fun `passed 分数为一零之比`() {
        EvalEvents.emit("bench:numeric-accuracy", 1.0, "passed")
        val line = captured.single()
        assertTrue(line.contains(EvalEvents.SCORE_VALUE + "\":\"1.0\""), "通过率 1.0：$line")
        assertFalse(line.contains(EvalEvents.SCORE_VALUE + "\":\"0.0\""), "不得误写 0.0：$line")
    }
}
