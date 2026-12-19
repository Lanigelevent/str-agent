# publish.py — 一键双仓发布（D4 P-270）

把「本地门禁 → 内部 Git 服务 push → 内部 Git 服务 CI 绿 → 导出索引 → GitHub 双写 → 验证 → GitHub CI 绿」收进一个入口。
任一段失败即停，默认跑**全量门禁**。

## 用法

```bash
python scripts/publish.py                    # 全量门禁 + 推送 内部 Git 服务 + 同步 GitHub
python scripts/publish.py --dry-run          # 只跑前置检查与全量门禁，零外部写
python scripts/publish.py --message "docs: ..."   # 覆盖公开仓 commit message
python scripts/publish.py --self-test        # 纯函数自测（零网络零凭据）
```

## 七阶段

| 阶段 | 动作 | 失败处理 |
|---|---|---|
| 0 前置 | 工作区无 tracked 改动、无非白名单未跟踪、与 origin/master 同步、token 文件与 JDK17 在位 | 立即中止，列出 BLOCKER |
| 1 门禁 | lint / check-docs / secret-scan ×2 / sync self-test / gen-report-libs --check → `cleanTest test`（打印用例总数）/ apiCheck / bench → 覆盖率（`jacocoTestReport -Pcoverage` + `coverage-gate.py`，缺 JaCoCo 时显式 SKIP）→ export gate | 任一 exit≠0 即停 |
| 2 推送 | `git push origin master` | 中止，不进入双写 |
| 3 内部 Git 服务 CI | 按 `head_sha` 等 内部 Git 服务 run 到 `completed+success` | **红了立即停，绝不进入 GitHub 同步** |
| 4 索引 | 导出已在阶段 1 完成；`git add -u` + 显式 untracked 路径，**不用 `git add -A`** | 中止 |
| 5 双写 | `sync-public-repo.py <message> <sha>`（fork guard / mode 感知 / 同源双写） | 中止 |
| 6 验证 | local == origin/master | 中止 |
| 7 GitHub CI | 按导出仓 HEAD 等 GitHub run 到 `completed+success` | 不等即中止 |

## CI 终态判据

- `status=completed` 且 `conclusion=success` → **green**；
- `status=completed` 但 conclusion 为 `null` / `failure` / `cancelled` / `skipped` → **red**（绝不静默放过）；
- `queued` / `in_progress` → pending，轮询至终态（默认 25 分钟超时）。
- 按 `head_sha` **精确匹配**目标 run——不拿旧 run 的绿冒充本次提交；无目标 run 显式失败，delta=0 也不假绿。
- 内部 Git 服务：`INTERNAL_GIT_TOKEN` + Actions API（list 的 `head_commit` 为空，须逐条 detail 取 `head_sha`）；GitHub：复用 token 文件。
- `--self-test` 27 判据，含 CI 负控（completed+null 必红）、阶段顺序（内部 Git 服务 等待先于 GitHub 同步）、`cleanTest` 与 JUnit XML 计数、零网络 HTTP 桩。

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `STRAGENT_JDK17_HOME` | `<本机用户目录>\toolchain\jdk-17` | 本机默认 java 是 21，必须显式指定 17 |
| `STRAGENT_EXPORT_DIR` | `build/export-public` | 与 sync-public-repo.py 同源 |
| `GITHUB_TOKEN_FILE` | `~/.config/example/github.token`（存在则沿用；否则 `~/.config/str-agent/github_token`） | token 值永不进仓/进日志 |

## 安全边界

- **`--dry-run` 零外部写**：不 push、不 API POST/PATCH，只跑门禁。
- **`git add -A` 恒不用**：导出仓索引用 `add -u` + 显式路径（自测含负控）。
- **前置检查拦漂移**：ahead/behind≠0、dirty、非白名单未跟踪（如 `junk.tmp`）全部拦下；`.reference-harness/` / `.zwork/` / `.box-agent/` / `memory/` 属会话产物或本地记忆，白名单放行（均不进公开仓）。
- **凭据不外泄**：token 只读文件，不打印；本脚本不进公开仓（`export-public.py` 排除列表 + gate 校验）。

## 自测

`--self-test` 覆盖 27 判据，含负控：ahead / behind / dirty / 非法未跟踪必须拦，
`add -A` 必须不出现在 stage 计划中。与 `secret-scan --self-test`、`sync --self-test` 同构。
