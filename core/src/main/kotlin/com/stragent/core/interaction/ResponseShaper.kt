package com.stragent.core.interaction

/**
 * 呈现层约束 —— 同一份回答按通道收敛，避免「桌面端的排版直接塞进手机/语音」。
 *
 * 规则是确定性的：
 *  - 手机：段落 ≤ 120 字、列表 ≤ 6 条、表格 ≤ 5 列 × 8 行，超出截取并显式说明；
 *  - 语音：去 Markdown/表格/链接，只留可朗读短句，另给一句 `voiceSummary`；
 *  - 桌面：原样返回，不做隐式改写。
 */
enum class ResponseChannel(val id: String, val label: String) {
    DESKTOP("desktop", InteractionText.CHANNEL_DESKTOP),
    MOBILE("mobile", InteractionText.CHANNEL_MOBILE),
    VOICE("voice", InteractionText.CHANNEL_VOICE);

    companion object {
        fun from(value: String?): ResponseChannel =
            entries.firstOrNull { it.id.equals(value?.trim(), ignoreCase = true) } ?: DESKTOP
    }
}

data class ShapePolicy(
    val maxParagraphChars: Int,
    val maxBullets: Int,
    val maxTableRows: Int,
    val maxTableCols: Int,
    val maxChars: Int,
)

data class ShapedResponse(
    val channel: ResponseChannel,
    val text: String,
    val voiceSummary: String? = null,
    val tablesTruncated: Boolean = false,
    val truncated: Boolean = false,
    val notes: List<String> = emptyList(),
)

object ResponseShaper {

    private val TRIPLE_NEWLINE = Regex("""\n{3,}""")
    private val SENTENCE_SPLIT = Regex("""(?<=[。！？!?；;])""")
    private val CODE_BLOCK = Regex("""```[\s\S]*?```""")
    private val IMAGE_LINK = Regex("""!\[([^\]]*)]\([^)]*\)""")
    private val MD_LINK = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val HEADING = Regex("""^\s{0,3}#{1,6}\s*""", RegexOption.MULTILINE)
    private val EMPHASIS = Regex("""\*\*|__|`|~~""")
    private val QUOTE = Regex("""^\s*>\s?""", RegexOption.MULTILINE)
    private val BULLET = Regex("""^\s*[-*+]\s+""", RegexOption.MULTILINE)
    private val WHITESPACE = Regex("""\s+""")

    fun policy(channel: ResponseChannel): ShapePolicy = when (channel) {
        ResponseChannel.DESKTOP -> ShapePolicy(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE)
        ResponseChannel.MOBILE -> ShapePolicy(120, 6, 8, 5, 4000)
        ResponseChannel.VOICE -> ShapePolicy(80, 4, 0, 0, 800)
    }

    @Suppress("CyclomaticComplexMethod")
    fun shape(markdown: String, channel: ResponseChannel): ShapedResponse {
        if (channel == ResponseChannel.DESKTOP) {
            return ShapedResponse(channel, markdown)
        }
        val policy = policy(channel)
        val notes = mutableListOf<String>()
        var tablesTruncated = false
        val lines = markdown.lines()
        val output = mutableListOf<String>()
        var index = 0
        var bulletCount = 0
        var inBullets = false

        while (index < lines.size) {
            val line = lines[index]
            if (line.trimStart().startsWith("|")) {
                val table = mutableListOf<String>()
                while (index < lines.size && lines[index].trimStart().startsWith("|")) {
                    table.add(lines[index])
                    index++
                }
                val shaped = shapeTable(table, policy)
                if (shaped.second) tablesTruncated = true
                output.addAll(shaped.first)
                output.add("")
                continue
            }
            if (line.trimStart().startsWith("- ") || line.trimStart().startsWith("* ")) {
                if (!inBullets) {
                    inBullets = true
                    bulletCount = 0
                }
                bulletCount++
                if (bulletCount <= policy.maxBullets) {
                    output.add(line)
                } else if (bulletCount == policy.maxBullets + 1) {
                    output.add("- …（列表已截取）")
                }
                index++
                continue
            }
            inBullets = false
            when {
                line.isBlank() -> output.add("")
                channel == ResponseChannel.VOICE -> output.add(stripMarkdown(line))
                line.trimStart().startsWith("#") -> output.add(line)
                else -> output.addAll(wrapLongLine(line, policy.maxParagraphChars))
            }
            index++
        }

        val joined = output.joinToString("\n").replace(TRIPLE_NEWLINE, "\n\n").trim()
        val limited = if (joined.length > policy.maxChars) {
            notes.add(InteractionText.TEXT_TRUNCATED)
            joined.take(policy.maxChars) + "\n\n…"
        } else {
            joined
        }
        val voiceSummary = if (channel == ResponseChannel.VOICE) {
            val summary = stripMarkdown(markdown).take(300)
            if (summary.length < stripMarkdown(markdown).length) "$summary……" else summary
        } else {
            null
        }
        return ShapedResponse(
            channel = channel,
            text = limited,
            voiceSummary = voiceSummary,
            tablesTruncated = tablesTruncated,
            truncated = joined.length > policy.maxChars,
            notes = notes,
        )
    }

    private fun shapeTable(lines: List<String>, policy: ShapePolicy): Pair<List<String>, Boolean> {
        if (policy.maxTableRows == 0) {
            return listOf(InteractionText.VOICE_TABLE_OMITTED) to true
        }
        val rows = lines.map { line ->
            line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
        }
        val header = rows.firstOrNull().orEmpty()
        val separator = rows.getOrNull(1)?.takeIf { row -> row.all { it.all { ch -> ch == '-' || ch == ':' || ch == ' ' } } }
        val body = if (separator != null) rows.drop(2) else rows.drop(1)
        val truncatedCols = header.size > policy.maxTableCols
        val truncatedRows = body.size > policy.maxTableRows
        val keptHeader = header.take(policy.maxTableCols)
        val keptBody = body.take(policy.maxTableRows).map { it.take(policy.maxTableCols) }
        val out = mutableListOf<String>()
        out.add("| " + keptHeader.joinToString(" | ") + " |")
        out.add("|" + keptHeader.joinToString("|") { "---" } + "|")
        keptBody.forEach { row ->
            val padded = List(keptHeader.size) { i -> row.getOrNull(i).orEmpty() }
            out.add("| " + padded.joinToString(" | ") + " |")
        }
        if (truncatedRows || truncatedCols) {
            out.add("")
            out.add("（" + InteractionText.TABLE_TRUNCATED + "）")
        }
        return out to (truncatedRows || truncatedCols)
    }

    private fun wrapLongLine(line: String, maxChars: Int): List<String> {
        if (line.length <= maxChars) return listOf(line)
        val sentences = line.split(SENTENCE_SPLIT).filter { it.isNotBlank() }
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (sentence in sentences) {
            if (current.isNotEmpty() && current.length + sentence.length > maxChars) {
                out.add(current.toString().trim())
                current.setLength(0)
            }
            if (sentence.length > maxChars) {
                var rest = sentence
                while (rest.length > maxChars) {
                    out.add(rest.take(maxChars))
                    rest = rest.drop(maxChars)
                }
                current.append(rest)
            } else {
                current.append(sentence)
            }
        }
        if (current.isNotBlank()) out.add(current.toString().trim())
        return out
    }

    /** 语音/纯文本化：去 Markdown 标记、链接与表格分隔行 */
    fun stripMarkdown(text: String): String = text
        .replace(CODE_BLOCK, " ")
        .replace(IMAGE_LINK, "$1")
        .replace(MD_LINK, "$1")
        .replace(HEADING, "")
        .replace(EMPHASIS, "")
        .replace(QUOTE, "")
        .replace(BULLET, "")
        .replace(WHITESPACE, " ")
        .trim()
}
