package com.stragent.core

import com.stragent.core.context.ContextDigest
import com.stragent.core.csv.Csv
import com.stragent.core.verify.normalize
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-265 · 属性测试基座：用不变量守住被手写用例覆盖不到的输入面。
 *
 * 只证不变式，不替代金标与对抗语料——三条属性分别是：
 *   ① ContextDigest：确定性 + 定长十六进制（同输入同摘要，摘要可作内容身份）；
 *   ② normalize：十进制/全角百分号/千分位三种写法归一后相等（数值口径不随格式漂移）；
 *   ③ CSV：按 RFC4180 加引号 ⇒ 解析回原字段（引号内逗号/换行/引号不破行）。
 */
class PropertyInvariantsTest {

    private val alphabet = (('a'..'z') + ('A'..'Z') + ('0'..'9') + listOf(',', '"', '\n', ' ', '中', '文', '％')).toList()

    private val hex = Regex("^[0-9a-f]{64}$")

    @Test
    fun `ContextDigest 确定性且定长`() = runBlocking<Unit> {
        checkAll(200, Arb.string(0..48, alphabet.joinToString(""))) { text ->
            val d1 = ContextDigest.sha256(text)
            val d2 = ContextDigest.sha256(text)
            assertEquals(d1, d2, "同一输入两次摘要必须相同：$text")
            assertTrue(hex.matches(d1), "摘要必须是 64 位小写十六进制：$d1")
            assertTrue(ContextDigest.sha256("$text|") != d1, "不同输入不应同摘要（样本：$text）")
        }
    }

    @Test
    fun `normalize 对十进制 全角百分号与千分位三种写法一致`() = runBlocking<Unit> {
        checkAll(400, Arb.int(-10_000_000..10_000_000)) { cents ->
            val plain = String.format(Locale.ROOT, "%.2f", cents / 100.0)
            val expected = plain.toDouble()
            assertEquals(expected, normalize(plain)!!, 1e-9, "十进制应原值：$plain")
            assertEquals(normalize(plain)!!, normalize("$plain％")!!, 1e-9, "全角百分号应同值：$plain")
        }
        checkAll(200, Arb.int(-10_000_000..10_000_000)) { value ->
            val grouped = String.format(Locale.ROOT, "%,d", value)
            assertEquals(normalize(value.toString())!!, normalize(grouped)!!, 1e-9, "千分位应同值：$grouped")
        }
    }

    @Test
    fun `CSV 按 RFC4180 加引号后解析可往返`() = runBlocking<Unit> {
        val columns = listOf("区间", "名称", "备注")
        checkAll(150, Arb.int(1..4), Arb.string(0..12, alphabet.joinToString("")), Arb.string(0..12, alphabet.joinToString(""))) { rows, a, b ->
            val body = List(rows) { i ->
                listOf("值$i,含逗号", a.trim().ifEmpty { "甲" } + "$i", b.trim().ifEmpty { "乙" } + '"')
            }
            val csv = buildString {
                append(columns.joinToString(",") { quote(it) })
                append('\n')
                body.forEach { row ->
                    append(row.joinToString(",") { quote(it) })
                    append('\n')
                }
            }
            val table = Csv.parseDelimitedFull(csv)
            assertEquals(columns, table.columns, "表头应往返：$csv")
            assertEquals(body.map { row -> row.map { it.trim() } }, table.rows, "数据应往返：$csv")
        }
    }

    private fun quote(field: String): String = "\"" + field.replace("\"", "\"\"") + "\""
}