package com.stragent.core.interaction

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InteractionCoreTest {

    @Test
    fun `四类意图各有强特征路由`() {
        val review = IntentRouter.route("帮我审阅这份方案，看看有没有问题")
        assertEquals(InteractionIntent.REVIEW, review.intent)
        assertTrue(!review.ambiguous, "审阅强特征不应歧义：${review.evidence}")
        assertEquals("stragent_review_document", review.intent.suggestedTool)

        val analysis = IntentRouter.route("分析一下这份数据的同比和区域趋势")
        assertEquals(InteractionIntent.ANALYSIS, analysis.intent)

        val followup = IntentRouter.route("刚才说的华东销售额再算一下", IntentContext(hasDataset = true))
        assertEquals(InteractionIntent.FOLLOWUP, followup.intent)

        val general = IntentRouter.route("你能做什么？")
        assertEquals(InteractionIntent.GENERAL, general.intent)
    }

    @Test
    fun `模糊输入不猜答，返回一个澄清问题`() {
        val decision = IntentRouter.route("看看这个")
        assertTrue(decision.ambiguous)
        assertTrue(decision.needsClarification)
        assertTrue(decision.clarification!!.contains("审阅"))
    }

    @Test
    fun `规则歧义时调用后端模型，模型结果带来源标记`() {
        val model = IntentModel { _, _ -> ModelIntent(InteractionIntent.REVIEW, 0.88, "用户提到材料并要求检查") }
        val decision = IntentRouter.route("帮我看看这个", IntentContext(hasDocument = true), model)
        assertEquals(InteractionIntent.REVIEW, decision.intent)
        assertEquals("model", decision.source)
        assertTrue(!decision.ambiguous)
        assertTrue(decision.evidence.any { it.contains("模型判定") })
    }

    @Test
    fun `模型置信度不足时仍澄清`() {
        val model = IntentModel { _, _ -> ModelIntent(InteractionIntent.ANALYSIS, 0.42, "不确定") }
        val decision = IntentRouter.route("看看这个", model = model)
        assertTrue(decision.ambiguous)
        assertTrue(decision.needsClarification)
        assertTrue(decision.modelError!!.contains("低于阈值"))
    }

    @Test
    fun `一次提示词强化保留原话并补足材料与通道约束`() {
        val decision = IntentRouter.route("帮我看看这个", IntentContext(hasDocument = true))
        val enhanced = PromptEnhancer.enhance("帮我看看这个", decision, IntentContext(hasDocument = true), ResponseChannel.MOBILE)
        assertTrue(enhanced.changed)
        assertTrue(enhanced.prompt.contains("【任务】帮我看看这个"))
        assertTrue(enhanced.prompt.contains("已附材料"))
        assertTrue(enhanced.prompt.contains("手机端"))
        assertTrue(enhanced.notes.any { it.contains("单次强化") })
    }

    @Test
    fun `手机端长段落与超限表格会被收敛`() {
        val paragraph = "这是一段很长的文字。".repeat(30)
        val table = buildString {
            appendLine("| 区域 | 销售额 | 成本 | 利润 | 同比 | 环比 | 备注 |")
            appendLine("|---|---|---|---|---|---|---|")
            repeat(10) { appendLine("| 区域$it | 100 | 50 | 50 | 10% | 5% | 无 |") }
        }
        val shaped = ResponseShaper.shape(paragraph + "\n\n" + table, ResponseChannel.MOBILE)
        assertTrue(shaped.tablesTruncated)
        assertTrue(shaped.text.contains("表格行数/列数超出当前通道上限"))
        assertTrue(shaped.text.lines().any { it.length <= 120 })
    }

    @Test
    fun `语音端去 Markdown 与表格并给口播摘要`() {
        val md = """
            # 结论
            华东销售额 **100 万元**，同比增长 10%。
            | 区域 | 销售额 |
            |---|---|
            | 华东 | 100 |
            [来源](https://example.com)
        """.trimIndent()
        val shaped = ResponseShaper.shape(md, ResponseChannel.VOICE)
        assertTrue(!shaped.text.contains("**"))
        assertTrue(!shaped.text.contains("|---"))
        assertTrue(shaped.text.contains("表格已省略"))
        assertTrue(shaped.voiceSummary!!.contains("华东销售额 100 万元"))
    }
}
