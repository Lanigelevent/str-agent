# STR AGENT · Deterministic Provenance-Gated Data Analysis Agent

![License](https://img.shields.io/badge/license-Apache--2.0-blue)
![CI](https://github.com/Lanigelevent/str-agent/actions/workflows/ci.yml/badge.svg)
![JDK](https://img.shields.io/badge/JDK-17%2B-blue)
![MCP](https://img.shields.io/badge/MCP-2026--07--28-green)

[简体中文](README.md) | [English](README.en.md)

## Project Overview

Hand off "import data → clean → compute metrics → write a report" to a single tool call: pick the data, call `generate_report`, and a Chinese analysis report is produced — with **every number traceable back to source rows**.

Technically it is a pure-JVM agent plugin: a UI-less core plugin library, assembled by a reference host into a headless MCP server (stdio / HTTP transports), pluggable into any MCP client. Numbers are audited by code; the report text is written by a model; SQL is supplied by the caller.

Scope (read first): no bundled UI or installer (AD-020), no natural-language-to-SQL (AD-013/AD-024), no arbitrary Python/pandas execution platform, no SaaS / multi-tenancy; networked `web_search` / `web_fetch` stay off the public tool surface. The product does: data → deterministic gates → Chinese report. Report-quality conclusions must be verified by you; this page does not vouch for them.

| Key fact | Value |
|---|---|
| Platform | JVM 17+ (verified on Windows; Linux + JDK 17 container verified; macOS not verified). Pure JVM, no Android / GUI dependency |
| Dependencies | JDK 17 to build/run; bundled Gradle Wrapper 9.7.1 (SHA-256 pinned); `core` / `str-agent` have zero third-party runtime deps; the host module adds PDFBox and Batik; tier-2 uses DuckDB JDBC; Python 3 only for gate scripts |
| Network | The tool never initiates network calls; HTTP binds `127.0.0.1:7787` (Bearer) by default. Outbound only: your LLM endpoint, vision endpoint, optional read-only object-storage import, optional OTel export, and in-report-chain `web_search` |
| License | Apache-2.0 on both remotes (see "License") |

## Table of Contents

- [Project Overview](#project-overview)
- [Use Cases](#use-cases)
- [Core Features](#core-features)
- [Installation & Usage](#installation--usage)
- [Configuration](#configuration)
- [Usage Examples](#usage-examples)
- [Repository Layout](#repository-layout)
- [Testing](#testing)
- [Contributing](#contributing)
- [License](#license)

## Use Cases

- Import CSV / Excel data and generate a Chinese analysis report with numeric provenance.
- Scenarios where every number must trace to source rows and each analysis must be replayable.
- Calling data-analysis capabilities from an MCP client (Claude Desktop, etc.) over stdio or HTTP.
- Intranet / offline environments: loopback-only HTTP by default; zero outbound when OTel is unconfigured.

Not suitable for:

- A standalone desktop app or installer; NL-to-SQL; an arbitrary Python/pandas execution platform.
- SaaS / multi-tenant / high availability; many concurrent jobs (Tasks are in-process, bounded, lost on restart).
- Expecting gates to guarantee correctness of conclusions — gates guarantee numeric provenance only.

## Core Features

| Capability | Description | Entry |
|---|---|---|
| Four data contracts | `stragent_import_table` / `stragent_column_profile` / `stragent_group_aggregate` / `stragent_list_rows`, field-by-field cross-language golden tests | MCP `tools/call` |
| Report generation | Data → deterministic gates → Chinese report; every number must enter the `allowed_numbers` whitelist | `stragent_generate_report` |
| Numeric provenance and formula recheck | Pure-code `verifyReport`: numbers outside the whitelist are "unprovenanced"; formulas must recompute from sourced operands | `core/verify` |
| Provenance ledger | Every tool call records parameters + result hash + dataset hash; replayable on demand | `stragent_provenance` |
| Dual-track data layer | tier-1 in-memory engine (≤ 10,000 rows; the report path always uses it); tier-2 DuckDB serves exploration and intermediate aggregation only | `engine-duckdb/`; `engine-parity` per-sample comparison |
| Report export | `.xlsx` / `.docx` / `.pdf` / `.pptx` / offline `.html` | Report tools |
| Independent document review | docx/pdf/xlsx/pptx/images/links → a fixed seven-section report; charts, formulas, merged cells, hidden content, comments/revisions, standards comparison, web checks and number provenance | `stragent_review_document` |
| Conversation routing | Four intents (review/analysis/followup/general) + model fallback on ambiguity + one prompt-strengthening pass + low-confidence clarification + mobile/voice/table shaping | `stragent_route_intent` |
| Elicitation | Two-round form → validate → re-ask; returns `cancel` immediately when no channel exists | `stragent_elicit_input` |
| Progress and streaming | `_meta.progressToken` progress frames; SSE with `Accept: text/event-stream`; token-by-token body reassembly | MCP headers / `_meta` |

### Known Limitations

| Limitation | Meaning | How to check |
|---|---|---|
| Numeric gate is not a semantic gate | `verifyReport` checks numeric and formula provenance; claim quality relies on coarse heuristics and may miss complex phrasing | `:core:test --tests "com.stragent.core.verify.*"` |
| Review is a baseline, not a sign-off | Deterministic rules plus structural parsing; PDF tables are heuristic, and chart trendlines/multi-axis pairing, image readings and standard interpretation still need human review | `:core:test --tests "com.stragent.core.review.*"` / `:host:test --tests "com.stragent.host.Review*"` |
| Report caliber = sample caliber | Reports over > 10,000 rows use deterministic systematic sampling; numbers describe the sample | import receipt `rows` / `analyzedRows` / `sampling.fingerprint` |
| Incomplete i18n | Model-facing text (tool descriptions / receipts / prompts) is deliberately zh-first; `messages_en` covers framework keys only | `core/src/main/resources/i18n/messages_en.properties` |
| tier-2 is exploration-only | Large wide tables cannot be reported online; reports always use tier-1 | `bench:benchmark` `engine-parity` |
| No real-IdP OAuth interop | OAuth 2.1 verified only against an RS256 self-built stub; remote bind refuses to start without an issuer (fail-closed) | `OAuthResourceServerTest` / `T146RemoteFailClosedTest` |
| Single runner, single concurrency; CI is not a sandbox | Jobs run with the runner user's privileges and can read that user's files | Keep repo and instance private |
| macOS not verified | Linux verified; macOS uncovered | Run the full gates on the target platform |
| Task recovery is handle-level | After restart, terminal task handles remain readable within TTL; non-terminal become failed (no resume); persistence is best-effort | `McpTaskStorePersistenceTest` |
| License history (resolved) | Apache-2.0 was declared for both remotes on 2026-12-03; the proprietary `LICENSE.txt` on internal Git service was replaced with the full Apache-2.0 text on 2026-12-07 | See "License" |

## Installation & Usage

### Requirements

| Item | Requirement |
|---|---|
| JDK | 17+, with `JAVA_HOME` set |
| Build | Bundled Gradle Wrapper 9.7.1 (no preinstalled Gradle); first build needs network for dependencies |
| Console | On Windows run `chcp 65001` first, or Chinese banners/receipts render garbled (server data is UTF-8) |
| Python | 3.x, gate scripts only; not needed to run the product |
| Docker | Only for the container path |

### Route A: long-running HTTP service (recommended)

```cmd
gradlew.bat :host:installDist
set STRAGENT_HOME=%USERPROFILE%\.str-agent
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat
```

Expected banner (excerpt; the fingerprint differs per install):

```text
Str Agent · headless MCP host started
  MCP bridge : http://127.0.0.1:7787/mcp (Bearer auth)
  MCP token  : auth enabled (fingerprint xxxxxxxx; use --token for the full value)
```

Fetch the token in another window (prints the 32-hex value only):

```cmd
host\build\install\str-agent-mcp\bin\str-agent-mcp.bat token
```

### Route B: stdio (host-launched, no token)

Configure the MCP client with `host\build\install\str-agent-mcp\bin\str-agent-mcp.bat --transport stdio`; the process boundary is the trust boundary, so no Bearer is needed.

### Route C: container (HTTP transport)

```cmd
STRAGENT_OAUTH_ISSUER=https://idp.example.com docker compose up -d --build
```

With a JWT, requests match Route A (`http://127.0.0.1:7787/mcp`, `Authorization: Bearer <JWT>`); the data volume is `str-agent-data`. Compose fixes `STRAGENT_HTTP_BIND=0.0.0.0` inside the container. `up` aborts before start when `STRAGENT_OAUTH_ISSUER` is unset; with OAuth enabled, static Bearer tokens stop working.

## Configuration

### Data locations (`STRAGENT_HOME`, default `~/.str-agent`)

| Location | Contents | Safe to delete? |
|---|---|---|
| `<home>/kv/` | datasets (content-fingerprint keyed, 32MB per set), user metrics, semantic/session memory | Deleting empties persisted datasets and metrics |
| `<home>/checkpoints/` | phase checkpoints (atomic rename, POSIX 600) | Deleting abandons in-flight resumes |
| `<home>/prefs.properties` | preferences (incl. MCP token, `llm.nativeTools`, `agent.checkpoint`) | Deleting regenerates the token; plaintext keys must never be written here |
| `<home>/api-key` | LLM API key (optional) | Env var or key file only; never in the repo |
| `<home>/logs/` | runtime logs | Safe |
| `<home>/tasks.jsonl` | task-handle persistence (best-effort) | Safe; abandons handle recovery |

### Environment variables

| Variable | Value / default | When to set |
|---|---|---|
| `STRAGENT_HOME` | `~/.str-agent` | Change data/log location; Docker uses the `str-agent-data` volume |
| `STRAGENT_HTTP_BIND` | `127.0.0.1` | For LAN/container reachability; remote bind requires `STRAGENT_OAUTH_ISSUER` or refuses to start |
| `STRAGENT_API_KEY` | none | The report chain calls your LLM endpoint |
| `STRAGENT_SANDBOX` | off | Enables arbitrary Python (equivalent to granting RCE); only with trusted callers |
| `STRAGENT_OAUTH_ISSUER` | off | Switches remote bind to an OAuth 2.1 resource server (RS256 only) |
| `STRAGENT_OTEL_FILE` | none | Writes traces to local JSONL when no collector exists |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | none | Enables trace/metric/log export; unset = zero outbound |
| `STRAGENT_BENCH_EXTERNAL_DIR` | none | External SQL bench data dir (explicit SKIP when missing) |
| `STRAGENT_VISION_MODEL` / `STRAGENT_VISION_BASE_URL` | none | ChartQAPro vision model name / endpoint overrides |
| `llm.nativeTools` (prefs) | off | `on` enables native function calling (falls back to text on 400) |
| `agent.checkpoint` (prefs) | on | `off` disables resume |

### Security constraints

- HTTP `/mcp` and `/events` enforce Bearer auth (CSPRNG 128-bit / 32-hex token, constant-time compare, only an 8-hex fingerprint in the banner).
- Non-loopback listening requires explicit `STRAGENT_HTTP_BIND=0.0.0.0` plus `STRAGENT_OAUTH_ISSUER`; remote bind defaults to 10 req/s (burst 20).
- Writes are constrained by an allowlist and `STRAGENT_HOME`; xlsx/ods/docx extraction is capped at 256MB total (larger is rejected as a suspected zip bomb).
- SQL is read-only: single SELECT / WITH, 50k-row cap, 5s watchdog; the hard guarantee is a read-only database account.
- The Python sandbox is off by default; enabling it equals granting RCE and is not OS-level isolation.
- Outbound LLM traffic can pass an opt-in PII shield (`STRAGENT_PII_SHIELD=1`); passwords in the provenance ledger are redacted as `***`.

## Usage Examples

**Example 1: list tools (no `initialize` needed)**

```json
{"jsonrpc":"2.0","id":1,"method":"tools/list"}
```

```cmd
curl -s -H "Authorization: Bearer <token>" -H "Content-Type: application/json; charset=utf-8" --data-binary @req.json http://127.0.0.1:7787/mcp
```

Expected: `result.tools` contains the current surface (take it from `--list-tools`), starting with `stragent_import_table`. Protocol `2026-07-28` is stateless at the core; `tools/list` / `tools/call` do not require `initialize`.

**Example 2: import a 4-row CSV**

```json
{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"stragent_import_table","arguments":{"name":"quickstart","csv":"store,category,sales,count\nEast,A,1200,10\nWest,A,800,8\nEast,B,500,5\nWest,B,700,6"}}}
```

Expected: `datasetId` is a content fingerprint (the same CSV returns the same id), `rows` 4, `persisted` true. The request body must be UTF-8; GBK bytes still return 200 but garble column names, and aggregation later fails with "dimension column not found".

**Example 3: group-aggregate and inspect source rows**

```json
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"stragent_get_group_aggregate","arguments":{"datasetId":"<datasetId>","dimension":"store","metric":"sales","mode":"sum"}}}
```

Expected: `total` 2, `items` = East 1700 (share 0.53125) / West 1500 (share 0.46875); tools declaring `outputSchema` return both `structuredContent` and text. `stragent_list_rows` links back via `sourceRow`.

## Repository Layout

```text
core/           Analysis logic, the single source of truth (csv / dataset / brief / report / ai / verify / engine)
                Pure Kotlin, zero third-party deps, `android.*` forbidden
str-agent/      Agent engine plugin: toolset, editorial pipeline, plugin form
data/           Adapters: file store / HTTP LLM / prefs / MCP bridge / tool registry
engine-duckdb/  tier-2 columnar engine (DuckDB)
bench/          Evaluation harness + perf / concurrency gates + coverage baseline
host/           Reference host + headless MCP bridge process
fixtures/       Golden files (vendored; never edit values; LF pinned)
docs/           Daily docs: INDEX + 8 files (ARCHITECTURE / DECISIONS / OPERATIONS / USAGE / TESTING / CONTRIBUTING / TROUBLESHOOTING) + MIGRATION
records/        Append-only records, verbatim (CHANGELOG / D4 progress / D7 tasks / D8 memory / archived docs)
scripts/        Gate scripts (lint / check-docs / coverage-gate / gen-report-libs / secret-scan / publish …)
registry/       MCP Registry publication notes
.internal Git service/workflows   CI definitions (this remote); the GitHub remote adds ci.yml / heavy-gates.yml
```

Dependency direction is one-way: `host → data → str-agent → core`; `bench` / `engine-duckdb` → `core` are side paths (AD-011 / C-02; `./gradlew apiCheck` detects public-surface drift).

Docs entry: [docs/INDEX.md](docs/INDEX.md) (single navigation, authority map, value lookup). History and evidence: [records/INDEX.md](records/INDEX.md) (frozen, historical links exempt).

## Testing

```cmd
:: Full test suite (six modules)
gradlew.bat cleanTest :core:test :str-agent:test :data:test :engine-duckdb:test :host:test :bench:test --no-daemon
gradlew.bat :bench:benchmark

:: Coverage gate (JaCoCo requires explicit -Pcoverage)
gradlew.bat test jacocoTestReport -Pcoverage
python scripts/coverage-gate.py

:: Static, docs, generated artifacts, public-API compatibility
python scripts/lint.py
python scripts/check-docs.py
python scripts/gen-report-libs.py --check
python scripts/make-pptx-template.py --check
gradlew.bat apiCheck

:: Secrets, full-history scan
python scripts/secret-scan.py --self-test
python scripts/secret-scan.py
```

| Item | Description |
|---|---|
| Passing criterion | Gradle failure = 1; `lint.py` / `check-docs.py` / `coverage-gate.py` failure = 1; external benches without data exit 0 with an explicit SKIP (scorecards carry no pass count and must not be read as passing) |
| CI (internal Git service) | `.internal Git service/workflows/smoke.yml`: smoke probe + build-gate, on push/PR/manual |
| CI (GitHub) | `.github/workflows/ci.yml` + `heavy-gates.yml`; the badge points at ci.yml |
| Not covered | Real-model report quality (opt-in `STRAGENT_REAL_LLM_KEY=... ./gradlew :host:realLlmTest --rerun`), mutation testing of the verifier (`python scripts/mutation-verify.py`, required after changing `core/verify`), external benches, Docker image, macOS |

Three red lines: hand-editing generated files (`ReportLibData.kt` etc.) turns `--check` red; changing the public surface without `apiDump` turns `apiCheck` red; committing keys/tokens turns `secret-scan.py` red.

## Contributing

- Branch/commit format: `feat|fix|test|docs|bench: one line (T-xxx)` with what / why / how verified.
- Use `git add <explicit path>`; `git add -A` is forbidden; check `git status` before committing.
- PRs are accepted: attach the relevant test and gate output; new gates need negative-control evidence (deliberately injected FAIL).
- Questions and defects: repo Issues (internal Git service channel in root `SECURITY.md`; sensitive disclosures prefix the title with `[security]` and leave details empty).
- Conduct and security: `CODE_OF_CONDUCT.md` on the GitHub checkout (public-only file, plain text here); the security policy is root `SECURITY.md` on both remotes.
- Contribution guide, by remote (plain text, no cross-remote links): internal Git service checkout `docs/CONTRIBUTING.md`; GitHub checkout `CONTRIBUTING.md`.
- Onboarding order: [docs/INDEX.md](docs/INDEX.md) → [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) → value lookup ([docs/INDEX.md](docs/INDEX.md) §6) → tasks ([records/D7-tasks.md](records/D7-tasks.md)) → operations ([docs/OPERATIONS.md](docs/OPERATIONS.md)).
- Release-related rules: public-surface changes require `apiDump`; generated files require `--write`; golden fixtures must stay LF; do not bump dependency versions; pushing requires explicit authorization.

## License

**Apache License 2.0** (unified on both remotes by the 2026-12-03 decision, including the patent grant): use, modify and distribute under the license terms (keep copyright and license notices, state changes).

- Both repository roots contain the full Apache-2.0 text (the internal Git service-side replacement was completed on 2026-12-07 and the proprietary `LICENSE.txt` was removed; see `records/D4-progress-log.md` P-288).
- Third-party runtime dependencies keep their own licenses (kotlinx-* Apache-2.0, DuckDB JDBC MIT, PDFBox Apache-2.0, Batik Apache-2.0; see [docs/DECISIONS.md](docs/DECISIONS.md) AD-004/AD-040/AD-042/AD-043); test dataset sources and licensing are listed in `FIXTURES.md` on the GitHub checkout (public-only file, plain text here).