# semantic.json 格式 v1

顶层字段：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| schemaVersion | int | 是 | 固定 1 |
| terms | array | 否 | 术语定义 |
| metrics | array | 否 | 指标定义 |

terms[]：

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| id | string | 是 | `^[a-z][a-z0-9_]{0,63}$`，一旦发布不可改 |
| name | string | 是 | 中文展示名 |
| aliases | string[] | 否 | |
| definition | string | 否 | ≤ 200 字 |
| unit | string? | 否 | |
| constraints | string[] | 否 | |
| owner | string? | 否 | |
| deprecatedAt | long? | 否 | |
| replacedBy | string? | 否 | deprecatedAt 非空时必填且指向已存在 id |

metrics[]：

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| id | string | 是 | 同上 |
| name | string | 是 | |
| aliases | string[] | 否 | |
| definition | string | 否 | |
| expression | string | 是 | 裸表达式或完整聚合表达式 |
| agg | string | 否 | sum/avg/min/max/count/median/p25/p75/distinct |
| metricType | string | 否 | simple/ratio/derived/cumulative/conversion/percentage |
| unit | string | 否 | |
| dimensions | string[] | 否 | |
| grain | string | 否 | total/month/quarter/year |
| additivity | string | 否 | additive/semi_additive/non_additive |
| tests | array | 否 | 定义自检 |
| version | int | 否 | 默认 1 |
| owner | string | 否 | |
| builtin | bool | 否 | 内置指标不可被同名覆盖 |
| deprecatedAt | long? | 否 | |
| replacedBy | string? | 否 | |
| fields | object | 否 | 规范字段名 → 别名数组；列名匹配依据（S3.3 编解码往返需要） | |

校验规则：
1. schemaVersion 必须为 1。
2. 所有 id 必须唯一且符合正则。
3. ratio 类型必须同时有 numerator 与 denominator（写进 expression 时须显式标注）。
4. deprecatedAt 非空 → replacedBy 必须指向已存在的 id。
5. terms 数量 ≤ 50（沿用 SEMANTIC_MAX_TERMS）。
