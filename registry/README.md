# MCP Registry 注册准备（A-3）→ 已发布（T-216，2026-11-30）

`server.json` 已按官方规范 `2025-12-11` schema 对齐，并已发布到官方 Registry：
**`io.github.Lanigelevent/str-agent@1.1.0`**（registry API 收录验证通过，元数据全量在列）。

## 当前形态与理由

- **name `io.github.Lanigelevent/str-agent`**：命名空间取 GitHub 登录名的**规范大小写**——
  registry 按 `io.github.<Login>/*` 大小写敏感授 namespace（小写变体实测 403：`You have
  permission to publish: io.github.Lanigelevent/*`）。
- **repository**：`url + source=github + id=1466295497`（官方建议附 GitHub repo id，
  防仓库复活攻击）。
- **packages（mcpb）**：GitHub Release v1.1.0 直链 + `fileSha256` + stdio transport +
  可选 `STRAGENT_API_KEY` 环境变量声明（isRequired=false, isSecret=true）。
- **version `1.1.0`**：与根 `build.gradle.kts`（BuildInfo 单一事实源）一致。

## 发布记录（2026-11-30，T-216）

1. 公开仓同步：`export-public.py`（893 文件 GATE GREEN）→ export 仓索引 `git add -A`
   → `sync-public-repo.py`（7 文件 delta，main → 3bb9d90，双写逐 sha 相等）。
2. Release v1.1.0 + `str-agent-mcp-1.1.0.mcpb` 资产（94MB = manifest v0.3 + fatJar；
   包内 jar 与直跑 jar `--list-tools` 44 条逐字节一致）。
3. `mcp-publisher validate`（v1.8.21，对线上校验规则）通过 → 认证 → publish → 收录验证。

**认证口径**：`mcp-publisher login github --token <PAT>`（官方文档：个人命名空间裸 token 可发）。
设备流（`login github`）因本机到 github.com web/oauth 端点链路间歇不稳被放弃
（EOF×5 实证；api.github.com 与 registry.modelcontextprotocol.io 实测稳定）。

## 后续发版动作（v1.2.0 起，三步）

1. bump 根 `build.gradle.kts` 的 `version`（唯一源）；
2. 公开仓同步（export-public.py → export 仓 `git add -A` → sync-public-repo.py）；
3. 重建 mcpb（manifest v0.3 + 新 fatJar）→ 新 Release → 更新 `server.json` 的
   `version` 与 `packages[0].identifier/fileSha256` → `mcp-publisher publish`。

> 注：本机 helper（`build/tmp/make_mcpb.py`、`build/tmp/create_release.py`、
> `build/tmp/registry_publish.py`）未收编 `scripts/`（gitignored）——下次发版时先收编
> （加 env 覆盖与 token 文件路径约定同 sync 工具）。

## 诚实边界

- Registry 官方口径仍在 **preview**：GA 前可能有 breaking change / 数据重置。
- 本机到 github.com web/oauth 链路间歇不稳：设备流不可用；后续自动化可走
  **Actions OIDC**（`login github-oidc`，`permissions: id-token: write`，官方推荐形态，
  未实施——每次发版走 PAT 口径即可）。
- 发布审核：registry 有 moderation policy；listing 可被下架（发布 ≠ 永久收录承诺）。
