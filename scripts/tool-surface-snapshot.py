#!/usr/bin/env python3
"""工具定义快照：生成或校验 tools.snapshot.json（防 rug pull——工具面即契约）。

用法：
  python scripts/tool-surface-snapshot.py --write   # 生成/刷新快照（确认变更后）
  python scripts/tool-surface-snapshot.py --check   # 与快照比对，漂移退出 1（CI 门禁）

判据：MCP 官方与 OWASP 均把「工具定义当代码、CI 快照 diff」列为防 rug pull 必控项。
--check 发现漂移时打印 +新增 / -移除 / ~变更字段 清单，确认为预期变更后 --write 刷新。

跨平台：Windows 下 subprocess 不能执行 bash 形态的 ./gradlew（WinError 193），
按 os.name 选 gradlew.bat / ./gradlew（与 scripts/publish.py 同款纪律）。
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SNAPSHOT = ROOT / "bench" / "baseline" / "tools.snapshot.json"
HASH_FILE = ROOT / "bench" / "baseline" / "tools.snapshot.sha256"


def gradlew_cmd() -> list[str]:
    return ["gradlew.bat"] if os.name == "nt" else ["./gradlew"]


def java_cmd() -> str:
    home = os.environ.get("JAVA_HOME")
    if home:
        exe = Path(home) / "bin" / ("java.exe" if os.name == "nt" else "java")
        if exe.is_file():
            return str(exe)
    return "java"


def _install_dist() -> Path:
    r = subprocess.run(
        gradlew_cmd() + ["-q", ":host:installDist"],
        cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    if r.returncode != 0:
        raise SystemExit(
            "installDist 失败（rc=%d）：\n%s" % (r.returncode, (r.stdout + r.stderr)[-2000:])
        )
    install = ROOT / "host" / "build" / "install" / "str-agent-mcp"
    if not install.is_dir():
        raise SystemExit(f"installDist 产物不存在：{install}")
    return install


def collect() -> dict:
    """通过**真实 stdio MCP 会话**取 tools/list（T-240）。

    与旧 CLI `--list-tools <file>` 的区别：这里拉起 installDist 产物、走宿主真正的
    stdio 传输（stdin 写 JSON-RPC、stdout 读回帧），量的是「客户端实际看到的工具面」，
    不是内部文件通道。HostMain 已把 stdout 显式设为 UTF-8，跨平台解析一致。
    """
    install = _install_dist()
    jars = sorted((install / "lib").glob("*.jar"))
    if not jars:
        raise SystemExit(f"install 目录没有 jar：{install / 'lib'}")
    classpath = os.pathsep.join(str(j) for j in jars)
    home = tempfile.mkdtemp(prefix="str-agent-tools-")
    env = dict(os.environ)
    env["STRAGENT_HOME"] = home
    request = json.dumps(
        {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "tools/list",
            "params": {"_meta": {"io.modelcontextprotocol/protocolVersion": "2026-07-28"}},
        },
        ensure_ascii=False,
    ) + "\n"
    try:
        r = subprocess.run(
            [java_cmd(), "-cp", classpath, "com.stragent.host.HostMainKt", "serve", "--transport", "stdio"],
            input=request.encode("utf-8"), capture_output=True, timeout=180, env=env,
        )
    finally:
        shutil.rmtree(home, ignore_errors=True)
    stderr = r.stderr.decode("utf-8", "replace")
    if r.returncode != 0:
        raise SystemExit("stdio 会话失败（rc=%d）：\n%s" % (r.returncode, stderr[-2000:]))
    line = next((ln for ln in r.stdout.decode("utf-8", "replace").splitlines() if ln.strip().startswith("{")), None)
    if line is None:
        raise SystemExit("stdio 没有返回 JSON-RPC 帧：\n" + stderr[-2000:])
    data = json.loads(line)
    tools = data.get("result", {}).get("tools") or []
    normalized = [
        {
            "name": t.get("name"),
            "description": (t.get("description") or "").strip(),
            "inputSchema": t.get("inputSchema"),
            "annotations": t.get("annotations"),
        }
        for t in tools
    ]
    normalized.sort(key=lambda x: x["name"] or "")
    return {"toolCount": len(normalized), "tools": normalized}


def digest(payload: dict) -> str:
    raw = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(raw.encode()).hexdigest()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--write", action="store_true")
    args = ap.parse_args()

    current = collect()
    current_hash = digest(current)

    if args.write:
        SNAPSHOT.parent.mkdir(parents=True, exist_ok=True)
        SNAPSHOT.write_text(
            json.dumps(current, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
            encoding="utf-8",
        )
        HASH_FILE.write_text(current_hash + "\n", encoding="utf-8")
        print(f"已写入快照：{current['toolCount']} 条工具，sha256={current_hash[:16]}…")
        return 0

    if not SNAPSHOT.is_file():
        print("缺少快照文件，先执行 --write")
        return 1

    recorded = json.loads(SNAPSHOT.read_text(encoding="utf-8"))
    # T-240：边车必须被真正读取——此前 .sha256 只写不读，手改 snapshot 可直接过门
    if not HASH_FILE.is_file():
        print("缺少边车文件 tools.snapshot.sha256（先执行 --write）")
        return 1
    sidecar = HASH_FILE.read_text(encoding="utf-8").strip()
    if sidecar != digest(recorded):
        print("边车与快照不一致：快照或 .sha256 被手改（审计门不认可任何手改，重跑 --write）")
        return 1
    if digest(recorded) != current_hash:
        old = {t["name"]: t for t in recorded.get("tools", [])}
        new = {t["name"]: t for t in current["tools"]}
        added = sorted(set(new) - set(old))
        removed = sorted(set(old) - set(new))
        changed = sorted(
            n for n in set(old) & set(new)
            if old[n] != new[n]
        )
        print("工具定义已变化：")
        for n in added:
            print(f"  + {n}")
        for n in removed:
            print(f"  - {n}")
        for n in changed:
            fields = [
                f for f in ("description", "inputSchema", "annotations")
                if old[n].get(f) != new[n].get(f)
            ]
            print(f"  ~ {n}（变更字段：{', '.join(fields)}）")
        print("\n确认变更后执行：python scripts/tool-surface-snapshot.py --write")
        return 1

    print(f"快照一致：{current['toolCount']} 条工具")
    return 0


if __name__ == "__main__":
    sys.exit(main())
