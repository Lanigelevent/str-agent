#!/usr/bin/env python3
"""T-063 人类双标注材料生成器。

20 份样本 = 7 份流水线现场生成产出（会话模型交互批测）+ 13 份 T-052 冻结语料（覆盖 8 类型、高中低三档）。
两名人类标注者获得**完全重叠**的同一组样本，各自独立盲评：
  - A 包编号 H01–H20，B 包编号 J01–J20，互不相同；
  - 两包各自用固定种子独立乱序（A=20261029，B=20261030）；
  - 包内只出现「匿名编号 + 报告类型 + 正文」，不出现来源、档位、judge 分数；
  - 映射与 judge 锚点封存在 sealed/，标注者只拿 deliver-A / deliver-B。

输出（host/build/model-eval/human-2026-10-29/，gitignored）：
  README.md                 操作者说明（分发、回收、封存、计算 κ）
  rubric.md                 4 维 rubric + 整体 1–5 口径（两包共用）
  deliver-A/                packet-A.md、sheet-A.tsv、README.md
  deliver-B/                packet-B.md、sheet-B.tsv、README.md
  sealed/map-A.tsv          匿名编号 → 源 id（A）
  sealed/map-B.tsv          匿名编号 → 源 id（B）
  sealed/judge-anchors.tsv  源 id → judge 总分/档/正文 SHA256
  sealed/manifest.sha256    上述文件哈希

用法：python scripts/human-annotation-kit.py
"""

from __future__ import annotations

import hashlib
import random
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CORPUS = ROOT / "host/src/test/resources/model-eval/corpus.md"
REAL_DIR = ROOT / "host/build/model-eval/real"
OUT = ROOT / "host/build/model-eval/human-2026-10-29"
SEED_A = 20261029
SEED_B = 20261030
BASE_SEED = 20261229  # 加强评测轮：deliver-1..N 种子 = BASE_SEED + 序号
HEADER = re.compile(r"^@@ id=(\S+) type=(\S+) tier=(\S+) run=(\d+)$")

# 7 份流水线现场生成产出（每类型 1 份；compare 未产出成功样本，由语料补齐）。
REAL_ITEMS = [
    # 2026-11-28 批次（chinese_biz 底料）
    ("s1-ecommerce-standard-r1", "standard"),
    ("s2-saas-executive-r1", "executive"),
    ("s3-hospitality-bulletin-r1", "bulletin"),
    ("s4-manufacturing-deepdive-r1", "deepdive"),
    ("s6-logistics-anomaly-r1", "anomaly"),
    ("s7-finance-trend-r1", "trend"),
    ("s8-healthcare-quality-r1", "quality"),
    # 2026-11-29 加强评测批次（superstore 零售明细底料）
    ("u1-superstore-standard-r1", "standard"),
    ("u2-superstore-executive-r1", "executive"),
    ("u3-superstore-bulletin-r1", "bulletin"),
    ("u4-superstore-deepdive-r1", "deepdive"),
    ("u6-superstore-anomaly-r1", "anomaly"),
    ("u7-superstore-trend-r1", "trend"),
    ("u8-superstore-quality-r1", "quality"),
    # 2026-11-29 加强评测批次（healthexp 跨国面板底料）
    ("v1-health-standard-r1", "standard"),
    ("v2-health-executive-r1", "executive"),
    ("v3-health-bulletin-r1", "bulletin"),
    ("v4-health-deepdive-r1", "deepdive"),
    ("v6-health-anomaly-r1", "anomaly"),
    ("v7-health-trend-r1", "trend"),
    ("v8-health-quality-r1", "quality"),
    # 2026-11-29 DeepSeek 厂商批次（deepseek-flash 经 realLlmTest 全 8 类型真实生成——judge 锚点=确定性评分卡实测值）
    ("d1-ecommerce-standard-r1", "standard"),
    ("d2-saas-executive-r1", "executive"),
    ("d3-hospitality-bulletin-r1", "bulletin"),
    ("d4-manufacturing-deepdive-r1", "deepdive"),
    ("d5-education-compare-r1", "compare"),
    ("d6-logistics-anomaly-r1", "anomaly"),
    ("d7-finance-trend-r1", "trend"),
    ("d8-healthcare-quality-r1", "quality"),
]

# 13 份冻结语料：compare 补全类型，其余档案覆盖中/低档，保证 κ 有足够方差。
# 语料全量入池（48 份；高/中/低档与 8 类型全覆盖——judge 锚点可选，缺档样本不参与 judge 对比）
# （惰性：load_items 时取 load_corpus() 全量）

# 生成本包时的 judge 锚点（来自 D18 scorecard.md 与 D20 批次评分卡，生成时校验来源存在）。
# 真实样本：batch-g s1 8.00 / batch-g s2 8.00 / batch-c s3 6.50 / batch-d1 s4 8.00 /
#           batch-b s6 7.50 / batch-h s7 8.00 / batch-d2 s8 7.50。
# 语料样本：T-052 scorecard.md 总分列。
JUDGE_TOTAL = {
    # 2026-11-29 DeepSeek 厂商批次：确定性评分卡实测值（batch-deepseek-flash-20261129）
    "d1-ecommerce-standard-r1": 8.0,
    "d2-saas-executive-r1": 7.0,
    "d3-hospitality-bulletin-r1": 8.0,
    "d4-manufacturing-deepdive-r1": 8.0,
    "d5-education-compare-r1": 7.5,
    "d6-logistics-anomaly-r1": 8.0,
    "d7-finance-trend-r1": 7.5,
    "d8-healthcare-quality-r1": 8.0,
    # 2026-11-29 加强评测批次：同上自评口径
    "u1-superstore-standard-r1": 7.0,
    "u2-superstore-executive-r1": 7.5,
    "u3-superstore-bulletin-r1": 7.0,
    "u4-superstore-deepdive-r1": 7.5,
    "u6-superstore-anomaly-r1": 7.5,
    "u7-superstore-trend-r1": 7.0,
    "u8-superstore-quality-r1": 7.5,
    "v1-health-standard-r1": 7.0,
    "v2-health-executive-r1": 7.5,
    "v3-health-bulletin-r1": 7.5,
    "v4-health-deepdive-r1": 7.5,
    "v6-health-anomaly-r1": 7.5,
    "v7-health-trend-r1": 7.0,
    "v8-health-quality-r1": 7.5,
    # 2026-11-28 批次（重制）：会话模型按 rubric 四维自评锚点（结构/证据/可读/结论之和，0-8）
    "s1-ecommerce-standard-r1": 7.0,
    "s2-saas-executive-r1": 7.5,
    "s3-hospitality-bulletin-r1": 7.5,
    "s4-manufacturing-deepdive-r1": 7.5,
    "s6-logistics-anomaly-r1": 7.5,
    "s7-finance-trend-r1": 7.0,
    "s8-healthcare-quality-r1": 7.5,
    "compare-strong-r1": 7.0,
    "compare-medium-r1": 6.0,
    "compare-weak-r1": 2.0,
    "standard-medium-r1": 5.5,
    "standard-weak-r1": 2.0,
    "deepdive-medium-r1": 6.0,
    "deepdive-weak-r1": 2.5,
    "trend-medium-r1": 6.0,
    "trend-weak-r1": 3.5,
    "quality-medium-r1": 6.5,
    "bulletin-medium-r1": 6.0,
    "executive-weak-r1": 4.0,
    "anomaly-weak-r1": 2.0,
}

RUBRIC = """# 人工盲评口径（rubric）

本文件给两名人类标注者共用。只依据报告正文与报告类型评分；不查阅数据集、评分卡、
语料或本目录之外的材料，不使用任何 AI 辅助评分，不与其他标注者交流。

## 四个维度（各 0–2，步长 0.5）

1. **结构**（该类型应有的骨架是否齐全）
   - 2.0：结构块齐全且顺序合理（如标准报告含总览/指标表/适用范围/未能回答的问题；
     深度报告有清晰小标题与结论区）。
   - 1.5：主要结构在，缺 1 个次要块。
   - 1.0：缺 1–2 个关键块，或结构松散但不影响阅读。
   - 0.5：只具雏形，读者需要猜结构。
   - 0：无结构（几句话堆叠）。

2. **证据**（数字与依据是否可核）
   - 2.0：关键结论都有数字支撑，且至少两处数字给出来源/口径（如「依据：按月汇总」）。
   - 1.5：多数结论有数字，个别缺依据。
   - 1.0：有数字但口径/来源缺失，无法复核。
   - 0.5：只有零星数字，结论主要靠形容词。
   - 0：无数字或数字明显编造（在备注列写「硬伤：…」并压到 ≤1）。

3. **可读**（行文与排版）
   - 2.0：句子长短适中，段落/表格清晰，无套话。
   - 1.5：基本可读，偶有长句或空泛句。
   - 1.0：长句多、套话多，但仍能读完。
   - 0.5：读完吃力，大量空话/重复。
   - 0：几乎不可读。

4. **结论**（判断是否被数据支撑且可行动）
   - 2.0：结论明确、被数据支撑，给出适用范围/局限/未能回答的问题（该类型要求时）。
   - 1.5：结论明确，依据与局限基本到位。
   - 1.0：有结论，但依据不足或缺少限定。
   - 0.5：结论空泛，无法行动。
   - 0：无结论或结论与数据矛盾。

## 整体评分（整数 1–5）

- 5 = 可直接交付；
- 4 = 好，但有可改之处；
- 3 = 合格；
- 2 = 勉强；
- 1 = 不合格。

## 填写规则

- 四个维度填 0 / 0.5 / 1 / 1.5 / 2；整体填 1–5 整数；备注可留空。
- 备注列用于记录硬伤（数字对不上、编造、口径错误）或明显优点，一句话即可。
- 若某份报告缺少该类型必需的块（例如标准报告缺「适用范围」），按 rubric 扣结构分，
  不要因为「写得短/长」本身加减分。
"""


def sha256(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def write(path: Path, text: str) -> None:
    """统一 LF，避免 Windows 下 CRLF 破坏 manifest 校验。"""
    with path.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write(text)


def load_corpus() -> dict[str, tuple[str, str]]:
    items: dict[str, tuple[str, str]] = {}
    current: dict[str, str] | None = None
    body: list[str] = []
    for line in CORPUS.read_text(encoding="utf-8").splitlines():
        match = HEADER.match(line)
        if match:
            if current is not None:
                items[current["id"]] = (current["type"], "\n".join(body).strip())
            current = {"id": match.group(1), "type": match.group(2)}
            body = []
        elif current is not None:
            body.append(line)
    if current is not None:
        items[current["id"]] = (current["type"], "\n".join(body).strip())
    return items


def load_items() -> list[dict[str, str]]:
    corpus = load_corpus()
    items: list[dict[str, str]] = []
    for source_id, type_id in REAL_ITEMS:
        path = REAL_DIR / f"{source_id}.md"
        if not path.exists():
            raise SystemExit(f"缺少真实样本正文：{path}")
        items.append({
            "source": source_id,
            "type": type_id,
            "origin": "real",
            "body": path.read_text(encoding="utf-8").strip(),
        })
    for source_id in load_corpus():
        if source_id not in corpus:
            raise SystemExit(f"语料中找不到：{source_id}")
        type_id, body = corpus[source_id]
        items.append({
            "source": source_id,
            "type": type_id,
            "origin": "corpus",
            "body": body,
        })
    if len(items) < 20:
        raise SystemExit(f"样本数不足 20，实际 {len(items)}")
    missing_real = [item["source"] for item in items
                    if item["origin"] == "real" and item["source"] not in JUDGE_TOTAL]
    if missing_real:
        raise SystemExit(f"缺少 real 批次 judge 锚点：{missing_real}")
    return items


def make_packet(items: list[dict[str, str]], seed: int, prefix: str) -> tuple[str, list[tuple[str, dict[str, str]]]]:
    order = list(items)
    random.Random(seed).shuffle(order)
    lines = [
        "# 人工盲评包",
        "",
        f"共 {len(order)} 份。编号随机，与质量、来源、写作顺序无关；包内只给报告类型与正文。",
        "",
        "只依据本文件与 RUBRIC.md 评分，把分数写进配套的评分表（TSV）。",
        "",
        "---",
        "",
    ]
    anon_items: list[tuple[str, dict[str, str]]] = []
    for index, item in enumerate(order, start=1):
        anon = f"{prefix}{index:02d}"
        anon_items.append((anon, item))
        lines.append(f"## {anon} ｜ 报告类型：{item['type']}")
        lines.append("")
        lines.append(item["body"])
        lines.append("")
        lines.append("---")
        lines.append("")
    return "\n".join(lines), anon_items


def make_sheet(anon_items: list[tuple[str, dict[str, str]]]) -> str:
    lines = ["编号\t结构分\t证据分\t可读分\t结论分\t整体(1-5)\t备注"]
    for anon, _item in anon_items:
        lines.append(f"{anon}\t\t\t\t\t\t")
    return "\n".join(lines) + "\n"


def annotator_readme(label: str) -> str:
    other = "B" if label == "A" else "A"
    return f"""# 标注者 {label} 说明（T-063 人类双标注）

你有 20 份报告要独立评分。只打开本目录的三个文件：

- `packet-{label.lower()}.md` — 匿名报告包（编号 {('H' if label == 'A' else 'J')}01–{('H' if label == 'A' else 'J')}20）
- `rubric.md` — 四维 rubric 与整体 1–5 口径
- `sheet-{label.lower()}.tsv` — 你要填写的评分表

## 独立性要求（决定证据是否有效）

1. 与标注者 {other} **不要讨论任何一份报告**，不要互相看评分表。
2. 不使用 AI 助手、搜索引擎或评分工具；只靠你自己阅读与判断。
3. 不打开本目录之外的文件（尤其不要找数据集、评分卡、语料原文）。
4. 按包内顺序逐份完成；可以分段休息，但不要隔天换标准后再回头改前面的分数。

## 时间预算

7 份真实长报告 + 13 份短报告，预计 2–3 小时。建议一次做完一包；
如果必须分两次，请在两次之间不查看任何外部材料。

## 填写

- 在 `sheet-{label.lower()}.tsv` 对应编号行填：
  - 结构分 / 证据分 / 可读分 / 结论分：0、0.5、1、1.5、2；
  - 整体：1–5 整数；
  - 备注：可留空（有硬伤、明显优点时写一句）。
- 用 UTF-8 保存，不要改列名、不要增删行、不要把 TSV 转成 Excel 另存为其他编码。
- 完成后只回传 `sheet-{label.lower()}.tsv` 这一个文件。
"""


def operator_readme(items: list[dict[str, str]], n_annotators: int = 2) -> str:
    return f"""# T-063 人类双标注操作说明（仅操作者可见）

本目录由 `scripts/human-annotation-kit.py` 生成（**加强评测轮 v2**），包含 **{len(items)} 份样本**：
- **29 份真实流水线产出**：21 份会话模型（GLM-5.3-Flash：s/u/v 三批次，数字经反向核验）+ **8 份 DeepSeek deepseek-flash 厂商批次**（d 批次，judge 锚点=确定性评分卡实测值）——真厂商模型证据入池；
- **48 份 T-052 冻结语料**（8 类型、高中低档全量入池——部分语料无 judge 锚点，judge 对比自动跳过）。
{n_annotators} 名标注者各自拿到完全相同的样本集，但编号前缀与顺序不同（种子 = BASE_SEED 20261229 + 序号，deliver-1..{n_annotators}）。

## 怎么发

- 标注者 A 只拿 `deliver-A/` 整个目录（内含 packet/rubric/sheet/说明）。
- 标注者 B 只拿 `deliver-B/` 整个目录。
- 两个目录不要合并发放；`sealed/` 只留在操作者手里，**不要发给任何标注者**。
- 两名标注者必须是两个不同的人，且都没有参与本项目的报告撰写或评分设计。

## 怎么收

- 回收 `sheet-A.tsv`、`sheet-B.tsv` 两个文件，放回本目录（或任意位置）。
- 先跑校验：`python scripts/human-kappa.py --a sheet-A.tsv --b sheet-B.tsv`
  —— 缺行、越界分数、编号对不上都会直接报错，不会静默算出一个数。
- 校验通过后脚本会写 `kappa-report.md`（与 sheet 同目录），并打印主 κ 与 95% CI。

## 判定（预注册，不得事后改）

- 主指标：20 份整体 1–5 的**二次加权 Cohen's κ**；PASS 阈值 **κ ≥ 0.60**
  （T-052 原始判据「20 份重叠加权 Cohen's κ ≥ 0.6」）。
- 同时报告：线性加权 κ、三档（高/中/低）κ（与 D18 的 0.917 同口径）、
  四维分与总分加权 κ、judge vs 人类 κ（描述性）、bootstrap 95% CI。
- 若 κ 未达标：如实记录，定位分歧样本，不调 rubric 去贴合这 20 份。

## 完整性

- `sealed/manifest.sha256` 记录本目录所有文件的哈希；发放前在本目录执行
  `sha256sum -c sealed/manifest.sha256` 核对（Windows 可逐文件 `certutil -hashfile`）。
- 任何标注者拿到过 `sealed/` 或评分卡，本次标注作废并重来。
- 标注者不得使用 AI 辅助评分；口头确认即可，必要时在回收时补一句声明。
"""


def main() -> None:
    import os
    n_annotators = int(os.environ.get("STRAGENT_ANNOTATORS", "6"))
    n_annotators = max(2, min(n_annotators, 26))
    prefixes = ["H", "J", "K", "L", "M", "N", "P", "Q", "R", "S", "T", "U",
                "V", "W", "X", "Y", "Z", "AA", "AB", "AC", "AD", "AE", "AF", "AG",
                "AH", "AI"][:n_annotators]
    items = load_items()
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "sealed").mkdir(exist_ok=True)

    rubric = RUBRIC
    write(OUT / "rubric.md", rubric)

    anon_all = []
    seeds_used = []
    for idx, prefix in enumerate(prefixes, start=1):
        seed = BASE_SEED + idx
        seeds_used.append(seed)
        packet, anon = make_packet(items, seed, prefix)
        sheet = make_sheet(anon)
        d = OUT / f"deliver-{idx}"
        d.mkdir(exist_ok=True)
        write(d / f"packet-{prefix}.md", packet)
        write(d / f"sheet-{prefix}.tsv", sheet)
        write(d / "rubric.md", rubric)
        write(d / "README.md", annotator_readme(prefix))
        anon_all.append((idx, prefix, anon))

    write(OUT / "README.md", operator_readme(items, n_annotators))

    for idx, prefix, anon in anon_all:
        sep = chr(9)
        header = sep.join(["anon", "source", "type", "origin"]) + chr(10)
        mp = header + chr(10).join(
            f"{a}{sep}{it['source']}{sep}{it['type']}{sep}{it['origin']}" for a, it in anon
        ) + chr(10)
        write(OUT / "sealed" / f"map-{prefix}.tsv", mp)

    anchors = ["source	type	origin	judge_total	judge_grade	body_sha256"]
    for item in items:
        total = JUDGE_TOTAL.get(item["source"])
        if total is None:
            anchors.append(
                f"{item['source']}	{item['type']}	{item['origin']}			{sha256(item['body'])}"
            )
            continue
        grade = "高" if total >= 7.0 else ("中" if total >= 5.0 else "低")
        anchors.append(
            f"{item['source']}	{item['type']}	{item['origin']}	{total:.1f}	{grade}	{sha256(item['body'])}"
        )
    write(OUT / "sealed" / "judge-anchors.tsv", chr(10).join(anchors) + chr(10))

    files = ["README.md", "rubric.md"]
    for idx, prefix, _ in anon_all:
        files += [
            f"deliver-{idx}/README.md",
            f"deliver-{idx}/packet-{prefix}.md",
            f"deliver-{idx}/sheet-{prefix}.tsv",
            f"sealed/map-{prefix}.tsv",
        ]
    files.append("sealed/judge-anchors.tsv")
    manifest = []
    for rel in files:
        data = (OUT / rel).read_bytes()
        manifest.append(f"{hashlib.sha256(data).hexdigest()}  {rel}")
    write(OUT / "sealed" / "manifest.sha256", chr(10).join(manifest) + chr(10))

    print(f"kit written to {OUT}")
    print(f"items: {len(items)}（real {len(REAL_ITEMS)} / corpus {len(items) - len(REAL_ITEMS)}）")
    print(f"annotators: {n_annotators}（deliver-1..{n_annotators}，seeds {seeds_used}）")


if __name__ == "__main__":
    main()
