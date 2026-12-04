# D13 · 插件契约与 DeepSeek Harness 对齐

> 结论先行：**Str Agent 已对齐 DeepSeek Harness（the reference harness）的「万物皆插件」模型**——
> 自描述为 the reference harness 插件类型、用 `inject` 静态声明宿主缝（capability safety）、以 `contributes` 暴露能力面，
> 并导出严格 the reference harness 形态清单 `toDshManifestJson()`。物理即插即用通道有**两条 MCP 传输**：
> **stdio**（宿主一条命令拉起，dev-agent 同款）与 **localhost:7787 MCP Streamable HTTP**（带 Bearer，
> `tools/call` 可走 SSE 渐进响应；已实装、已测）。
> 本项目是**纯插件类 Agent，本身不独立运行**，由任意宿主装载。

---

## 1. the reference harness 插件模型（官方，已联网核实）

来源（2026-10-25 核实）：
- 架构总览：<https://deepseekharness.online/en/guide/architecture>
- 插件解剖：<https://deepseekdocs.com/en/docs/learn/core/plugin-anatomy>
- 插件指南：<https://deepseekdocs.com/en/docs/user-guide/plugins>
- 插件类型分类：<https://the reference harness-plugin.com/zh-CN/blog/what-is-a-deepseek-plugin>

核心要点：

1. **万物皆插件**：建立在 Cordis 插件系统之上；模型/工具/技能/会话/沙箱/存储/循环/调度/UI 都是独立 Cordis 插件。
2. **插件 = Cordis 插件 + 清单声明**：清单是 `package.json` 的 `dsh` 字段（**没有 `dsh.plugin.json` 这种文件**；`.dsh-plugin` 是外部注册机制，非内核）。
3. **插件形式**：Bundle plugin（`dsh.bundle.patch` 自带 patch 层）、Client/双面体（`dsh.client` + `exports["./client"]`）、Profile 依赖（`dsh.profile.bundles`）。
4. **能力安全（capability safety）**：插件在加载时**静态声明**要注入的服务（`inject`），未声明即被 context 代理拒绝——「先声明后用」。
5. **能力缝（Seam）**：可替换能力分三角色——Service Definition（接口）/ Service Provider（实现）/ Consumer（使用）。
6. **插件类型分类**：工具与能力 / 技能 / 记忆 / 界面增强 / 工作流与自动化 / 模型与提供方 / 通知与集成 / 趣味。
7. **可追踪**：append-only 会话日志记录一切（系统提示、CoT、工具调用与结果、子代理派发、上下文注入）。

---

## 2. 差距与对齐映射

| the reference harness 概念 | 改造前（自创契约） | 改造后（对齐 the reference harness） | 落点 |
|---|---|---|---|
| 插件类型分类 | 无（仅 `kind: agent-engine`） | `pluginType = [TOOLS, WORKFLOWS]` | `StrAgentPluginManifest.pluginType` |
| 静态依赖声明 `inject` | `requiredHost`（字符串对，松散） | `inject: List<Seam>`（the reference harness 语义、带 required） | `STR_AGENT_INJECT_SEAMS` |
| 能力面 `contributes` | `provides`（扁平 list） | `contributes: List<Seam>`（PROVIDER 角色） | `STR_AGENT_CONTRIBUTE_SEAMS` |
| 严格 the reference harness 清单 | 无 | `toDshManifestJson()` 导出 `dsh` 字段形态 | `StrAgentPluginManifest.toDshManifestJson` |
| 能力安全校验 | `ctxHas(name)` 松散 | `load()` 校验 `inject` 必需缝（缺失即抛） | `StrAgentHost.load` |
| 物理即插即用通道 | `mcp-service` 文字描述 | 实装 localhost:7787 MCP（Bearer 鉴权，已测） | `data/.../McpBridge.kt` + `McpBridgeTest` |

**未对齐/刻意保留（说明）**：
- the reference harness 以 TypeScript/Cordis 实现，Str Agent 是 Kotlin/JVM。本仓库的对齐是**契约语义对齐 + 通用 MCP 桥接**，而非把 Str Agent 改写成 Cordis 插件（见 §5 可选 TS shim）。
- the reference harness 清单写在 `package.json` 的 `dsh` 字段；本仓库用 `str-agent.plugin.json` 承载等价信息（the reference harness 内核无此文件，故作为参考副本 + `toDshManifestJson()` 运行时导出）。

---

## 3. Seam 模型（能力缝）

Str Agent 与宿主以 seam 解耦，与 the reference harness「Service Definition / Provider / Consumer」同构。

### 3.1 消费的缝（CONSUMER，装载时静态声明）
| seam id | contract | 必需 | 说明 |
|---|---|---|---|
| `model` | `LlmClient` | ✅ | OpenAI 兼容 /chat/completions（宿主或 the reference harness llm 缝提供） |
| `storage` | `DatasetStore` | ✅ | 键值文档存储（报告草稿/索引） |
| `prefs` | `PrefsStore` | ✅ | 键值偏好存储 |
| `session` | `TraceSink` | ⬜ 可选 | 可追加轨迹日志；宿主不提供时用内置 `InsightTrace` 兜底（Phase 0 已实现） |

### 3.2 贡献的缝（PROVIDER，能力面）
| seam id | contract | 说明 |
|---|---|---|
| `report` | `agent-report` | 深挖/标准数据分析报告 |
| `followup` | `agent-followup` | 追问与答疑（先查数再答） |
| `review` | `agent-review` | 数字归属/口径/因果/越界确定性审查 |
| `editorial` | `agent-editorial` | 编辑部多层级流水线 |
| `mcp-bridge` | `service` | localhost:7787 MCP Streamable HTTP，任意 MCP 宿主即插即用 |

---

## 4. 三种宿主挂载路径（即插即用）

### 路径 A · Kotlin 宿主（同进程，最高性能）
任何 Kotlin 宿主构造 `StrAgentHostContext(llm, prefs, kv, pluginDir)`，调用 `StrAgentHost.load(StrAgentPlugin())`。
宿主无需了解内部引擎；装载时按 `inject` 校验，缺失必需缝即抛错（capability safety）。
> 例：本仓库 `host` 模块即此类宿主（参考宿主 + 无头 MCP 桥进程，AD-020 后 `app` 模块已删除）；`data` 模块提供 `LlmClient`/`PrefsStore`/`DatasetStore` 实现。

### 路径 B · DeepSeek Harness（经由 MCP 桥，跨语言）
Str Agent 在任意宿主内启动 `McpBridge`（localhost:7787，Bearer 鉴权），把能力面暴露为 MCP tools。
the reference harness 作为 MCP 客户端接入后，即可在 the reference harness 的 agent 循环里调用 `report`/`followup`/`review`/`editorial`——
**无需把 Str Agent 改写成 Cordis 插件**，Path B 即「即插即用」实现。

### 路径 C · 任意 MCP 客户端（Claude Desktop / Cursor / 自研 UI）
同 B：只要宿主支持 MCP Streamable HTTP + Bearer，即可消费 Str Agent 能力面。
这是「各种环境下即插即用」的最广覆盖通道。

---

## 5. 「纯插件、不独立运行」原则

- **产品 = 插件**（`str-agent` + `core` 引擎；`data` 提供端口实现）。
- `host`（参考宿主 / 无头 MCP 桥）、`data`（端口实现）均为**宿主适配层**，不是产品本体；
  它们把 Str Agent 插件「装载进某个环境」，而非产品自己独立运行。
- 禁止让插件直接依赖某个宿主的运行时：插件只声明缝（`inject`/`contributes`），由宿主注入。

### 可选后续（不在本仓库范围内）
若要在 the reference harness 的 **Node 运行时内**把 Str Agent 作为真正的 Cordis 插件运行（比 MCP 桥更深一层集成），
需另建一个 TS 子项目：`export function apply(ctx, config)` + `package.json` 的 `dsh` 字段 + `dsh.client` 双面体，
内部以子进程或 gRPC 调起 Kotlin 引擎，或把 `McpBridge` 作为该插件的 tool provider。
本仓库已通过 `toDshManifestJson()` 把契约暴露出来，TS shim 可直接消费，无需改动 Kotlin 侧。

---

## 6. dev-agent 形态对齐（AD-021）

参照同族项目 `dev-agent`（本机 `<本机用户目录>\Desktop\agent\dev-agent`）的插件形态，把 str-agent 的对外契约补成同一套。
dev-agent 的核心主张是：**能力只打包一次（MCP 服务器），宿主各自用自家插件机制接线** —— str-agent 采纳这一条。

| dev-agent | str-agent | 说明 |
|---|---|---|
| `.zcode-plugin/plugin.json` | `.zcode-plugin/plugin.json` | ZCode 插件清单：name/version/description/author/skills/commands/mcpServers |
| `agent.json` | `agent.json` | agent 身份 + includes + args（声明值，与代码常量一一对应） |
| `skills/<name>/SKILL.md` | `skills/str-agent-analysis/SKILL.md` | 带 frontmatter 的能力说明（教宿主模型「怎么按顺序用工具」） |
| `commands/<name>.md` | `commands/str-agent-report.md` | 带 frontmatter 的命令入口（`$ARGUMENTS` 约定） |
| `mcp/review_mcp.py`（stdio MCP 服务器） | `host --transport stdio` | 能力打包为 MCP 服务器，宿主一条命令拉起 |
| `interop/the reference harness/`（cordis.yml + README） | `interop/the reference harness/`（同款） | the reference harness 声明式接入（官方 `@deepseek-ai/dsh-mcp-client` 桥接） |

### 6.1 两种传输，一份能力面

| 传输 | 启动方式 | 鉴权 | 适合 |
|---|---|---|---|
| **stdio** | 宿主一条命令拉起：`java -cp <plugin>/host/build/install/str-agent-mcp/lib/* com.stragent.host.HostMainKt --transport stdio` | 无（进程边界即信任边界，进程随宿主生死） | 插件市场 / 宿主内嵌（dev-agent 同款） |
| **http** | 独立长驻服务 `127.0.0.1:7787` | Bearer token | 多客户端共享一个实例、人工调试 |

两种传输**共用 `McpBridge.dispatch` 一份 JSON-RPC 分发实现**，两条接线暴露的工具面**逐字相同**
（对拍由 `data/McpHttpSseTest` 的跨传输一致性用例钉住：同一批请求在 stdio 与 http 上的进度帧序列与结果帧必须一致）。

> **工具面现值（P-036 时点实测）**：`tools/list` = **28 条** = 4 条 `stragent_*` 数据契约
> + `stragent_generate_report` / `stragent_ask_followup` / `stragent_recall_memory` 三条插件能力
> （第三条**只在宿主接了记忆层时注册**，未接就不出现——工具目录不骗人）+ 16 个策展分析工具（`get_overview` …
> `audit_report`，绑会话当前数据集、参数用列名）+ `stragent_aggregate_csv` / `stragent_profile_csv` 两条按路径的
> 本地文件分析（按规模自动切档）+ `stragent_provenance` 溯源复核 + `stragent_compute` 受控计算 + `stragent_analyze_image` 看图。
> 数字会随能力增量变化，**现取**：`:host:run --transport stdio` 发一条 `tools/list`，或 `--capabilities`。
> 网络型工具（web_search / web_fetch）**不进对外工具面**（只读边界）；`stragent_recall_memory` 虽在工具面里，
> 但它是**只读**的——只把此前会话的复述摊开，不改数据、不参与溯源重放（记忆会变，重放不出同一个结果）。

> **进度通知两条传输都成立（T-005 / P-033 / P-034）**：stdio 带 `_meta.progressToken` 即发
> `notifications/progress`；http 额外要求 `Accept: text/event-stream`，命中才把该请求切成 **SSE 渐进响应**
> （同一条流：进度帧… + 最后一个结果帧），否则维持一次性 JSON —— **不猜客户端能力**。帧形制与 stdio 同源
> `data/McpFrames.kt`。http 侧仍是**单线程服务**（一次只处理一条连接，长流式期间后续请求排队），这是刻意的取舍，
> 多客户端并发要上线程池时先改这条。


### 6.2 打包与发布

```bash
gradlew :host:installDist   # → host/build/install/str-agent-mcp/{bin,lib}
```

`.zcode-plugin/plugin.json` 的 `mcpServers` 指向该目录的 `lib/*`（Java classpath 通配，跨平台）；
发布插件包时把 `host/build/install/str-agent-mcp` 一并打进去即可 —— **没有 APK、没有桌面应用**，
交付物就是「插件清单 + 能力说明 + 一个 MCP 服务器」。

### 6.3 契约并存（不互斥）

the reference harness 侧（§1–§5：pluginType / inject / contributes / `toDshManifestJson()`）**全部保留**；
dev-agent 侧（ZCode 插件清单 / skills / commands / agent.json）是**新增的另一层接线**，
两套清单并存：the reference harness 面向 Cordis 系宿主，ZCode 插件清单面向 ZCode 系宿主。

---

## 7. 验收

- `:str-agent:test` → `StrAgentPluginTest` 全过，新增 `manifest aligns with DeepSeek Harness plugin model` 断言
  （pluginType / inject / contributes / `toDshManifestJson` 严格形态均通过）。
- `:core:test` + `:bench:benchmark` → 既有 237/237 + 110 全绿，未受影响。
- `StrAgentHost.load` 在缺少必需缝时会抛 `IllegalArgumentException("宿主缺少插件所需缝(the reference harness inject): ...")`（capability safety 落地）。
