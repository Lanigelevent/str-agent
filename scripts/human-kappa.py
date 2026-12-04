#!/usr/bin/env python3
"""T-063 人类双标注 κ 计算器。

读取两名人类标注者回传的 sheet-A.tsv / sheet-B.tsv，按 sealed/map-*.tsv 落回源 id，
计算：
  - 主指标：20 份整体 1–5 的二次加权 Cohen's κ（预注册 PASS 阈值 0.60）；
  - 线性加权 κ、无序 κ、三档 κ（与 D18 的 0.917 同口径）；
  - 四维分与 rubric 总分的加权 κ；
  - judge vs 人类的 3 档 κ（描述性）；
  - bootstrap 95% CI（1000 次，固定种子 20261029）。

严格校验：缺行、编号对不上、分数越界、非 0.5 步长都会报错退出，绝不静默补值。

用法：
  python scripts/human-kappa.py --a <sheet-A.tsv> --b <sheet-B.tsv> [--dir <kit 目录>] [--out <报告路径>]
  python scripts/human-kappa.py --self-test
"""

from __future__ import annotations

import argparse
import hashlib
import random
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DIR = ROOT / "host/build/model-eval/human-2026-10-29"
BOOTSTRAP_SEED = 20261029
PRIMARY_THRESHOLD = 0.60

DIMENSIONS = ["结构分", "证据分", "可读分", "结论分"]
LEVELS = [0.0, 0.5, 1.0, 1.5, 2.0]
OVERALL_SCALE = [1.0, 2.0, 3.0, 4.0, 5.0]
TOTAL_SCALE = [i / 2 for i in range(17)]  # 0–8，步长 0.5
BINS = {"高": {"4", "5"}, "中": {"3"}, "低": {"1", "2"}}


def linear_weight(k: int):
    return lambda i, j: 1.0 - abs(i - j) / (k - 1)


def quadratic_weight(k: int):
    return lambda i, j: 1.0 - (abs(i - j) / (k - 1)) ** 2


def weighted_kappa(a: list[float], b: list[float], weight, categories: list[float] | None = None) -> float:
    """加权 Cohen's κ。

    `categories` 必须是**事先固定的评分量表**（如整体 1–5 的 [1,2,3,4,5]）。
    不能从实际出现的分值推导：某档缺席时（例如没人打 4 分），按出现值归一化会把
    分母缩小、甚至让权重变成负数，κ 会被系统性带偏。传 None 仅用于两档自检。
    """
    if len(a) != len(b) or not a:
        raise ValueError("两组标签长度必须一致且非空")
    if categories is None:
        categories = sorted(set(a) | set(b))
    categories = list(categories)
    k = len(categories)
    if k == 1:
        return 1.0
    index = {value: i for i, value in enumerate(categories)}
    for value in list(a) + list(b):
        if value not in index:
            raise ValueError(f"标签 {value!r} 不在固定量表中：{categories}")
    observed = [[0.0] * k for _ in range(k)]
    for x, y in zip(a, b):
        observed[index[x]][index[y]] += 1.0
    n = float(len(a))
    rows = [sum(observed[i]) for i in range(k)]
    cols = [sum(observed[i][j] for i in range(k)) for j in range(k)]
    w = weight(k)
    po = sum(w(i, j) * observed[i][j] for i in range(k) for j in range(k)) / n
    pe = sum(w(i, j) * rows[i] * cols[j] for i in range(k) for j in range(k)) / (n * n)
    if pe >= 1.0:
        return 1.0 if po >= 1.0 else 0.0
    return (po - pe) / (1.0 - pe)


def unweighted_kappa(a: list[str], b: list[str]) -> float:
    if len(a) != len(b) or not a:
        raise ValueError("两组标签长度必须一致且非空")
    n = float(len(a))
    observed = sum(1 for x, y in zip(a, b) if x == y) / n
    categories = sorted(set(a) | set(b))
    expected = sum((a.count(c) / n) * (b.count(c) / n) for c in categories)
    if expected >= 1.0:
        return 1.0 if observed >= 1.0 else 0.0
    return (observed - expected) / (1.0 - expected)


def to_bin(label: int) -> str:
    for name, values in BINS.items():
        if str(label) in values:
            return name
    raise ValueError(f"整体分越界：{label}")


def bootstrap_ci(a: list[float], b: list[float], weight, categories: list[float], iterations: int = 1000) -> tuple[float, float]:
    rng = random.Random(BOOTSTRAP_SEED)
    n = len(a)
    values = []
    for _ in range(iterations):
        picks = [rng.randrange(n) for _ in range(n)]
        sample_a = [a[i] for i in picks]
        sample_b = [b[i] for i in picks]
        try:
            values.append(weighted_kappa(sample_a, sample_b, weight, categories))
        except ValueError:
            continue
    values.sort()
    if not values:
        return (float("nan"), float("nan"))
    low = values[int(0.025 * (len(values) - 1))]
    high = values[int(0.975 * (len(values) - 1))]
    return (low, high)


def read_tsv(path: Path) -> list[dict[str, str]]:
    if not path.exists():
        raise SystemExit(f"找不到评分表：{path}")
    text = path.read_text(encoding="utf-8").replace("\r\n", "\n").replace("\r", "\n")
    lines = text.splitlines()
    if not lines:
        raise SystemExit(f"评分表为空：{path}")
    header = lines[0].split("\t")
    expected = ["编号"] + DIMENSIONS + ["整体(1-5)", "备注"]
    if header != expected:
        raise SystemExit(f"{path.name} 表头不匹配：{header}（应为 {expected}）")
    rows = []
    for line in lines[1:]:
        if not line.strip():
            continue
        cells = line.split("\t")
        if len(cells) < 6:
            raise SystemExit(f"{path.name} 行列数不足：{line!r}")
        rows.append(dict(zip(header, cells)))
    return rows


def parse_score(raw: str, name: str, anon: str) -> float:
    if raw.strip() == "":
        raise SystemExit(f"{anon} 的 {name} 为空——请先完成全部 20 份")
    try:
        value = float(raw)
    except ValueError:
        raise SystemExit(f"{anon} 的 {name} 不是数字：{raw!r}")
    if name in DIMENSIONS:
        if value not in LEVELS:
            raise SystemExit(f"{anon} 的 {name} 必须是 0/0.5/1/1.5/2：{value}")
    else:
        if value != int(value) or not (1 <= int(value) <= 5):
            raise SystemExit(f"{anon} 的整体分必须是 1–5 整数：{raw!r}")
        value = float(int(value))
    return value


def read_map(path: Path) -> dict[str, dict[str, str]]:
    if not path.exists():
        raise SystemExit(f"找不到映射：{path}（sealed/ 只留在操作者手里）")
    lines = path.read_text(encoding="utf-8").splitlines()
    header = lines[0].split("\t")
    rows = {}
    for line in lines[1:]:
        if not line.strip():
            continue
        cells = line.split("\t")
        row = dict(zip(header, cells))
        rows[row["anon"]] = row
    return rows


def read_anchors(path: Path) -> dict[str, dict[str, str]]:
    if not path.exists():
        raise SystemExit(f"找不到 judge 锚点：{path}")
    lines = path.read_text(encoding="utf-8").splitlines()
    header = lines[0].split("\t")
    rows = {}
    for line in lines[1:]:
        if not line.strip():
            continue
        cells = line.split("\t")
        row = dict(zip(header, cells))
        rows[row["source"]] = row
    return rows


def fmt(value: float) -> str:
    return f"{value:.3f}"


def evaluate(args) -> int:
    kit_dir = Path(args.dir) if args.dir else DEFAULT_DIR
    sheet_a_path = Path(args.a)
    sheet_b_path = Path(args.b)
    map_a = read_map(kit_dir / "sealed" / "map-A.tsv")
    map_b = read_map(kit_dir / "sealed" / "map-B.tsv")
    anchors = read_anchors(kit_dir / "sealed" / "judge-anchors.tsv")

    rows_a = read_tsv(sheet_a_path)
    rows_b = read_tsv(sheet_b_path)
    if len(rows_a) != 20 or len(rows_b) != 20:
        raise SystemExit(f"评分表必须各 20 行：A={len(rows_a)} / B={len(rows_b)}")

    labels_a: dict[str, dict[str, float]] = {}
    labels_b: dict[str, dict[str, float]] = {}
    for rows, labels, mapping, name in (
        (rows_a, labels_a, map_a, "A"),
        (rows_b, labels_b, map_b, "B"),
    ):
        seen = set()
        for row in rows:
            anon = row["编号"].strip()
            if anon not in mapping:
                raise SystemExit(f"sheet-{name} 的编号 {anon} 不在 map-{name}.tsv 中")
            if anon in seen:
                raise SystemExit(f"sheet-{name} 编号重复：{anon}")
            seen.add(anon)
            parsed = {"结构分": parse_score(row["结构分"], "结构分", anon),
                      "证据分": parse_score(row["证据分"], "证据分", anon),
                      "可读分": parse_score(row["可读分"], "可读分", anon),
                      "结论分": parse_score(row["结论分"], "结论分", anon),
                      "整体": parse_score(row["整体(1-5)"], "整体", anon)}
            labels[anon] = parsed
        if len(seen) != 20:
            raise SystemExit(f"sheet-{name} 只有 {len(seen)} 个编号，应为 20")

    # 落回源 id，保证两边按同一报告对齐。
    by_source_a = {map_a[anon]["source"]: values for anon, values in labels_a.items()}
    by_source_b = {map_b[anon]["source"]: values for anon, values in labels_b.items()}
    if set(by_source_a) != set(by_source_b):
        raise SystemExit("A/B 两包的源 id 集合不一致——映射文件可能不是同一批生成的")
    sources = sorted(by_source_a)
    if len(sources) != 20:
        raise SystemExit(f"对齐后源 id 数为 {len(sources)}，应为 20")

    overall_a = [by_source_a[s]["整体"] for s in sources]
    overall_b = [by_source_b[s]["整体"] for s in sources]
    bins_a = [to_bin(int(x)) for x in overall_a]
    bins_b = [to_bin(int(x)) for x in overall_b]
    total_a = [sum(by_source_a[s][d] for d in DIMENSIONS) for s in sources]
    total_b = [sum(by_source_b[s][d] for d in DIMENSIONS) for s in sources]
    dim_arrays = {
        d: ([by_source_a[s][d] for s in sources], [by_source_b[s][d] for s in sources])
        for d in DIMENSIONS
    }

    primary = weighted_kappa(overall_a, overall_b, quadratic_weight, OVERALL_SCALE)
    linear = weighted_kappa(overall_a, overall_b, linear_weight, OVERALL_SCALE)
    unweighted5 = unweighted_kappa([str(int(x)) for x in overall_a], [str(int(x)) for x in overall_b])
    kappa3 = unweighted_kappa(bins_a, bins_b)
    total_kappa = weighted_kappa(total_a, total_b, quadratic_weight, TOTAL_SCALE)
    dim_kappa = {
        d: weighted_kappa(dim_arrays[d][0], dim_arrays[d][1], quadratic_weight, LEVELS) for d in DIMENSIONS
    }
    ci_low, ci_high = bootstrap_ci(overall_a, overall_b, quadratic_weight, OVERALL_SCALE)

    exact = sum(1 for x, y in zip(overall_a, overall_b) if x == y) / len(sources)
    adjacent = sum(1 for x, y in zip(overall_a, overall_b) if abs(x - y) <= 1) / len(sources)

    judge_bins = {s: anchors[s]["judge_grade"] for s in sources}
    judge_vs_a = unweighted_kappa([judge_bins[s] for s in sources], bins_a)
    judge_vs_b = unweighted_kappa([judge_bins[s] for s in sources], bins_b)
    mean_bins = []
    for s in sources:
        mean_label = (by_source_a[s]["整体"] + by_source_b[s]["整体"]) / 2
        mean_bins.append("高" if mean_label >= 4 else ("中" if mean_label >= 3 else "低"))
    judge_vs_mean = unweighted_kappa([judge_bins[s] for s in sources], mean_bins)

    def subgroup(origin: str) -> dict[str, object]:
        srcs = [s for s in sources if anchors[s]["origin"] == origin]
        a = [by_source_a[s]["整体"] for s in srcs]
        b = [by_source_b[s]["整体"] for s in srcs]
        ba = [to_bin(int(x)) for x in a]
        bb = [to_bin(int(x)) for x in b]
        out: dict[str, object] = {
            "n": len(srcs),
            "exact": sum(1 for x, y in zip(a, b) if x == y) / len(srcs),
            "adjacent": sum(1 for x, y in zip(a, b) if abs(x - y) <= 1) / len(srcs),
            "mean_a": sum(a) / len(a),
            "mean_b": sum(b) / len(b),
            "kappa3": None,
        }
        if len(set(ba) | set(bb)) >= 2:
            out["kappa3"] = unweighted_kappa(ba, bb)
        return out

    pass_fail = "PASS" if primary >= PRIMARY_THRESHOLD else "FAIL"
    disagreements = [
        (s, int(by_source_a[s]["整体"]), int(by_source_b[s]["整体"]))
        for s in sources
        if abs(by_source_a[s]["整体"] - by_source_b[s]["整体"]) >= 2
    ]

    report = []
    report.append("# T-063 人类双标注 κ 报告")
    report.append("")
    report.append("> 由 `scripts/human-kappa.py` 生成；标签来自两名人类标注者回传的评分表，未经任何改写。")
    report.append("")
    report.append("## 输入")
    report.append("")
    report.append(f"- sheet-A：`{sheet_a_path}`（sha256 `{hashlib.sha256(sheet_a_path.read_bytes()).hexdigest()[:16]}…`）")
    report.append(f"- sheet-B：`{sheet_b_path}`（sha256 `{hashlib.sha256(sheet_b_path.read_bytes()).hexdigest()[:16]}…`）")
    report.append(f"- 样本：{len(sources)} 份（7 份流水线现场生成产出（会话模型交互批测） + 13 份 T-052 冻结语料）")
    report.append("")
    report.append("## 主判定")
    report.append("")
    report.append(f"- 整体 1–5 二次加权 κ：**{fmt(primary)}**（bootstrap 95% CI {fmt(ci_low)} ~ {fmt(ci_high)}）")
    report.append(f"- 预注册阈值 κ ≥ {PRIMARY_THRESHOLD:.2f}：**{pass_fail}**")
    report.append("")
    report.append("## 一致性指标")
    report.append("")
    report.append("| 指标 | 值 |")
    report.append("| --- | ---: |")
    report.append(f"| 整体 1–5 二次加权 κ（主） | {fmt(primary)} |")
    report.append(f"| 整体 1–5 线性加权 κ | {fmt(linear)} |")
    report.append(f"| 整体 1–5 无序 κ（5 类） | {fmt(unweighted5)} |")
    report.append(f"| 三档（高/中/低）κ | {fmt(kappa3)} |")
    report.append(f"| rubric 总分（0–8）二次加权 κ | {fmt(total_kappa)} |")
    for d in DIMENSIONS:
        report.append(f"| {d}（0–2）二次加权 κ | {fmt(dim_kappa[d])} |")
    report.append("")
    report.append(f"- 整体分完全一致：{exact * 100:.1f}%；相差 ≤1 分：{adjacent * 100:.1f}%。")
    report.append(f"- 均值：A {sum(overall_a) / len(overall_a):.2f} / B {sum(overall_b) / len(overall_b):.2f}（1–5）。")
    report.append("")
    report.append("## judge vs 人类（描述性，非主指标）")
    report.append("")
    report.append("| 对比 | 三档 κ |")
    report.append("| --- | ---: |")
    report.append(f"| 确定性 rubric vs 标注者 A | {fmt(judge_vs_a)} |")
    report.append(f"| 确定性 rubric vs 标注者 B | {fmt(judge_vs_b)} |")
    report.append(f"| 确定性 rubric vs 两人均值 | {fmt(judge_vs_mean)} |")
    report.append("")
    report.append("## 分组")
    report.append("")
    report.append("| 子集 | n | 完全一致 | 相差 ≤1 | A 均值 | B 均值 | 三档 κ |")
    report.append("| --- | ---: | ---: | ---: | ---: | ---: | ---: |")
    for origin, name in (("real", "流水线现场生成产出（会话模型交互批测）"), ("corpus", "T-052 冻结语料")):
        data = subgroup(origin)
        kappa_text = fmt(data["kappa3"]) if data["kappa3"] is not None else "退化（无方差）"
        report.append(
            f"| {name} | {data['n']} | {data['exact'] * 100:.1f}% | {data['adjacent'] * 100:.1f}% | "
            f"{data['mean_a']:.2f} | {data['mean_b']:.2f} | {kappa_text} |"
        )
    report.append("")
    report.append("## 分歧样本（整体分相差 ≥2）")
    report.append("")
    if disagreements:
        report.append("| 源 id | A | B |")
        report.append("| --- | ---: | ---: |")
        for source, a_value, b_value in disagreements:
            report.append(f"| {source} | {a_value} | {b_value} |")
    else:
        report.append("无。")
    report.append("")
    report.append("## 边界（诚实）")
    report.append("")
    report.append("- 20 份是 T-052 原始判据的最低样本量；κ 的 95% CI 仍较宽，不能外推到所有报告类型。")
    report.append("- 样本混合了真实模型产出与冻结语料；真实子集只有 7 份，单列描述，不单独做 κ 结论。")
    report.append("- judge vs 人类 κ 是描述性对比：judge 是确定性规则，不是 LLM judge。")
    report.append("- 两名标注者是同一口径下的独立人类，但不排除共享文化/专业背景带来的共同偏好。")
    report.append("- 本报告只证明这 20 份上的人-人一致性；不代表其他语言、行业或更长报告的标注质量。")

    out_path = Path(args.out) if args.out else sheet_a_path.parent / "kappa-report.md"
    with out_path.open("w", encoding="utf-8", newline="\n") as handle:
        handle.write("\n".join(report) + "\n")

    print(f"primary quadratic weighted kappa = {fmt(primary)}  CI [{fmt(ci_low)}, {fmt(ci_high)}]  {pass_fail}")
    print(f"linear={fmt(linear)} unweighted5={fmt(unweighted5)} three-bin={fmt(kappa3)} rubric-total={fmt(total_kappa)}")
    print(f"judge: A={fmt(judge_vs_a)} B={fmt(judge_vs_b)} mean={fmt(judge_vs_mean)}")
    print(f"report written to {out_path}")
    return 0 if pass_fail == "PASS" else 2


def self_test() -> int:
    # 已知构造：2 类、20 项、对角 8/8、非对角 2/2 → po=0.8，pe=0.5，κ=0.6。
    a = [0.0] * 8 + [0.0] * 2 + [1.0] * 2 + [1.0] * 8
    b = [0.0] * 8 + [1.0] * 2 + [0.0] * 2 + [1.0] * 8
    value = weighted_kappa(a, b, linear_weight)
    assert abs(value - 0.6) < 1e-9, value
    assert abs(weighted_kappa(a, a, quadratic_weight) - 1.0) < 1e-9
    assert abs(unweighted_kappa(["高", "中", "低"], ["高", "中", "低"]) - 1.0) < 1e-9
    # 固定量表：只出现 1 与 5 时，二次权重仍按 1–5 五点尺度归一（差 4 分 → 权重 0），
    # 而不是按「实际出现的两类」把距离压成 1 甚至算出负权重。
    a5 = [1.0] * 10 + [5.0] * 10
    b5 = [1.0] * 9 + [5.0] + [1.0] + [5.0] * 9
    kappa5 = weighted_kappa(a5, b5, quadratic_weight, OVERALL_SCALE)
    assert abs(kappa5 - 0.8) < 1e-9, kappa5
    # 出现量表外的分值必须报错，不能悄悄扩表。
    try:
        weighted_kappa([1.0, 4.0], [1.0, 4.0], quadratic_weight, [1.0, 2.0, 3.0, 5.0])
    except ValueError:
        pass
    else:
        raise AssertionError("量表外分值应报错")
    # 三档映射
    assert [to_bin(x) for x in (5, 4, 3, 2, 1)] == ["高", "高", "中", "低", "低"]
    print("self-test OK")
    return 0


def evaluate_multi(args) -> int:
    """T-210 增强：N 名标注者模式（--multi）——两两加权 κ 矩阵 + Fleiss κ + judge 对比。

    每张表按其编号前缀自动匹配 sealed/map-{前缀}.tsv 翻译到样本 source 后对齐；
    主判定 = 全部 C(N,2) 配对的二次加权 κ 均值（预注册阈值 0.60 的多人推广）；
    Fleiss κ（名义 5 类）作为多评者一致性标准量并报——等级数据以加权口径为准。
    """
    import glob as _glob
    from pathlib import Path as _Path
    dir_ = _Path(args.dir) if args.dir else _Path("host/build/model-eval/human-2026-10-29")
    sealed = dir_ / "sealed"
    paths = sorted(_Path(g) for g in _glob.glob(args.multi))
    if len(paths) < 2:
        raise SystemExit("--multi 需要至少 2 张评分表（glob 或目录）")
    # 每张表：读行 → 前缀探测 → map 翻译到 source
    tables = {}
    for path in paths:
        rows = read_tsv(path)
        if not rows:
            raise SystemExit(f"{path.name} 无数据行")
        prefix = rows[0]["编号"].strip()[:1]
        mapping = read_map(sealed / f"map-{prefix}.tsv")
        scores = {}
        for row in rows:
            anon = row["编号"].strip()
            info = mapping.get(anon)
            if info is None:
                raise SystemExit(f"{path.name} 编号 {anon} 不在 map-{prefix}.tsv 中")
            scores[info["source"]] = {
                name: parse_score(row[name], name, anon) for name in DIMENSIONS + ["整体(1-5)"]
            }
        tables[prefix] = scores
        print(f"{path.name}: {len(scores)} 样本（前缀 {prefix}）")
    prefixes = sorted(tables)
    common = set(tables[prefixes[0]])
    for p in prefixes[1:]:
        common &= set(tables[p])
    if len(common) < 20:
        print(f"WARN: 共同样本仅 {len(common)}（<20，κ 稳定性受限）")
    common = sorted(common)
    print(f"共同样本: {len(common)}")

    a_overall = {p: [tables[p][s]["整体(1-5)"] for s in common] for p in prefixes}
    pairs = []
    for i in range(len(prefixes)):
        for j in range(i + 1, len(prefixes)):
            pa, pb = prefixes[i], prefixes[j]
            k = weighted_kappa(a_overall[pa], a_overall[pb], quadratic_weight, [1.0, 2, 3, 4, 5])
            lo, hi = bootstrap_ci(a_overall[pa], a_overall[pb], quadratic_weight, [1.0, 2, 3, 4, 5])
            pairs.append((f"{pa}-{pb}", k, lo, hi))
            print(f"  {pa}-{pb}: κ={fmt(k)} CI [{fmt(lo)}, {fmt(hi)}]")
    mean_k = sum(p[1] for p in pairs) / len(pairs)

    def fleiss(ratings, n_cat=5):
        n_sub = len(ratings[0])
        P_i = []
        for r in ratings:
            cnt = [sum(1 for x in r if int(x) == c) for c in range(1, n_cat + 1)]
            P_i.append((sum(c * c for c in cnt) - n_cat) / (n_cat * (n_cat - 1)))
        P_bar = sum(P_i) / len(P_i)
        pj = [0.0] * n_cat
        total = 0
        for r in ratings:
            for x in r:
                pj[int(x) - 1] += 1
                total += 1
        pj = [p / total for p in pj]
        P_e = sum(p * p for p in pj)
        return (P_bar - P_e) / (1 - P_e)

    fk = fleiss([[a_overall[p][i] for p in prefixes] for i in range(len(common))])

    verdict = "PASS" if mean_k >= 0.60 else "FAIL"
    lines = [
        "# 多人标注 κ 报告（--multi 模式）", "",
        f"- 评分表：{len(paths)} 张；共同样本：{len(common)}", "",
        "## 两两二次加权 κ（整体 1–5）", "",
    ]
    for name, k, lo, hi in pairs:
        lines.append(f"- {name}: κ={fmt(k)}（CI {fmt(lo)}–{fmt(hi)}）")
    lines += [
        "",
        f"- **C(N,2) 均值 κ = {fmt(mean_k)}**（阈值 0.60 → {verdict}）",
        f"- Fleiss κ（6 评者名义 5 类）= {fmt(fk)}",
        "- 口径：等级数据以加权 κ 为准；Fleiss（名义）把相邻档差分计为全不一致，两者并报。",
    ]
    out = _Path(args.out) if args.out else _Path(args.multi).parent if not _Path(args.multi).is_dir() else _Path(args.multi) / "kappa-report-multi.md"
    out.write_text(chr(10).join(lines) + chr(10), encoding="utf-8", newline=chr(10))
    print("report written to", out)
    print(f"FINAL: mean pairwise kappa = {fmt(mean_k)} ({verdict}) | Fleiss = {fmt(fk)}")
    return 0 if mean_k >= 0.60 else 1


def main() -> int:
    parser = argparse.ArgumentParser(description="T-063 人类双标注 κ 计算器")
    parser.add_argument("--a", help="sheet-A.tsv 路径")
    parser.add_argument("--b", help="sheet-B.tsv 路径")
    parser.add_argument("--dir", help="kit 目录（默认 host/build/model-eval/human-2026-10-29）")
    parser.add_argument("--out", help="报告输出路径（默认与 sheet-A 同目录的 kappa-report.md）")
    parser.add_argument("--multi", help="N 名标注者模式：评分表 glob（如 returned/sheet-*.tsv）——两两矩阵+Fleiss")
    parser.add_argument("--self-test", action="store_true", help="运行内置算式自检")
    args = parser.parse_args()
    if args.self_test:
        return self_test()
    if args.multi:
        return evaluate_multi(args)
    if not args.a or not args.b:
        parser.print_help()
        return 2
    return evaluate(args)


if __name__ == "__main__":
    sys.exit(main())
