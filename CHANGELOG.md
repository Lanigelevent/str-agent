# Changelog

All notable changes to this project are documented in this file.

The format follows [Keep a Changelog 1.1.0](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html).
The authoritative build version lives in `build.gradle.kts`.

## [1.1.1] - 2026-12-19

### Fixed

- **The release pipeline waits for internal CI before touching the public mirror**: a red internal build could previously leave the public repository already written. The order is now push 内部 Git 服务 → wait 内部 Git 服务 green → stage export → sync GitHub → wait GitHub green, with a self-test pinning the order.
- **Release gates no longer trust Gradle's up-to-date state**: the heavy gate runs `cleanTest test` and parses the JUnit XML, failing on zero results or any failure.
- **Local releases run the coverage gate**: `jacocoTestReport -Pcoverage` plus `coverage-gate.py`, with an explicit SKIP only when the JaCoCo agent is absent from the Gradle cache.

## [1.2.0] - 2026-12-19

### Changed

- **Review checks split for maintainability**: `ReviewChecks` is now a thin facade over `ReviewChecksContent` and `ReviewCheckSupport`; finding ids/severities/order are unchanged and the object-level detekt suppression is gone.
- **Review JSON output split and contract-tested**: `outcomeToJson` is composed from typed helpers, with a test pinning the top-level key set and seven-section shape.

### Fixed

- Plain-text review with a Markdown heading no longer crashes on a missing regex group.
- `STRAGENT_REVIEW_ROOT` can constrain local review reads (`allowAnyPath=true` opts out); real-path and directory checks are enforced; link review is capped at 10 links and 5 MB per page.
- Report body caps at 100 findings with a total note; PDF 500 pages, XLSX 200k cells/50k rows, DOCX 50k rows per table, each with a warning.

## [1.3.0] - 2026-12-20

### Added

- PDF review accepts `maxVisionPages` and `visionChartExtraction`; bitmap pages are transcribed then re-read with the series-extraction prompt, and PDF tables carry a confidence/method with a low-confidence finding.
- `FormulaEval` adds `IF` (numeric comparisons), `ROUND`, `ABS` and `COUNTA`.
- DOCX comments carry paragraph anchors from `w:commentRangeStart`.
- Web checks carry a level (`link`/`title`) and search probes carry matched terms and a claim verdict.

## [1.4.0] - 2026-12-20

### Added

- 150-case intent-routing evaluation with accuracy/ambiguous/confusion thresholds.
- Optional `autoRoute` on `stragent_ask_followup` (default off): review/analysis return a suggested tool, low confidence returns a clarification, without a model call.
- Seven-section mobile summary (≤1200 chars) and voice conclusion (≤120 chars) in the review display block.
- `review.document` span and review/routing metrics with counts only (no text or filenames).
- Standards clause `params` (`minCount` / `keywords` / `section`) with validation.
- 30-case synthetic review-quality scorecard; real de-identified materials remain external.

## [1.4.1] - 2026-12-20

### Fixed

- XLSX charts carry their worksheet mapping; the receipt adds per-formula evaluation status.
- DOCX nested tables emit an explicit parsing warning.
- Report section 7 lists claim checks with verdict/hits/matched terms.

## [1.4.2] - 2026-12-20

### Changed

- Review-quality corpus expanded to 39 real public materials, adding federal budget PDF/XLSX, a World Bank appraisal document and city-council minutes.
- Intent evaluation expanded to 270 practical cases; router keywords extended for capability questions and follow-ups.

## [Unreleased]

### Added

- **Gated ChartQAPro vision-evaluation subset**: the external benchmark can exercise the full product chain (vision series extraction → manifest hash verification → CSV → core analysis → zero-fabrication report gate). Missing dataset, stub manifest, or unconfigured backend produces an explicit `SKIP`; tampered hashes or unreachable endpoints fail. The gold hit rate is reported as a reading, not a gate.
- **Report capability declaration**: the plugin manifest now publishes an input schema (industry / report type / depth) with explicit display order, so hosts can render analysis settings instead of an empty panel.
- **MCP Registry listing**: `io.github.Lanigelevent/str-agent@1.1.0` is published, with an MCP Bundle attached to the v1.1.0 GitHub Release.

### Changed

- GitHub Actions now use current major action versions (no Node 20 deprecation warnings).
- Bilingual READMEs are kept in lockstep; the Chinese public README now carries the same runnable user quickstart as the English one.

### Fixed

- **Runner-class baselines for the scheduled heavy gates**: the weekly `heavy-gates` workflow runs on shared GitHub-hosted runners that are 4-10x slower than the machine class the performance baselines were recorded on, so the bench step failed even though no code regressed. Bench profiles (`-Pbench.profile=github-hosted`) now keep per-class concurrency and perf-regression baselines plus a class-specific large-data threshold; the verdict rules are unchanged.
- Restored the missing user quickstart section in the Chinese public README (the table of contents already linked to it).

## [1.1.0] - 2026-10-31

Published as [GitHub Release v1.1.0](https://github.com/Lanigelevent/str-agent/releases/tag/v1.1.0) on 2026-11-30.

### Added

- MCP protocol `2026-07-28` alignment: stateless core plus the Tasks extension, OAuth 2.1 resource server, elicitation and progressive streaming.
- Executable semantic-layer definitions with write-time metric-conflict detection.
- Optional privacy shield: outbound PII masking plus high-entropy secret detection; optional data-plane prompt-injection visibility scanning.
- Dataset as-of annotation in provenance manifests and exported report metadata sections.

### Removed

- The 16 legacy bare-name tool aliases were retired after the promised compatibility window; `tools/call` accepts only the published `stragent_` canonical names.

### Fixed

- Unified report-gate coverage across all export paths; failed semantic review is reported in `qualityNotes` instead of being silently treated as audited.

[Unreleased]: https://github.com/Lanigelevent/str-agent/compare/v1.1.0...HEAD
[1.1.0]: https://github.com/Lanigelevent/str-agent/releases/tag/v1.1.0
