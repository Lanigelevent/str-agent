#!/usr/bin/env python3
"""T-187：准备 ChartQAPro 子集题面与图片（外部视觉评测基准，vision 门控）。

数据不进仓（上游未声明许可；bench/external/data/ 已在 .gitignore）。本脚本做三件事：
  1. 经 HF datasets-server 的 /rows 分页接口读取上游 test split（stdlib，无需 datasets/pyarrow）；
  2. 图片字段即 base64（JPEG/PNG），按 sha256 去重落到 <dest>/images/；
  3. 生成 <dest>/manifest.json（套件 schema，见 bench/external/chartqapro/manifest.json）
     与 <dest>/checksums.json（逐图 sha256，--check-only 用）。

用法：
  python scripts/fetch-chartqapro.py                   # 全量 1,948 题（约 190MB 传输）
  python scripts/fetch-chartqapro.py --limit 50        # 只取前 50 题
  python scripts/fetch-chartqapro.py --types Factoid   # 只取某些 Question Type（逗号分隔）
  python scripts/fetch-chartqapro.py --dry-run         # 只读题面统计，不落图片
  python scripts/fetch-chartqapro.py --check-only      # 只校验已有题面与图片（不联网）
  python scripts/fetch-chartqapro.py --rows-json r.json   # 离线：读已取回的 /rows 响应（对象或数组）
  --dest 或环境变量 STRAGENT_BENCH_CHARTQAPRO_DIR 指定目录（默认 bench/external/data/chartqapro，
  须与套件运行时读取的目录一致）。

来源：ChartQAPro（Masry et al., 2025）
  https://huggingface.co/datasets/ahmed-masry/ChartQAPro
  https://github.com/vis-nlp/ChartQAPro
  arXiv 2504.05506
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import os
import re
import sys
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DEST = ROOT / "bench" / "external" / "data" / "chartqapro"
DATASET = "ahmed-masry/ChartQAPro"
ROWS_URL = "https://datasets-server.huggingface.co/rows"
PAGE = 100  # datasets-server 单页上限
LIST_SEP = re.compile(r"[,，;；、|]")
DEFAULT_TOLERANCE = 0.05


def http_json(url: str, timeout: int = 120) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "str-agent-bench/1.0 (T-187 fetch)"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def sniff_image(data: bytes) -> str:
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "png"
    if data.startswith(b"\xff\xd8\xff"):
        return "jpg"
    if data[:6] in (b"GIF87a", b"GIF89a"):
        return "gif"
    if data.startswith(b"RIFF") and data[8:12] == b"WEBP":
        return "webp"
    if data.startswith(b"BM"):
        return "bmp"
    return "bin"


def to_number(text: str) -> float | None:
    cleaned = text.strip().strip("%$￥").replace(",", "")
    try:
        return float(cleaned)
    except ValueError:
        return None


def classify(answer: str) -> str:
    """gold 形态：list（分隔符拆出 ≥2 项）/ number（整体可解析为数字）/ text。"""
    parts = [p for p in LIST_SEP.split(answer.strip()) if p.strip()]
    if len(parts) >= 2:
        return "list"
    if to_number(answer) is not None:
        return "number"
    return "text"


def as_text(value) -> str:
    """上游 Question / Answer / Year 是 List[string] 特征；取全部元素拼成一行。"""
    if isinstance(value, list):
        return " ".join(str(v) for v in value if v is not None).strip()
    return "" if value is None else str(value).strip()


def fetch_rows(limit: int) -> list[dict]:
    rows: list[dict] = []
    offset = 0
    while True:
        url = f"{ROWS_URL}?dataset={DATASET}&config=default&split=test&offset={offset}&length={PAGE}"
        data = http_json(url)
        page = data.get("rows", [])
        rows.extend(page)
        total = data.get("num_rows_total")
        offset += len(page)
        print(f"  rows {offset}/{total if total is not None else '?'}", file=sys.stderr)
        if not page or (total is not None and offset >= total) or (limit and offset >= limit):
            break
    return rows[:limit] if limit else rows


def load_rows_from_json(path: Path, limit: int) -> list[dict]:
    """离线入口：读一份（或多份拼接成数组的）/rows 响应——出网受限的机器用其它通道取回再喂入。"""
    raw = json.loads(path.read_text(encoding="utf-8"))
    pages = raw if isinstance(raw, list) else [raw]
    rows: list[dict] = []
    for page in pages:
        rows.extend(page.get("rows", []))
    return rows[:limit] if limit else rows


def build(rows: list[dict], types: set[str], answer_types: set[str], dest: Path, dry_run: bool) -> tuple[list[dict], dict, int]:
    images_dir = dest / "images"
    tasks: list[dict] = []
    checksums: dict[str, str] = {}
    skipped_type = 0
    for item in rows:
        row = item.get("row", {})
        qtype = as_text(row.get("Question Type"))
        if types and qtype not in types:
            skipped_type += 1
            continue
        answer = as_text(row.get("Answer"))
        if not answer:
            continue
        answer_type = classify(answer)
        if answer_types and answer_type not in answer_types:
            skipped_type += 1
            continue
        image_b64 = row.get("image") or ""
        if not image_b64:
            continue
        raw = base64.b64decode(image_b64)
        sha = hashlib.sha256(raw).hexdigest()
        name = f"{sha[:16]}.{sniff_image(raw)}"
        if not dry_run:
            images_dir.mkdir(parents=True, exist_ok=True)
            path = images_dir / name
            if not path.exists():
                path.write_bytes(raw)
        checksums[name] = sha
        tasks.append(
            {
                "id": f"cqp-{item.get('row_idx', len(tasks)):04d}",
                "image": f"images/{name}",
                "question": as_text(row.get("Question")),
                "answer": answer,
                "answerType": answer_type,
                "tolerance": DEFAULT_TOLERANCE,
                "questionType": qtype,
            }
        )
    return tasks, checksums, skipped_type


def write_outputs(dest: Path, tasks: list[dict], checksums: dict[str, str], limit: int, types: set[str], answer_types: set[str]) -> None:
    dest.mkdir(parents=True, exist_ok=True)
    manifest = {
        "suite": "external-chartqapro-vision",
        "source": f"{DATASET} (test split) · https://github.com/vis-nlp/ChartQAPro · arXiv 2504.05506",
        "generatedAt": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "generatedBy": "scripts/fetch-chartqapro.py",
        "subset": {"limit": limit or None, "types": sorted(types) or None, "answerTypes": sorted(answer_types) or None},
        "tasks": tasks,
    }
    (dest / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (dest / "checksums.json").write_text(
        json.dumps({"_comment": "images/<name> -> sha256（--check-only 逐图校验；换数据集版本须重取）", "images": checksums},
                   ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


def check(dest: Path) -> int:
    manifest_path = dest / "manifest.json"
    checksums_path = dest / "checksums.json"
    if not manifest_path.is_file():
        print(f"[SKIP] 题面未接入：{manifest_path} 不存在（先运行 python scripts/fetch-chartqapro.py）")
        return 0
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    checksums = json.loads(checksums_path.read_text(encoding="utf-8"))["images"] if checksums_path.is_file() else {}
    tasks = manifest.get("tasks", [])
    problems: list[str] = []
    seen: set[str] = set()
    for task in tasks:
        rel = task["image"]
        if rel in seen:
            continue
        seen.add(rel)
        path = dest / rel
        if not path.is_file():
            problems.append(f"缺图片 {rel}")
            continue
        expected = checksums.get(path.name)
        if expected and hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            problems.append(f"图片哈希不符 {rel}（截断或换版本，重新取数）")
    if problems:
        print(f"[FAIL] {len(problems)} 处问题：")
        for p in problems[:20]:
            print(f"  - {p}")
        return 1
    by_type: dict[str, int] = {}
    for task in tasks:
        by_type[task["answerType"]] = by_type.get(task["answerType"], 0) + 1
    print(f"[OK] {len(tasks)} 题 / {len(seen)} 图 校验一致；answerType 分布 {by_type}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dest", default=os.environ.get("STRAGENT_BENCH_CHARTQAPRO_DIR") or str(DEFAULT_DEST))
    parser.add_argument("--limit", type=int, default=0, help="只取前 N 题（0 = 全量）")
    parser.add_argument("--types", default="", help="只取这些 Question Type（逗号分隔，区分大小写）")
    parser.add_argument("--answer-types", default="", help="只取这些 gold 形态（number,text,list 逗号分隔）；抽取链对 number/list 最有意义")
    parser.add_argument("--check-only", action="store_true", help="只校验已有题面与图片，不联网")
    parser.add_argument("--dry-run", action="store_true", help="只读题面统计，不落图片、不写文件")
    parser.add_argument("--rows-json", default="", help="离线：从文件读 /rows 响应（单个对象或多个对象组成的数组），不联网")
    args = parser.parse_args()
    dest = Path(args.dest).resolve()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")

    if args.check_only:
        return check(dest)

    types = {t.strip() for t in args.types.split(",") if t.strip()}
    answer_types = {t.strip() for t in args.answer_types.split(",") if t.strip()}
    if args.rows_json:
        rows = load_rows_from_json(Path(args.rows_json), args.limit)
    else:
        print(f"读取 {DATASET} test split ...", file=sys.stderr)
        rows = fetch_rows(args.limit)
    tasks, checksums, skipped_type = build(rows, types, answer_types, dest, args.dry_run)
    by_type: dict[str, int] = {}
    by_qtype: dict[str, int] = {}
    for task in tasks:
        by_type[task["answerType"]] = by_type.get(task["answerType"], 0) + 1
        by_qtype[task["questionType"]] = by_qtype.get(task["questionType"], 0) + 1
    print(f"题面 {len(tasks)} 题 / {len(checksums)} 图（按类型过滤掉 {skipped_type} 题）")
    print(f"answerType 分布 {by_type}")
    print(f"Question Type 分布 {by_qtype}")
    if args.dry_run:
        print("[DRY-RUN] 未写入任何文件")
        return 0
    write_outputs(dest, tasks, checksums, args.limit, types, answer_types)
    print(f"[OK] 已写入 {dest / 'manifest.json'}、{dest / 'checksums.json'}，图片在 {dest / 'images'}")
    print("套件读取该目录（STRAGENT_BENCH_CHARTQAPRO_DIR 或默认路径）；vision 后端未配置时套件仍显式 SKIP")
    return 0


if __name__ == "__main__":
    sys.exit(main())
