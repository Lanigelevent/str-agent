# sync-public-repo.py — 双仓同步工具（T-206）

内部仓 → GitHub 公开仓的增量同步器（Git Data API 通道，双写同源）。本文件是该工具的说明；工具本体在同目录 `sync-public-repo.py`。

## 用法

```bash
# 自检（零网络零凭据，CI 已接线）
python scripts/sync-public-repo.py --self-test

# 同步（message 为公开仓提交信息；sha 为内部仓 head，写进提交信息备查）
python scripts/sync-public-repo.py "docs: ..." "1f2770d"
```

前提：先跑 `python scripts/export-public.py`（生成 `build/export-public/` + 四重 gate），然后 `git add -A` 刷新索引。**不要在导出仓手动 commit**——双写模式下同步器自己建提交（手动提交会触发 fork guard 中止，实测两次）。

## 可配置项（环境变量）

| 变量 | 默认 | 说明 |
|---|---|---|
| `STRAGENT_EXPORT_DIR` | `build/export-public` | 导出仓路径（需 git 索引；无索引时 `git init -b main && git add -A` 重建） |
| `STRAGENT_GITHUB_OWNER` / `_REPO` / `_BRANCH` | `Lanigelevent` / `str-agent` / `main` | T-262：fork 用 env 覆盖 |
| `STRAGENT_GITHUB_AUTHOR_NAME` / `_EMAIL` | 上游作者 | T-262：fork 用 env 覆盖 |
| `GITHUB_TOKEN_FILE` | `~/.config/example/github.token`（存在则沿用；否则 `~/.config/str-agent/github_token`） | token 文件路径（值永不进仓/进日志） |

## 机制（2026-11-28 实战沉淀，均有失败实测背书）

1. **fork guard**：本地 main ≠ 远端 head → 立即中止（返回 1）。双写会把分叉固化进远端——手动 re-export 提交是分叉的头号来源（实测两次被拦）。
2. **mode 感知 delta**：比 `(mode, sha)` 对而非只比 blob sha——执行位漂移（gradlew 100644→100755，公开 CI exit 126 实测）blob sha 不变。
3. **归一字节上传**：`git cat-file blob <sha>` 读索引归一字节，不读工作树字节——CRLF 工作树文件上传后远端 blob sha ≠ 索引 sha，delta 永不收敛（实测死循环）。
4. **同源双写**：GitHub API 构造忠实（同字段对象 sha 逐字节相等，实测验证）——远端创建后本地同字段 commit-tree 重建并前进 main，两侧历史逐 sha 相等。`write-tree` 与远端 tree 不等、或本地重建 sha ≠ 远端返回 sha → 本地 ref 不动留人工核对。
5. **执行位粘性**：导出仓重建后用 `git update-index --chmod=+x gradlew gradlew.bat` 恢复（Windows 工作树 chmod 会被 fileMode=false 忽略，但索引设置粘滞）。

## 一次性对齐工具（档案）

`<local-tmp>/align_history.py`（未进仓）是 2026-11-28 双仓历史对齐的复刻实验脚本——结论已沉淀在 D4 P-256 追记 2（API 构造忠实性的实证方法）。历史对齐如需重做，参照 D4 实录从本地对象字节读字段。

## 安全边界

- token 只从文件读取（路径可配），值不打印、不进提交、不进日志；
- 本工具**不进公开仓**（含本机 secrets 路径约定——export 白名单已排除并有 credential-path gate 规则 + 负控）；
- 旧链回滚：公开仓历史重置前的回滚点见 D4 P-256 追记 2。
