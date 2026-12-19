package com.stragent.core.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** R-10：IF / ROUND / ABS / COUNTA 的确定性求值分支。 */
class FormulaEvalCoverageTest {

    private val cells = mapOf("A1" to 1.0, "B1" to 12.345, "C1" to -2.0)

    @Test
    fun `IF 真值与假值分支`() {
        assertEquals(12.3, FormulaEval.evaluate("=IF(A1>0,ROUND(B1,1),ABS(C1))", cells)!!, 1e-9)
        assertEquals(2.0, FormulaEval.evaluate("=IF(A1<0,ROUND(B1,1),ABS(C1))", cells)!!, 1e-9)
        assertEquals(1.0, FormulaEval.evaluate("=IF(A1=1,1,0)", cells))
        assertEquals(1.0, FormulaEval.evaluate("=IF(A1>=1,1,0)", cells))
        assertEquals(1.0, FormulaEval.evaluate("=IF(A1<=1,1,0)", cells))
        assertEquals(1.0, FormulaEval.evaluate("=IF(A1<>2,1,0)", cells))
    }

    @Test
    fun `ABS COUNTA 与非法分支`() {
        assertEquals(2.0, FormulaEval.evaluate("=ABS(C1)", cells))
        assertEquals(3.0, FormulaEval.evaluate("=COUNTA(A1,B1,C1)", cells))
        assertEquals(3.0, FormulaEval.evaluate("=A1:B1", mapOf("A1" to 1.0, "B1" to 2.0)))
        assertNull(FormulaEval.evaluate("=SUM(B)", cells))
        assertNull(FormulaEval.evaluate("=SUM(B2:Z9)", cells))
        assertNull(FormulaEval.evaluate("=IF(A1,1,0)", cells))
        assertNull(FormulaEval.evaluate("=ROUND(B1)", cells))
        assertNull(FormulaEval.evaluate("=ABS(A1,B1)", cells))
        assertNull(FormulaEval.evaluate("=UNKNOWN(A1)", cells))
    }
}
