#!/usr/bin/env python3
"""T-069：secrets 扫描（工作区 + 全历史）——零依赖，替代 gitleaks 的自建等价物。

为什么自建而不是装 gitleaks：本仓 CI 跑在自托管 runner 上，工具链纪律是
「零下载、零安装、Python 即跑」（lint.py / check-docs.py / coverage-gate.py 同款）；
自建扫描器把规则集收敛到本项目实际使用的凭据形状，并用 --self-test 做内置负控。
代价（诚实）：规则库靠本仓维护，覆盖面小于 gitleaks 的社区规则集——若未来凭据
种类增多，应重新评估引入 gitleaks 二进制（需固定版本 + SHA-256）。

扫描口径：
  - 工作区：git ls-files 列出的全部跟踪文件（工作区内容）；
  - 历史：`git log -p --all` 的**新增行**（+开头），归属到提交与文件——
    「现在干净」不等于「历史干净」，泄露过的值必须可见；
  - 命中输出只带值的前 6 字符与长度（不在日志里放大 secret 本身）；
  - allowlist（scripts/secret-scan-allowlist.json）按 文件+规则 豁免，逐条必须带理由；
    已知答案夹具文件（secret-scan-selftest.json）自身也在 allowlist——它是负控夹具，
    不是凭据（与 SigV4 测试向量同哲学）；
  - 退出码：0 = 干净（或全部在 allowlist），1 = 有未豁免命中，2 = 自检失败。

用法：
  python scripts/secret-scan.py                # 工作区 + 全历史
  python scripts/secret-scan.py --self-test    # 内置负控（CI 里先跑）
  python scripts/secret-scan.py --worktree-only
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ALLOWLIST_FILE = ROOT / "scripts" / "secret-scan-allowlist.json"
SELFTEST_FILE = ROOT / "scripts" / "secret-scan-selftest.json"

# 自排除：扫描器自己的 allowlist 与自检夹具文件不参与扫描——前者天然含「命中样例」
# 形状的文字（理由栏要描述规则），后者就是已知答案夹具。排除是内置的，不依赖 allowlist。
SELF_EXCLUDED = {
    "scripts/secret-scan-allowlist.json",
    "scripts/secret-scan-selftest.json",
    "scripts/secret-scan.py",
}

# 占位值特征：命中这些的不算 secret（测试桩/文档示例/模板变量）
PLACEHOLDER_MARKERS = [
    "your", "changeme", "change_me", "dummy", "placeholder", "example",
    "<", "${", "{{", "xxx", "***", "test", "sample", "todo", "fixme",
]


class Rule:
    def __init__(self, rule_id: str, name: str, pattern: str, skip_placeholder: bool = True):
        self.rule_id = rule_id
        self.name = name
        self.pattern = re.compile(pattern)
        # SEC-001 结构已足够特异（AKIA+16 位），关闭占位跳过——AWS 文档键惯例含
        # "EXAMPLE"，占位过滤会把已知答案测试向量一起吞掉
        self.skip_placeholder = skip_placeholder


RULES = [
    # AWS 访问键（AKIA + 16 位大写数字）；skip_placeholder=False：文档键含 EXAMPLE 也要抓
    Rule("SEC-001", "AWS Access Key ID", r"\bAKIA[0-9A-Z]{16}\b", skip_placeholder=False),
    # 私钥块
    Rule("SEC-002", "Private Key Block", r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    # OpenAI 风格 sk- 键：sk- 后 20 位连续字母数字（sk-local-assistant-substitute 含连字符不命中）
    Rule("SEC-003", "OpenAI-style API key", r"\bsk-[A-Za-z0-9]{20,}\b"),
    # 内部 Git 服务 令牌赋值：token 变量名 + 40 位 hex 字面量
    Rule(
        "SEC-004",
        "内部 Git 服务 token assignment",
        r"(?i)\b内部 Git 服务[_-]?token\w*\s*[:=]\s*[\"']?[0-9a-f]{40}\b",
    ),
    # 通用凭据赋值：password/secret_key/api_key/access_key + 8 位以上引号字面量
    Rule(
        "SEC-005",
        "Credential assignment",
        r"(?i)\b(password|passwd|secret[_-]?key|api[_-]?key|access[_-]?key)\b\s*[:=]\s*[\"'][^\"']{8,}[\"']",
    ),
    # Bearer 字面量（授权头里直接写长 token）
    Rule(
        "SEC-006",
        "Bearer literal",
        r"(?i)\bauthorization\b[\"']?\s*[:=]\s*[\"']?Bearer\s+[A-Za-z0-9._\-]{20,}",
    ),
    # GitHub 令牌（ghp_/gho_/ghu_/ghs_/ghr_ + 36 位以上）——S0.5 手册负控探针即此形态；
    # 本项目双仓同步实际使用该类凭据，此前规则集恰好漏了这一类（2026-12-02 反向验证暴露）
    Rule("SEC-007", "GitHub token", r"\bgh[pousr]_[A-Za-z0-9]{36,}"),
]


def load_allowlist() -> list[dict]:
    if not ALLOWLIST_FILE.is_file():
        return []
    data = json.loads(ALLOWLIST_FILE.read_text(encoding="utf-8"))
    return data.get("allowlist", []) if isinstance(data, dict) else data


def is_allowed(path: str, rule_id: str, allowlist: list[dict]) -> str | None:
    for entry in allowlist:
        if entry.get("file") == path and (entry.get("rule") in (None, rule_id)):
            return entry.get("reason", "(allowlist 未写理由)")
    return None


def looks_like_placeholder(value: str) -> bool:
    lowered = value.lower()
    return any(marker in lowered for marker in PLACEHOLDER_MARKERS)


def scan_text(text: str) -> list[tuple[str, str, str]]:
    """返回 (rule_id, rule_name, 命中值截断) 列表；命中值只取前 6 字符。"""
    hits: list[tuple[str, str, str]] = []
    for rule in RULES:
        for m in rule.pattern.finditer(text):
            value = m.group(0)
            if rule.skip_placeholder and looks_like_placeholder(value):
                continue
            hits.append((rule.rule_id, rule.name, value[:6] + f"…(len={len(value)})"))
    return hits


def iter_worktree_files() -> list[str]:
    """扫描面 = git 跟踪文件 + 未跟踪但未忽略的新文件。

    只扫 ls-files 会漏「刚放进工作区还没 git add」的文件——S0.5 反向验证
    （cp 探针文件后直接扫）正是这种形态。gitignored（build/、.gradle/ 等）不进扫描面。
    """
    out = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard"],
        cwd=ROOT, capture_output=True, check=True,
    ).stdout.decode("utf-8", "ignore")
    untracked = [line for line in out.splitlines() if line.strip()]
    out = subprocess.run(
        ["git", "ls-files"], cwd=ROOT, capture_output=True, check=True
    ).stdout.decode("utf-8", "ignore")
    tracked = [line for line in out.splitlines() if line.strip()]
    return tracked + [p for p in untracked if p not in set(tracked)]


def scan_worktree(allowlist: list[dict]) -> list[dict]:
    findings = []
    for path in iter_worktree_files():
        if path in SELF_EXCLUDED:
            continue
        file = ROOT / path
        if not file.is_file():
            continue
        try:
            content = file.read_text(encoding="utf-8", errors="ignore")
        except OSError:
            continue
        for lineno, line in enumerate(content.splitlines(), start=1):
            for rule_id, rule_name, sample in scan_text(line):
                reason = is_allowed(path, rule_id, allowlist)
                if reason:
                    continue
                findings.append(
                    {"source": "worktree", "file": path, "line": lineno,
                     "rule": rule_id, "name": rule_name, "sample": sample}
                )
    return findings


def scan_history(allowlist: list[dict]) -> list[dict]:
    """全历史扫描：`git log -p --all` 的新增行，归属到提交与当时的文件路径。"""
    findings = []
    proc = subprocess.run(
        ["git", "log", "-p", "--all", "--no-color", "-U0"],
        cwd=ROOT, capture_output=True, check=True,
    )
    current_commit = None
    current_file = None
    text = proc.stdout.decode("utf-8", "ignore")
    for line in text.splitlines():
        if line.startswith("commit "):
            current_commit = line[7:15]
            current_file = None
        elif line.startswith("diff --git"):
            # 每个文件 diff 的起点：重置归属，防止上一个文件的 hunk 内容
            # （比如文档里引用的 diff 片段）被算到下一个文件头上
            current_file = None
        elif line.startswith("+++ b/"):
            current_file = line[6:].strip()
            if current_file.startswith("export/"):
                current_file = None  # export/ 已从主仓移除，历史扫描跳过
        elif line.startswith("+") and not line.startswith("+++"):
            if not current_file:
                continue
            if current_file in SELF_EXCLUDED:
                continue
            for rule_id, rule_name, sample in scan_text(line[1:]):
                reason = is_allowed(current_file, rule_id, allowlist)
                if reason:
                    continue
                findings.append(
                    {"source": "history", "file": current_file, "line": 0,
                     "rule": rule_id, "name": rule_name, "sample": sample,
                     "commit": current_commit or "?"}
                )
                if len(findings) >= 200:
                    return findings  # 上限保护：病态历史不撑爆输出
    return findings


def self_test() -> int:
    """内置负控：夹具来自 scripts/secret-scan-selftest.json（已知答案文件，
    该文件本身在 allowlist——负控夹具不是凭据）。任一失败退出 2。"""
    if not SELFTEST_FILE.is_file():
        print(f"[self-test] FAIL：夹具文件缺失：{SELFTEST_FILE}")
        return 2
    fixtures = json.loads(SELFTEST_FILE.read_text(encoding="utf-8"))
    for rule_id, fixture in fixtures["mustHit"].items():
        hits = scan_text(fixture)
        if not any(h[0] == rule_id for h in hits):
            print(f"[self-test] FAIL：{rule_id} 未命中必须捕获的样例")
            return 2
    for sample in fixtures["clean"]:
        hits = scan_text(sample)
        if hits:
            print(f"[self-test] FAIL：干净样例被误报 {hits}：{sample!r}")
            return 2
    print(
        f"[self-test] OK：{len(fixtures['mustHit'])} 规则负控 + "
        f"{len(fixtures['clean'])} 干净样例全部通过"
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="secrets 扫描（工作区 + 全历史）")
    parser.add_argument("--self-test", action="store_true", help="内置负控（夹具见 secret-scan-selftest.json）")
    parser.add_argument("--worktree-only", action="store_true", help="只扫工作区（跳过历史）")
    args = parser.parse_args()

    if args.self_test:
        return self_test()

    allowlist = load_allowlist()
    findings = scan_worktree(allowlist)
    if not args.worktree_only:
        findings.extend(scan_history(allowlist))

    if findings:
        print(f"FAIL：发现 {len(findings)} 个未豁免的疑似 secret")
        for f in findings[:50]:
            loc = f"{f['file']}:{f['line']}" if f.get("line") else f["file"]
            commit = f" @ {f['commit']}" if f.get("commit") else ""
            print(f"  [{f['rule']}] {f['name']}  {loc}{commit}  {f['sample']}")
        if len(findings) > 50:
            print(f"  …（其余 {len(findings) - 50} 条略）")
        print("处置：确认为误报的加入 scripts/secret-scan-allowlist.json（必须带理由）；")
        print("      真实泄露立即轮换凭据并评估历史清洗。")
        return 1
    print("[ok] 工作区与全历史均未发现未豁免的疑似 secret")
    return 0


if __name__ == "__main__":
    sys.exit(main())
