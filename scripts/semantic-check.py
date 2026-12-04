#!/usr/bin/env python3
"""S3.5：比对仓库语义文件与运行时的哈希。

用法：semantic-check.py <semantic.json>

CI 侧入口：给语义文件算规范化哈希（sort_keys + 紧凑分隔符，ensure_ascii=False），
供发布流水线与运行时导出结果比对。运行时侧的比对在应用内执行
stragent_semantic_check（读文件 + 运行时导出，双侧同口径规范化后哈希）。
"""
import hashlib
import json
import sys
from pathlib import Path


def digest(path: Path) -> str:
    data = json.loads(path.read_text(encoding="utf-8"))
    canonical = json.dumps(data, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def main() -> int:
    if len(sys.argv) < 2:
        print("用法：semantic-check.py <semantic.json>")
        return 2
    target = Path(sys.argv[1])
    if not target.is_file():
        print(f"语义文件不存在：{target}")
        return 1
    print(f"语义文件哈希：{digest(target)}")
    print("提示：与运行时哈希比对需在应用内执行 stragent_semantic_check")
    return 0


if __name__ == "__main__":
    sys.exit(main())
