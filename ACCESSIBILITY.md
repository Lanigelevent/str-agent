# Accessibility statement

STR AGENT is a headless JVM library and MCP server: it has no graphical interface, no mouse-only
workflow, and no bundled installer. All interaction happens through a terminal (stdio transport)
or an HTTP JSON-RPC endpoint, so keyboard-only operation and screen-reader use are the default
rather than an accommodation.

## Supported environments

- JDK 17+ on Windows, Linux and macOS; the reference host is exercised on Windows in CI.
- UTF-8 console recommended (`chcp 65001` on Windows) — protocol data is UTF-8 regardless of
  the terminal code page.
- JSON-RPC responses are plain UTF-8 text; no color or graphic is required to interpret results.

## Known limitations

- PDF/DOCX rendering in report exports requires CJK fonts on the host (CI installs Noto CJK).
  Text results remain available even when font rendering is unavailable.
- Large dataset previews are truncated by design; the `truncated` flag and row links are returned
  as text so assistive technology can follow them.
- Terminal banners are informational; the same state is available from tool responses.

## Reporting a barrier

If any part of the tool surface is hard to use with assistive technology, open an issue with the
**Bug report** template and include the transport (stdio/HTTP), terminal or client, and the exact
response text. Accessibility regressions are treated as defects, not feature requests.
