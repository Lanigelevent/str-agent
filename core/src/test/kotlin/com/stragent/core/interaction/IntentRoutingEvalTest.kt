package com.stragent.core.interaction

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * R-15：意图路由离线评测。
 *
 * 评测集按版本冻结（fixtures/intent-routing/cases.jsonl，150 条）；
 * 改关键词/阈值必须重跑本测试并记录混淆矩阵，不允许调阈值凑绿。
 */
class IntentRoutingEvalTest {

    private data class Case(
        val text: String,
        val hasDataset: Boolean,
        val hasDocument: Boolean,
        val expected: String,
        val acceptableAlt: List<String>,
        val note: String,
    )

    private fun load(): List<Case> {
        val stream = javaClass.getResourceAsStream("/intent-routing/cases.jsonl")
            ?: error("缺少评测集资源 /intent-routing/cases.jsonl")
        return stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() }
            .map { line ->
                val obj = Json.parseToJsonElement(line).jsonObject
                val ctx = obj["context"]!!.jsonObject
                Case(
                    text = obj["text"]!!.jsonPrimitive.content,
                    hasDataset = ctx["hasDataset"]?.jsonPrimitive?.boolean ?: false,
                    hasDocument = ctx["hasDocument"]?.jsonPrimitive?.boolean ?: false,
                    expected = obj["expected"]!!.jsonPrimitive.content,
                    acceptableAlt = obj["acceptableAlt"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                    note = obj["note"]?.jsonPrimitive?.content.orEmpty(),
                )
            }
    }

    @Test
    fun `四类意图评测达到准确率与歧义召回门槛`() {
        val cases = load()
        assertTrue(cases.size in 150..300, "评测集应为 150–300 条，实际 ${cases.size}")
        val confusion = linkedMapOf<String, MutableMap<String, Int>>()
        val errors = mutableListOf<String>()
        var correct = 0
        var ambiguousTotal = 0
        var ambiguousHit = 0
        var reviewTotal = 0
        var reviewToAnalysis = 0
        cases.forEach { case ->
            val decision = IntentRouter.route(
                case.text,
                IntentContext(hasDataset = case.hasDataset, hasDocument = case.hasDocument),
            )
            val actual = if (decision.needsClarification) "ambiguous" else decision.intent.id
            confusion.getOrPut(case.expected) { mutableMapOf() }
                .merge(actual, 1, Int::plus)
            val ok = actual == case.expected || actual in case.acceptableAlt
            if (ok) correct++ else errors.add("${case.text} → $actual（期望 ${case.expected}）")
            if (case.expected == "ambiguous") {
                ambiguousTotal++
                if (actual == "ambiguous") ambiguousHit++
            }
            if (case.expected == "review") {
                reviewTotal++
                if (actual == "analysis") reviewToAnalysis++
            }
        }
        val accuracy = correct.toDouble() / cases.size
        val ambiguousRecall = if (ambiguousTotal == 0) 0.0 else ambiguousHit.toDouble() / ambiguousTotal
        val reviewConfusion = if (reviewTotal == 0) 0.0 else reviewToAnalysis.toDouble() / reviewTotal
        println("intent accuracy=${"%.3f".format(accuracy)} ambiguousRecall=${"%.3f".format(ambiguousRecall)} review→analysis=${"%.3f".format(reviewConfusion)}")
        confusion.forEach { (expected, row) -> println("  $expected -> $row") }
        errors.take(10).forEach { println("  ERR $it") }
        assertTrue(accuracy >= 0.85, "accuracy=$accuracy < 0.85")
        assertTrue(ambiguousRecall >= 0.80, "ambiguous recall=$ambiguousRecall < 0.80")
        assertTrue(reviewConfusion <= 0.10, "review→analysis=$reviewConfusion > 0.10")
    }
}
