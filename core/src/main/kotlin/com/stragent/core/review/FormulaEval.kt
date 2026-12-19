package com.stragent.core.review

/**
 * 轻量单元格公式求值器 —— 只覆盖可确定性复核的子集：
 * 四则运算、括号、单元格引用、区域引用，以及 SUM / AVERAGE / MIN / MAX / COUNT。
 *
 * 不支持 IF / VLOOKUP / 数组公式等（返回 null，由审阅器如实标注「超出确定性求值范围」）。
 * 目的不是替代 Excel，而是抓住「缓存值没重算」这类最常见的送审事故。
 */
object FormulaEval {

    private val CELL_REF = Regex("""^([A-Za-z]+)(\d+)$""")

    /** 求值；无法确定性求值时返回 null */
    fun evaluate(expression: String, cells: Map<String, Double>): Double? {
        val source = expression.trim().removePrefix("=").trim()
        if (source.isEmpty()) return null
        return runCatching { Parser(source, cells).parse() }.getOrNull()
    }

    @Suppress("TooManyFunctions")
    private class Parser(private val source: String, private val cells: Map<String, Double>) {
        private var pos = 0

        fun parse(): Double {
            val value = expr()
            skipSpaces()
            require(pos >= source.length) { "公式未完全解析" }
            return value
        }

        private fun expr(): Double {
            var value = term()
            while (true) {
                skipSpaces()
                when {
                    consume('+') -> value += term()
                    consume('-') -> value -= term()
                    else -> return value
                }
            }
        }

        private fun term(): Double {
            var value = factor()
            while (true) {
                skipSpaces()
                when {
                    consume('*') -> value *= factor()
                    consume('/') -> {
                        val divisor = factor()
                        require(divisor != 0.0) { "除数为 0" }
                        value /= divisor
                    }
                    else -> return value
                }
            }
        }

        private fun factor(): Double {
            skipSpaces()
            if (consume('+')) return factor()
            if (consume('-')) return -factor()
            if (consume('(')) {
                val value = expr()
                skipSpaces()
                require(consume(')')) { "缺少右括号" }
                return value
            }
            if (peek()?.isLetter() == true) {
                val name = readIdentifier()
                skipSpaces()
                if (consume('(')) {
                    if (name.equals("IF", ignoreCase = true)) return ifFunction()
                    return function(name, functionArgs())
                }
                // 单元格引用或区域
                val startRef = name + readRefSuffix()
                skipSpaces()
                if (consume(':')) {
                    skipSpaces()
                    val endRef = readCellRef()
                    return rangeValue(startRef, endRef) ?: error("区域不可求值")
                }
                return cells[startRef.uppercase()] ?: error("单元格 $startRef 无缓存值")
            }
            return number()
        }

        /** 函数参数：区域引用展开成多个值；普通表达式按单值处理 */
        private fun functionArgs(): List<Double> {
            val args = mutableListOf<Double>()
            skipSpaces()
            if (consume(')')) return args
            do {
                skipSpaces()
                val range = tryReadRange()
                if (range != null) {
                    args += range
                } else {
                    args += expr()
                }
                skipSpaces()
            } while (consume(','))
            require(consume(')')) { "缺少函数右括号" }
            return args
        }

        /** 尝试读 `A1:B3` 区域；不是区域时回退位置返回 null */
        private fun tryReadRange(): List<Double>? {
            val saved = pos
            skipSpaces()
            if (peek()?.isLetter() != true) return null
            val name = readIdentifier()
            val suffix = readRefSuffix()
            if (suffix.isEmpty()) {
                pos = saved
                return null
            }
            skipSpaces()
            if (!consume(':')) {
                pos = saved
                return null
            }
            skipSpaces()
            val end = readCellRef()
            val expanded = expandRange(name + suffix, end)
            if (expanded == null) {
                pos = saved
                return null
            }
            return expanded
        }

        /** IF(cond, trueValue, falseValue)：条件只支持数值比较，不做文本/数组语义。 */
        private fun ifFunction(): Double {
            val left = expr()
            skipSpaces()
            val op = readComparison()
            val right = expr()
            skipSpaces()
            require(consume(',')) { "IF 缺少真值分支" }
            val yes = expr()
            skipSpaces()
            require(consume(',')) { "IF 缺少假值分支" }
            val no = expr()
            skipSpaces()
            require(consume(')')) { "IF 缺少右括号" }
            val matched = when (op) {
                ">" -> left > right
                "<" -> left < right
                ">=" -> left >= right
                "<=" -> left <= right
                "=" -> left == right
                "<>" -> left != right
                else -> error("不支持的比较符 $op")
            }
            return if (matched) yes else no
        }

        private fun readComparison(): String {
            for (candidate in listOf(">=", "<=", "<>", ">", "<", "=")) {
                if (source.startsWith(candidate, pos)) {
                    pos += candidate.length
                    return candidate
                }
            }
            error("IF 条件缺少比较符")
        }

        private fun function(name: String, args: List<Double>): Double = when (name.uppercase()) {
            "SUM" -> args.sum()
            "AVERAGE" -> {
                require(args.isNotEmpty()) { "AVERAGE 无参数" }
                args.average()
            }
            "MIN" -> args.minOrNull() ?: error("MIN 无参数")
            "MAX" -> args.maxOrNull() ?: error("MAX 无参数")
            "COUNT" -> args.size.toDouble()
            "COUNTA" -> args.size.toDouble()
            "ABS" -> {
                require(args.size == 1) { "ABS 只接受一个参数" }
                kotlin.math.abs(args[0])
            }
            "ROUND" -> {
                require(args.size == 2) { "ROUND 需要两个参数" }
                val digits = args[1].toInt()
                require(digits in 0..10) { "ROUND 位数需在 0–10" }
                val factor = Math.pow(10.0, digits.toDouble())
                Math.round(args[0] * factor) / factor
            }
            else -> error("不支持的函数 $name")
        }

        /**
         * 区域值在参数解析阶段被展开成多个参数：这里只返回单个单元格值，
         * 区域展开由 [rangeValue] 直接算聚合（SUM 等）。为保持解析器简单，
         * 区域只允许出现在函数参数里，且函数参数会被 [expandRangeArg] 预处理。
         */
        private fun rangeValue(startRef: String, endRef: String): Double? {
            val values = expandRange(startRef, endRef) ?: return null
            return values.sum()
        }

        private fun expandRange(startRef: String, endRef: String): List<Double>? {
            val start = parseRef(startRef) ?: return null
            val end = parseRef(endRef) ?: return null
            val result = mutableListOf<Double>()
            for (row in minOf(start.first, end.first)..maxOf(start.first, end.first)) {
                for (col in minOf(start.second, end.second)..maxOf(start.second, end.second)) {
                    val key = ReviewNumbers.cellName(row, col).uppercase()
                    result += cells[key] ?: return null
                }
            }
            return result
        }

        private fun parseRef(ref: String): Pair<Int, Int>? {
            val match = CELL_REF.find(ref.trim()) ?: return null
            val colText = match.groupValues[1].uppercase()
            var col = 0
            for (ch in colText) {
                col = col * 26 + (ch - 'A' + 1)
            }
            val row = match.groupValues[2].toIntOrNull() ?: return null
            return (row - 1) to (col - 1)
        }

        private fun readIdentifier(): String {
            val start = pos
            while (pos < source.length && (source[pos].isLetter() || source[pos] == '_')) pos++
            return source.substring(start, pos)
        }

        private fun readRefSuffix(): String {
            val start = pos
            while (pos < source.length && source[pos].isDigit()) pos++
            return source.substring(start, pos)
        }

        private fun readCellRef(): String {
            val start = pos
            while (pos < source.length && (source[pos].isLetterOrDigit() || source[pos] == '$')) pos++
            val ref = source.substring(start, pos).replace("$", "")
            require(ref.isNotEmpty()) { "缺少单元格引用" }
            return ref
        }

        private fun number(): Double {
            skipSpaces()
            val start = pos
            while (pos < source.length && (source[pos].isDigit() || source[pos] == '.')) pos++
            require(start < pos) { "缺少数字" }
            return source.substring(start, pos).toDouble()
        }

        private fun peek(): Char? = source.getOrNull(pos)

        private fun skipSpaces() {
            while (pos < source.length && source[pos].isWhitespace()) pos++
        }

        private fun consume(ch: Char): Boolean {
            skipSpaces()
            if (source.getOrNull(pos) == ch) {
                pos++
                return true
            }
            return false
        }
    }
}
