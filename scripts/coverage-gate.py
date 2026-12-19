#!/usr/bin/env python3
"""覆盖率门禁（D17 G-20 / T-057）。

比较 JaCoCo 行覆盖率与入库基线：**低于基线即失败**（允许 0.1pp 的测量噪声）。
基线只记录「产品模块」——bench 是评测基座，单元测试覆盖率低不代表产品退化，
把它算进来会让每次补评测套件都变成覆盖率事故。

用法：
  ./gradlew test jacocoTestReport -Pcoverage   # 先产出各模块 XML
  python scripts/coverage-gate.py              # 对照基线
  python scripts/coverage-gate.py --write      # 覆盖基线（发版/有意扩测后）

退出码：0 = 不低于基线；1 = 低于基线或报告缺失。
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BASELINE = ROOT / "bench" / "baseline" / "coverage-baseline.json"

# 产品模块：覆盖率门禁的统计范围（bench 是评测基座，不含在内）
MODULES = ["core", "str-agent", "data", "engine-duckdb", "host"]

# 测量噪声容忍：不同 JDK/JaCoCo 版本的行号口径可能差几行，
# 0.1pp 以内不算退化；基线本身按两位小数入库。
TOLERANCE_PP = 0.1

# T-238：变更行覆盖率下限。总量棘轮有约 0.1pp 余量，新增零测试代码可以整体过门；
# 这里按「本次变更的可执行行」单独设限，堵住「拿存量余量给新代码埋单」。
# R-08：新增/变更主源码行下限 90%。纯数据/枚举/生成物由 patch_check 的
# 「无可执行行」路径自然跳过；防御性错误分支若确实不可达，需在发布日志说明。
PATCH_FLOOR = 0.90


def module_line_coverage(module: str) -> tuple[int, int]:
    report = ROOT / module / "build" / "reports" / "jacoco" / "test" / "jacocoTestReport.xml"
    if not report.is_file():
        raise SystemExit(
            f"缺少覆盖率报告：{report}\n"
            "先运行：./gradlew test jacocoTestReport -Pcoverage"
        )
    root = ET.parse(report).getroot()
    for counter in root.findall("counter"):
        if counter.get("type") == "LINE":
            return int(counter.get("covered", 0)), int(counter.get("missed", 0))
    raise SystemExit(f"{report} 里没有 LINE 计数器")


def measure() -> dict:
    per_module: dict[str, dict] = {}
    covered_total = 0
    missed_total = 0
    for module in MODULES:
        covered, missed = module_line_coverage(module)
        covered_total += covered
        missed_total += missed
        total = covered + missed
        per_module[module] = {
            "covered": covered,
            "missed": missed,
            "percent": round(100.0 * covered / total, 2) if total else 0.0,
        }
    total = covered_total + missed_total
    return {
        "metric": "LINE",
        "tool": "org.jacoco 0.8.12（Gradle 插件，-Pcoverage）",
        "modules": MODULES,
        "excluded": ["bench（评测基座，覆盖率不代表产品质量）"],
        "lineCovered": covered_total,
        "lineTotal": total,
        "linePercent": round(100.0 * covered_total / total, 2) if total else 0.0,
        "tolerancePp": TOLERANCE_PP,
        "perModule": per_module,
    }


def _base_ref() -> str | None:
    """变更覆盖率的对比基线：env → origin/master → HEAD~1（都没有则返回 None）。"""
    for ref in (os.environ.get("STRAGENT_COVERAGE_BASE"), "origin/master", "HEAD~1"):
        if not ref:
            continue
        r = subprocess.run(
            ["git", "rev-parse", "--verify", "--quiet", ref],
            cwd=ROOT, capture_output=True, text=True,
        )
        if r.returncode == 0:
            return ref
    return None


def changed_added_lines(base: str) -> dict[str, set[int]]:
    """`git diff -U0 base...HEAD` → {仓库相对 .kt 路径: 新增/修改行号}。"""
    out = subprocess.run(
        ["git", "diff", "-U0", "--no-color", "--diff-filter=AM", f"{base}...HEAD"],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
    ).stdout
    result: dict[str, set[int]] = {}
    current: str | None = None
    for line in out.splitlines():
        if line.startswith("+++ b/"):
            path = line[6:].strip()
            current = path if path.endswith(".kt") else None
            if current:
                result.setdefault(current, set())
        elif current and line.startswith("@@"):
            m = re.match(r"@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", line)
            if m:
                start = int(m.group(1))
                count = int(m.group(2) or 1)
                result[current].update(range(start, start + count))
    return {k: v for k, v in result.items() if v}


def source_line_coverage() -> dict[str, dict[int, bool]]:
    """{仓库相对源文件路径: {行号: 是否被覆盖}}，只收有执行码的行。"""
    coverage: dict[str, dict[int, bool]] = {}
    for module in MODULES:
        report = ROOT / module / "build" / "reports" / "jacoco" / "test" / "jacocoTestReport.xml"
        if not report.is_file():
            continue
        for package in ET.parse(report).getroot().iter("package"):
            pkg = package.get("name", "")
            for src in package.findall("sourcefile"):
                rel = f"{module}/src/main/kotlin/{pkg}/{src.get('name')}"
                lines: dict[int, bool] = {}
                for ln in src.findall("line"):
                    mi = int(ln.get("mi", "0"))
                    ci = int(ln.get("ci", "0"))
                    if mi + ci > 0:
                        lines[int(ln.get("nr", "0"))] = ci > 0
                if lines:
                    coverage[rel] = lines
    return coverage


def patch_check() -> list[str]:
    """T-238：变更行覆盖率——聚合下限 + 「整文件零覆盖」硬规则。

    聚合下限挡「一堆新代码没有测试」；单文件规则挡「某个新文件完全没测但被别处拉高平均」。
    逐文件低于下限只告警不拦截：处理器里的 405/413/500 与 fail-closed catch 等分支
    由构造保证不可全达，逐文件硬门会迫使写凑数用例。
    """
    base = _base_ref()
    if base is None:
        print("\nNOTICE: 无法确定对比基线（origin/master / HEAD~1 均不可用），变更覆盖率检查跳过（记「没测到」）")
        return []
    changed = changed_added_lines(base)
    coverage = source_line_coverage()
    failures: list[str] = []
    rows: list[str] = []
    total_exec = 0
    total_cov = 0
    for path, lines in sorted(changed.items()):
        if "/src/main/" not in path:
            continue  # 测试源码不在主报告里
        known = coverage.get(path)
        if not known:
            continue  # 新文件尚未编译进报告 / 无可执行行
        exec_added = [ln for ln in lines if ln in known]
        if not exec_added:
            continue
        covered = [ln for ln in exec_added if known[ln]]
        total_exec += len(exec_added)
        total_cov += len(covered)
        ratio = len(covered) / len(exec_added)
        row = f"  {path}: {len(covered)}/{len(exec_added)}"
        if ratio < PATCH_FLOOR:
            row += f"  ← 低于逐文件下限 {int(PATCH_FLOOR*100)}%（告警，不拦截）"
        rows.append(row)
        if len(covered) == 0 and len(exec_added) >= 3:
            # 整文件零覆盖通常=新增文件没写测试；但**防御性 rethrow 分支**在成熟文件里
            # 可以合法地为 0（例如取消守卫需要构造取消才能走到）。按文件总量分档：
            # 总量低于 PATCH_FLOOR 视为「本就缺测」→ 红；达到 PATCH_FLOOR 视为成熟文件 → 只告警。
            total_lines = len(known)
            total_cov = sum(1 for v in known.values() if v)
            if total_lines and total_cov / total_lines >= PATCH_FLOOR:
                rows[-1] += f"  ← 变更行零覆盖，但文件总量 {100.0*total_cov/total_lines:.0f}%（成熟文件，告警）"
            else:
                failures.append(f"{path}: 变更行 0/{len(exec_added)} 覆盖（整文件零覆盖，且文件总量低于成熟门槛）")
    print(f"\n=== 变更行覆盖率（T-238，基线 {base}）===")
    if total_exec:
        ratio = 100.0 * total_cov / total_exec
        print(f"  合计 {total_cov}/{total_exec} = {ratio:.1f}%（下限 {int(PATCH_FLOOR*100)}%）")
        for row in rows:
            print(row)
        if ratio < PATCH_FLOOR * 100:
            failures.append(f"变更行覆盖率 {total_cov}/{total_exec} = {ratio:.1f}% 低于 {int(PATCH_FLOOR*100)}%")
    else:
        print("  本次变更没有可执行的主源码行（跳过）")
    return failures


def main() -> int:
    parser = argparse.ArgumentParser(description="JaCoCo 行覆盖率门禁")
    parser.add_argument("--write", action="store_true", help="把当前测量写入基线文件")
    args = parser.parse_args()

    current = measure()
    print("=== 覆盖率门禁（D17 G-20）===")
    print(f"范围：{' / '.join(MODULES)}（LINE）")
    for module, row in current["perModule"].items():
        print(f"  {module:14s} {row['covered']:6d}/{row['covered'] + row['missed']:<6d}  {row['percent']:6.2f}%")
    print(f"  {'合计':12s} {current['lineCovered']:6d}/{current['lineTotal']:<6d}  {current['linePercent']:6.2f}%")

    if args.write:
        current["measuredAt"] = __import__("datetime").date.today().isoformat()
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        BASELINE.write_text(json.dumps(current, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"\n已写入基线：{BASELINE.relative_to(ROOT)}")
        return 0

    if not BASELINE.is_file():
        print(f"\n基线不存在：{BASELINE.relative_to(ROOT)}；先运行本脚本 --write 建立基线。", file=sys.stderr)
        return 1

    baseline = json.loads(BASELINE.read_text(encoding="utf-8"))
    floor = float(baseline["linePercent"]) - TOLERANCE_PP
    print(f"\n基线：{baseline['linePercent']:.2f}%（{baseline.get('measuredAt', '?')}） 下限：{floor:.2f}%")
    if current["linePercent"] < floor:
        print(f"FAILED: 覆盖率 {current['linePercent']:.2f}% 低于基线 {baseline['linePercent']:.2f}%", file=sys.stderr)
        return 1
    print(f"PASSED: 覆盖率 {current['linePercent']:.2f}% ≥ 基线下限 {floor:.2f}%")
    failures = patch_check()
    if failures:
        for failure in failures:
            print(f"FAILED: {failure}", file=sys.stderr)
        return 1
    print("PASSED: 变更行覆盖率满足下限")
    return 0


if __name__ == "__main__":
    sys.exit(main())
