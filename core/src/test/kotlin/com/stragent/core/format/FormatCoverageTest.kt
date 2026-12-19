package com.stragent.core.format

import kotlin.test.Test
import kotlin.test.assertEquals

/** R-07：格式化工具的全部分支（W1 覆盖率补强）。 */
class FormatCoverageTest {

    @Test
    fun `金额大数时间脱敏与字节`() {
        assertEquals("¥1.23", formatCurrency(123.0))
        assertEquals("1.2万", formatCompactNumber(12_345.0))
        assertEquals("1.0亿", formatCompactNumber(100_000_000.0))
        assertEquals("123", formatCompactNumber(123.0))
        assertEquals("—", formatDateTimeIso("2026-01-01"))
        assertEquals("138****8000", maskPhone("13812348000"))
        assertEquals("12345", maskPhone("12345"))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("2.0 MB", formatBytes(2L * 1024 * 1024))
    }

    @Test
    fun `定点与 JS 数字格式`() {
        assertEquals("1.25", formatFixed(1.245, 2))
        assertEquals("-1.25", formatFixed(-1.245, 2))
        assertEquals("-0.00", formatFixed(-0.0, 2))
        assertEquals("1.0", formatFixed(1.0, 1))
        assertEquals("3", formatJsNumber(3.0))
        assertEquals("3.5", formatJsNumber(3.5))
        assertEquals("1.0E21", formatJsNumber(1e21))
    }
}
