package com.stragent.core.observability

import java.io.File

/**
 * T-254：按大小轮转的 JSONL 落盘。
 *
 * OTel 的 span/log/metric 文件导出器此前只有 append——长驻进程把磁盘写满。
 * 这里统一口径：超过 [maxBytes] 时滚动为 `.1/.2/...`（最多保留 [keep] 份）。
 * 轮转是 best-effort：rename 失败（Windows 占用）就继续追加，不丢当前行。
 */
internal object RotatingFile {

    fun append(file: File, line: String, maxBytes: Long = 10L * 1024 * 1024, keep: Int = 3) {
        file.parentFile?.mkdirs()
        val incoming = (line + "\n").toByteArray(Charsets.UTF_8).size.toLong()
        if (file.isFile && file.length() + incoming > maxBytes) {
            runCatching {
                for (i in keep - 1 downTo 1) {
                    val src = File(file.parentFile, file.name + "." + i)
                    if (src.isFile) src.renameTo(File(file.parentFile, file.name + "." + (i + 1)))
                }
                file.renameTo(File(file.parentFile, file.name + ".1"))
            }
        }
        file.appendText(line + "\n", Charsets.UTF_8)
    }
}
