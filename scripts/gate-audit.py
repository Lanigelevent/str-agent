#!/usr/bin/env python3
"""门禁执行率自检：README/CONTRIBUTING 里声明的门禁，有多少真的被 CI 调用。

口径（双面审计，适配「内部真源 + 公开镜像」两层仓结构）：
  - 公开面：export/README.md、export/README.en.md、export/CONTRIBUTING.md 声明的命令
    对照 export/.github/workflows 的 CI 调用；export/ 不存在时（公开仓检出）退化为单面：
    根目录文档对照 .github/workflows。
  - 内部面：根 README.md、README.en.md、CONTRIBUTING.md、docs/CONTRIBUTING.md
    对照本仓自身 CI（任意隐藏目录下的 workflows/ 自动发现，不写死平台名）。

退出码：0 = 每一面都无「已声明但未接入且未标注豁免」的命令；1 = 有缺口。
「标注豁免」= 声明行含「不在公开 / 不在 CI / CI 不跑 / opt-in / 需 STRAGENT /
本地跑 / local-only」等字样（例：「python scripts/secret-scan.py  # 全历史
secret 扫描（本地跑；不在公开 CI）」），或命令仅出现在 schedule/workflow_dispatch
触发块（定时候选，不随 PR 跑）。执行率只按门禁命令计（test/check/bench 类
gradle 任务 + 门禁脚本）；fetch-*、installDist、apiDump、:host:run 等工具/构建
命令单列不计率。

用法：python scripts/gate-audit.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

SCRIPT_RE = re.compile(r"python3?\s+(scripts/[\w.-]+\.py)([^\n]*)")
GRADLE_RE = re.compile(r"\.?(?:/)?gradlew(?:\.bat)?\s+([\w:.-]+)([^\n]*)")

# 声明行里的豁免信号：这命令本来就不要求随 CI 跑。
# 用正则且收紧边界：裸「local」曾误伤 local331（金标集名），裸「本地」曾误伤
# 「本地 ./gradlew test」（该句说的是 CI 实跑 + 本地复核，不是本地专属）。
LOCAL_ONLY_RE = re.compile(
    r"不在公开|不在\s*CI|CI\s*不跑|opt-in|需\s*STRAGENT|本地跑|local[- ]only"
)

# 门禁命令判定（机械规则，避免把工具/示例命令混进执行率）：
#   · python 脚本：文件名命中 GATE_SCRIPTS，或调用行带 --check / --self-test / -Pcoverage
#   · gradle 任务：任务名含 test/check/benchmark/jacoco/coverage（验证类任务）
# 其余（fetch-*、installDist、apiDump、:host:run、--offline 等）为工具/构建命令，单列不计率。
GATE_SCRIPTS = (
    "check-docs.py", "lint.py", "secret-scan.py", "coverage-gate.py",
    "mutation-verify.py", "gate-audit.py", "tool-surface-snapshot.py",
    "semantic-check.py",
)
GATE_GRADLE_RE = re.compile(r"(?i)test|check|bench|jacoco|coverage")
# --check 判定要排除 --check-only（拉数工具的「只校验」模式，不是门禁调用）
GATE_FLAG_RE = re.compile(r"--check(?!-)|--self-test|-Pcoverage")
# 传递性接入：gen-adr-index --check 由 check-docs 每次运行时内部调用
TRANSITIVE_GATE = {"scripts/gen-adr-index.py": "scripts/check-docs.py"}


def is_gate_command(cmd: str, line: str) -> bool:
    if cmd.startswith("./gradlew"):
        task = cmd.split()[1]
        return GATE_GRADLE_RE.search(task) is not None
    script = cmd.split()[-1]
    name = script.rsplit("/", 1)[-1]
    return name in GATE_SCRIPTS or GATE_FLAG_RE.search(line) is not None

PUBLIC_DOCS_CANDIDATES = [
    # 导出产物（publish 流程 / 本地审计时存在）
    ["build/export-public/README.md", "build/export-public/README.en.md", "build/export-public/CONTRIBUTING.md"],
    # 旧形态兜底（公开资产入库前的目录布局）
    ["export/README.md", "export/README.en.md", "export/CONTRIBUTING.md"],
]
PUBLIC_DOCS = PUBLIC_DOCS_CANDIDATES[0]
INTERNAL_DOCS = ["README.md", "README.en.md", "CONTRIBUTING.md", "docs/CONTRIBUTING.md"]
# 单面形态（公开仓检出后没有 export/ 目录）
FALLBACK_DOCS = ["README.md", "README.en.md", "CONTRIBUTING.md", "docs/CONTRIBUTING.md"]


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="ignore")


def declared_commands(doc_paths: list[str]) -> list[tuple[str, str]]:
    """返回 (命令, 所在整行) 列表；命令形如 './gradlew apiCheck' 或 'python scripts/lint.py'。"""
    found: list[tuple[str, str]] = []
    for name in doc_paths:
        path = ROOT / name
        if not path.is_file():
            continue
        for line in read(path).splitlines():
            for m in SCRIPT_RE.finditer(line):
                found.append((f"python {m.group(1)}", line))
            for m in GRADLE_RE.finditer(line):
                found.append((f"./gradlew {m.group(1)}", line))
    return found


def discover_ci_dirs() -> list[Path]:
    """找所有 CI workflow 目录：.github/workflows 与任意隐藏目录下的 workflows/（不写死平台名）。"""
    dirs: list[Path] = []
    for cand in [ROOT / ".github" / "workflows", ROOT / "export" / ".github" / "workflows"]:
        if cand.is_dir():
            dirs.append(cand)
    for p in ROOT.iterdir():
        if not p.is_dir() or not p.name.startswith(".") or p.name in (".github", ".git"):
            continue
        w = p / "workflows"
        if w.is_dir() and w not in dirs:
            dirs.append(w)
    return dirs


def ci_text(dirs: list[Path]) -> str:
    return "\n".join(
        p.read_text(encoding="utf-8", errors="ignore")
        for d in dirs
        for p in sorted(d.glob("*.y*ml"))
    )


def scheduled_only_commands(ci: str) -> set[str]:
    """标记只出现在 schedule/workflow_dispatch 块里的命令（允许不随 PR 跑）。"""
    scheduled: set[str] = set()
    for block in re.split(r"\n\s{0,4}[a-z-]+:\s*\n", ci):
        if "schedule" in block or "workflow_dispatch" in block:
            for m in SCRIPT_RE.finditer(block):
                scheduled.add(f"python {m.group(1)}")
            for m in GRADLE_RE.finditer(block):
                scheduled.add(f"./gradlew {m.group(1)}")
    return scheduled


def is_connected(cmd: str, ci: str, connected_scripts: set[str] | None = None) -> bool:
    if cmd.startswith("./gradlew"):
        task = cmd.split()[1]
        if task in ci:
            return True
        # 任务名形如 :host:test / :bench:benchmark 时前导冒号让 \b 失效，
        # 改用末段任务名词边界匹配（gradle 同名任务跨模块聚合：`test` 覆盖 `:host:test`）
        leaf = task.rsplit(":", 1)[-1]
        return re.search(r"gradlew[^\n]{0,120}\b" + re.escape(leaf) + r"\b", ci) is not None
    script = cmd.split()[-1]
    if script in ci:
        return True
    parent = TRANSITIVE_GATE.get(script)
    return bool(parent and connected_scripts and parent in connected_scripts)


def audit_face(label: str, docs: list[str], ci_dirs: list[Path]) -> bool:
    declared = declared_commands(docs)
    if not declared:
        print(f"== {label} ==：没有解析到声明命令（检查文档路径：{docs}）")
        return False

    ci = ci_text(ci_dirs)
    scheduled = scheduled_only_commands(ci)

    gate_entries: list[tuple[str, str]] = []
    non_gate: list[str] = []
    local_only: list[str] = []
    seen: set[str] = set()
    for cmd, line in declared:
        if cmd in seen:
            continue
        seen.add(cmd)
        if not is_gate_command(cmd, line):
            non_gate.append(cmd)
            continue
        if LOCAL_ONLY_RE.search(line):
            local_only.append(cmd)
        else:
            gate_entries.append((cmd, line))

    # 第一遍：直接接入判定；第二遍：传递性（由已接入门禁脚本内部调用）
    connected_scripts = {cmd.split()[-1] for cmd, _ in gate_entries if is_connected(cmd, ci)}
    ok: list[str] = []
    missing: list[str] = []
    for cmd, _ in gate_entries:
        if is_connected(cmd, ci, connected_scripts):
            ok.append(cmd)
        else:
            missing.append(cmd)

    total = len(ok) + len(local_only) + len(missing)
    ratio = len(ok) / total if total else 1.0
    print(f"== {label} ==")
    print(f"声明命令：{len(seen)}（门禁 {total} ＋ 工具/构建 {len(non_gate)}）")
    print(f"已接入 CI：{len(ok)}")
    print(f"声明本地/opt-in 执行（不计缺口）：{len(local_only)}")
    for cmd in local_only:
        print(f"  ~ {cmd}（本地/人工）")
    print(f"未接入：{len(missing)}")
    for cmd in missing:
        mark = "（schedule 候选）" if cmd in scheduled else ""
        print(f"  - {cmd}{mark}")
    if non_gate:
        print(f"工具/构建命令（不计执行率）：{len(non_gate)}")
        for cmd in non_gate:
            print(f"  · {cmd}")
    print(f"执行率（门禁口径）：{ratio:.0%}")
    # 缺口要么没有，要么全部是 schedule 候选，才算这一面干净
    clean = not missing or all(cmd in scheduled for cmd in missing)
    return clean


def public_docs() -> list[str]:
    """公开侧文档路径：优先导出产物，其次旧目录；都没有返回空表。"""
    for docs in PUBLIC_DOCS_CANDIDATES:
        if all((ROOT / d).is_file() for d in docs):
            return docs
    for docs in PUBLIC_DOCS_CANDIDATES:
        if (ROOT / docs[0]).is_file():
            return docs
    return []


def main() -> int:
    faces: list[tuple[str, list[str], list[Path]]] = []
    docs = public_docs()
    if docs:
        public_ci = ROOT / "export" / ".github" / "workflows"
        faces.append(("公开仓口径", docs, [public_ci] if public_ci.is_dir() else []))
        faces.append(("内部仓口径", INTERNAL_DOCS, discover_ci_dirs()))
    else:
        # T-241：不再静默退化成「一面 100%」——明确告诉读者公开侧没被审
        print("NOTICE: 公开侧不可用（缺 build/export-public/README.md 与 export/README.md）"
              "→ 按单侧口径只审内部仓；公开面执行率本轮未测。")
        faces.append(("单仓口径", FALLBACK_DOCS, discover_ci_dirs()))

    all_clean = True
    for label, docs, ci_dirs in faces:
        if not audit_face(label, docs, ci_dirs):
            all_clean = False
        print()
    print("结论：" + ("每面均无未标注缺口" if all_clean else "存在未标注的接入缺口"))
    return 0 if all_clean else 1


if __name__ == "__main__":
    sys.exit(main())
