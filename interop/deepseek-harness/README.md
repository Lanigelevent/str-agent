# DeepSeek Harness（dsh）互操作层

把 Str Agent 的能力接入 [DeepSeek Harness](https://github.com/deepseek-ai/the reference harness)
——基于 Cordis 插件框架、口号 "Everything is a Plugin" 的 TypeScript Agent Harness。

本目录形态**对齐同族项目 `dev-agent` 的互操作层**（`interop/the reference harness/`）：能力只打包一次
（MCP 服务器），宿主各自用自家插件机制接线。

## 架构：一个可执行适配器 + 两种接线

```
                       ┌─ dsh ── @deepseek-ai/dsh-mcp-client（官方桥，stdio）
Str Agent MCP 服务器 ←─┤
（com.stragent.host.HostMainKt --transport stdio） └─ ZCode ── .zcode-plugin/plugin.json 的 mcpServers
                       （同一份能力面）                （其他 MCP 宿主同理）
```

能力只打包一次，宿主各自接线 —— 这正是 dsh "万物皆插件" 的做法：外部能力 = MCP 服务器，
dsh 侧由第一方桥接插件消费。

## dsh 接线（声明式，零 TS 源码）

```bash
pnpm dsh web --patch ./interop/the reference harness/cordis.yml.example
```

`insert` 块声明一个 `@deepseek-ai/dsh-mcp-client` 插件实例，stdio 拉起 Str Agent 的 MCP 服务器；
dsh 内工具名形如 `mcp__str-agent__stragent_generate_report`，本节示例只列常用的 7 个：
`stragent_import_table`、`stragent_get_column_profile`、`stragent_get_group_aggregate`、
`stragent_list_rows`、`stragent_generate_report`、`stragent_ask_followup`、`stragent_recall_memory`。
（对外工具面的**全部**条数会随能力增量变化，现取 = `:host:run --transport stdio` 发一条 `tools/list`。）

`autoApprove: []` 表示每次工具调用都需人工确认（安全默认）；要免确认可列出工具名。

## 前提：先构建 stdio 服务器

dsh 拉起的是本机 JVM 进程，需要先产出分发目录：

```bash
gradlew :host:installDist     # → host/build/install/str-agent-mcp/{bin,lib}
```

`cordis.yml.example` 里的 `args` 指向该目录的 `lib/*`（classpath 通配），按本机实际路径改。

## MCP 服务器契约

- **传输**：stdio 换行分隔 JSON-RPC 2.0（UTF-8，每帧一行）；协议版本 `2024-11-05` 兼容
  （本仓实现用 `2025-03-26`，与 HTTP 传输共用同一份 `McpBridge.dispatch` 实现）。
- **鉴权**：stdio 传输**不做 Bearer 校验** —— 进程边界即信任边界（进程由宿主拉起，生命周期与宿主一致）；
  HTTP 传输（127.0.0.1:7787）仍保留 Bearer 鉴权。
- **数据目录**：`STRAGENT_HOME` 环境变量指定（默认 `~/.str-agent`），模型 Key 走
  `STRAGENT_API_KEY` 环境变量优先，其次本机密钥文件（仅属主可读写）。
- **只读保证**：工具面只做查询/统计/生成报告，无删除、无外部写入。

## 原生工具插件（可选变体）

dsh 官方的原生插件形态是 TypeScript 模块：导出 `apply(ctx, config)`、`name`、`inject = ['tools']`，
用 `defineTool({...})` 定义工具并 `ctx.tools.register(...)` 注册。

本仓库**有意不随附**这种 TS 文件：能力已由 MCP 服务器承载，声明式接线可覆盖同一能力，
且少一层进程管理代码。若确需原生变体，照官方 API 包一层 `spawn`（`shell: false`）调
`java -cp ... com.stragent.host.HostMainKt --transport stdio` 即可。

## 本地验证

```bash
gradlew :host:test        # 含 MCP 桥真 HTTP 全链（tools/list 见 6 条工具）
gradlew :host:run --args="--transport stdio"   # 手动逐行喂 JSON-RPC
```

## 依据的公开资料

- DeepSeek Harness 官网页：https://deepseek.com/zh/harness
- 仓库：https://github.com/deepseek-ai/the reference harness （MIT，TypeScript）
- 文档站：https://the reference harness.github.io/the reference harness/
- 插件开发教程：https://github.com/deepseek-ai/the reference harness/tree/master/docs/user/develop/basic
- MCP 桥接插件：https://github.com/deepseek-ai/the reference harness/tree/master/packages/mcp/mcp-client
