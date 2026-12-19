package com.stragent.host

import java.io.File

/**
 * R-12：审阅本地路径策略。
 *
 * `STRAGENT_REVIEW_ROOT` 配置后，只允许读该目录内的普通文件；`allowAnyPath=true`
 * 显式放行根外路径。解析 realpath 后再比较，符号链接逃逸会被拒绝；目录一律拒绝。
 * 未配置 root 时保持既有行为（不限制），与 `STRAGENT_IMPORT_ROOT` 口径一致。
 */
internal fun enforceReviewPath(
    filePath: String,
    reviewRoot: String?,
    allowAnyPath: Boolean,
) {
    val file = File(filePath)
    if (file.isDirectory) {
        throw IllegalArgumentException("path 指向目录，审阅只接受普通文件：$filePath")
    }
    val target = runCatching { file.toPath().toRealPath() }.getOrElse {
        throw IllegalArgumentException("文件不存在或不可读：$filePath")
    }
    if (allowAnyPath) return
    val root = reviewRoot?.trim()?.takeIf { it.isNotEmpty() } ?: return
    val base = File(root).canonicalFile.toPath()
    if (!target.startsWith(base)) {
        throw IllegalArgumentException(
            "文件不在 STRAGENT_REVIEW_ROOT 允许范围内：$filePath（如确需根外路径，显式传 allowAnyPath=true）",
        )
    }
}
