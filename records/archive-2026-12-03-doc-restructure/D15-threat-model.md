# D15 · 威胁建模（STRIDE）

> 对 Str Agent 的 4 个攻击面做 STRIDE 分析，列出威胁、风险等级、现有缓解、残余风险和行动项。
> 更新日期：2026-10-28（T-045 传输层安全 + T-046 凭据与审计卫生落地后复核）

---

## 攻击面一览

| # | 攻击面 | 暴露范围 | 入口点 |
|---|---|---|---|
| A | MCP HTTP 端点 | 同设备进程（127.0.0.1:7787） | POST /mcp, GET /ui, GET /events |
| B | API Key 存储 | 本机文件系统 | StepfunConfig → JvmKeyStore → 文件 |
| C | 数据库工具 | 外部数据库（JDBC） | stragent_db_connect / db_query |
| D | SSE 事件流 | 同设备浏览器 | GET /events (SSE) |

---

## A. MCP HTTP 端点（127.0.0.1:7787）

| 威胁类别 | 具体威胁 | 风险 | 现有缓解 | 残余风险 | 行动项 |
|---|---|---|---|---|---|
| **S**poofing | 无 token 进程冒充合法客户端 | 高 | Bearer token 鉴权（`SecureRandom` 128-bit/32 hex、常量时间比较、日志只留指纹；T-046） | Token 在 HTTP header 明文传输（非 TLS） | 本地绑定无需 TLS；如需跨网络须加 TLS 反代 |
| **T**ampering | 篡改 tools/call 参数注入恶意 SQL | 中 | db_query 有 validateReadOnly 白名单（仅 SELECT/WITH） | 其他工具无参数校验 | 为每个工具加 input validation |
| **R**epudiation | 客户端否认发起过某次调用 | 中 | ProvenanceRecorder 记录工具名+脱敏参数+参数/结果哈希+耗时+会话 id（T-046） | 不记录调用方身份 | 日志中增加客户端标识 |
| **I**nformation Disclosure | /events SSE 泄露其他会话进度 | 中 | 会话分桶（Mcp-Session-Id）+ 事件按会话过滤（T-045） | 无会话事件不进入具名会话流（已隔离） | 已落地（T-045） |
| **D**enial of Service | 高频请求耗尽 4 线程池 | 高 | 弹性池（核心 4 / 上限 64）+ 限流在鉴权后；远程绑定默认 `10 req/s、burst 20`（T-045） | 回环默认不限流（单机自用的显式选择） | 已落地（T-045）；按 session/IP 分桶随 T-048 |
| **E**levation of Privilege | 通过工具链间接执行危险操作 | 低 | 只读工具面（无删除/网络写入） | db_query 的 SQL 注入 | validateReadOnly 已防 DDL/DML |

## B. API Key 存储（JvmKeyStore + StepfunConfig）

| 威胁类别 | 具体威胁 | 风险 | 现有缓解 | 残余风险 | 行动项 |
|---|---|---|---|---|---|
| **S**poofing | 偷取 Key 文件冒充用户 | 高 | 文件权限收紧（POSIX setReadable/Writable） | **Windows 上 Java 无法改 ACL**；明文存储 | **T3 AES 加密** |
| **T**ampering | 篡改 prefs.properties 中的 Key | 中 | Key 单独存文件（不混在 prefs 中） | 文件可被任何同用户进程修改 | AES 加密 + GCM 认证标签 |
| **R**epudiation | 无法追溯 Key 何时被读取 | 低 | 无 | 无访问日志 | 结构化日志记录 Key 读写事件 |
| **I**nformation Disclosure | Key 明文落盘 | **高** | 环境变量 STRAGENT_API_KEY 优先（不落盘） | 默认路径明文存储 | **T3 AES 加密** |
| **D**enial of Service | 删除 Key 文件导致服务不可用 | 低 | 无 | 无备份 | 可接受（用户重新配置即可） |
| **E**levation of Privilege | 通过 Key 访问其他用户数据 | 低 | Key 绑定单服务商 | 无 | 可接受 |

## C. 数据库工具（stragent_db_*）

| 威胁类别 | 具体威胁 | 风险 | 现有缓解 | 残余风险 | 行动项 |
|---|---|---|---|---|---|
| **S**poofing | 伪造 connectionId 访问他人连接 | 低 | connectionId 为 `db_<UUID>`（T-047） | UUID 不可枚举；同进程内拿到 id 仍可用 | 已落地（T-047） |
| **T**ampering | SQL 注入（参数化不充分） | 中 | validateReadOnly 拒绝 DDL/DML、文件/网络来源函数与路径字面量（T-047） | 读取越权（查到不该看的数据） | 数据库层做行级权限 |
| **R**epudiation | 否认执行过某条 SQL | 中 | ProvenanceRecorder 记录脱敏 SQL（结构）+ 原文哈希 + 会话 id（T-046） | 原文只以哈希形式可比对 | 已落地（T-046）：不存明文是设计选择，不是缺陷 |
| **I**nformation Disclosure | 查询结果包含敏感数据 | 中 | 无 | 无脱敏 | 加列级脱敏选项 |
| **D**enial of Service | 大查询耗尽内存 | 中 | 外层 `LIMIT 50001` 探针 + 5 万行读上限 + 5s 看门狗 `Statement.cancel()`（T-047） | 取消依赖驱动支持 `cancel()`（DuckDB 已验证）；单行超大字段仍可能占内存 | 已落地（T-047） |
| **E**levation of Privilege | 通过 UNION 等读取其他表 | 低 | validateReadOnly 检查关键字 + 来源函数黑名单（T-047）；只读账号是硬保证 | 非 SQL 解析器，注释/字符串命中同样拒绝（宁可保守） | 完整 parser 更后 |

## D. SSE 事件流（GET /events）

| 威胁类别 | 具体威胁 | 风险 | 现有缓解 | 残余风险 | 行动项 |
|---|---|---|---|---|---|
| **S**poofing | 无 token 浏览器连 SSE | 低 | /events 强制 Bearer：header 或 `?token=`（EventSource 不能设 header，T-045）；token 为 CSPRNG 128-bit、常量时间比较、日志只留指纹（T-046） | token 出现在浏览器地址栏/历史（本地优先可接受；远程建议 TLS 反代） | 已落地（T-045 + T-046） |
| **T**ampering | 篡改 SSE 流内容 | 低 | 服务端写流，客户端只读 | 无 | 可接受 |
| **R**epudiation | 否认收到某条事件 | 低 | 无 | 无回执机制 | 可接受（UI 增强非核心） |
| **I**nformation Disclosure | SSE 流泄露其他会话数据 | 中 | 事件按会话订阅/过滤，A 会话事件不进 B 的流（T-045） | 无会话事件只投进程内全局订阅者 | 已落地（T-045） |
| **D**enial of Service | 大量 SSE 连接耗尽线程 | 高 | 连接额度 8（超出 429 + Retry-After）+ 每连接有界队列丢帧计数；弹性池隔离短请求（T-045） | 单机并发上限 8 条（显式） | 已落地（T-045） |
| **E**levation of Privilege | 无 | 低 | 无 | 无 | 可接受 |

---

## 风险热力图

```
风险等级    攻击面
            A(MCP)  B(APIKey)  C(DB)  D(SSE)
Spoofing    高      高         低     低
Tampering   中      中         中     低
Repudiation 中      低         中     低
InfoDisc    中      高★        中     中
DoS         高★     低         中     高
Elevation   低      低         低     低
```

★ = 最高风险项，已在 T3/T4 中处理。

## 行动项汇总

| 优先级 | 行动项 | 对应任务 | 状态 |
|---|---|---|---|
| P0 | API Key AES 加密 at rest | T3 | 待执行 |
| P0 | McpBridge 限流器 | T4 | **已执行（T-045，2026-10-28）**：鉴权后检查，远程默认开启 |
| P1 | SSE 订阅加会话过滤 | T-045 | **已执行（2026-10-28）** |
| P1 | SSE 最大连接数限制 | T-045 | **已执行（2026-10-28）**：8 条 |
| P1 | db_query 加 LIMIT 强制 + 超时 | T-047 | **已执行（2026-10-28）**：外层 LIMIT 50001 + 读上限 5 万 + 5s 看门狗 cancel |
| P2 | SQL parser 替代关键字匹配 | T-047 部分 | **部分执行（2026-10-28）**：函数/表函数白名单 + 路径字面量已在同一入口拒绝；完整 parser 更后 |
| P2 | connectionId 改用 UUID | T-047 | **已执行（2026-10-28）** |
| P2 | 审计日志记录 SQL 明文 | T8(日志) | **已改判（T-046）**：不记明文——只存脱敏语句 + 原文哈希 + 会话 id（审计可用且不搬运业务数据） |
