# <Platform/Device> — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary
3–8 lines: what control surface exists, auth model, biggest strengths, biggest gaps.

## Tweak matrix

Columns (one row per tweak id from docs/research/TWEAKS.md, all 50 rows for TV files, 25 for audio files):

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|

- Reach: `yes` / `partial` / `no`
- Auth: `none` / `pairing-token` / `psk` / `pin` / `dev-mode` / `adb` / `cloud-oauth`
- Read-back: `read+write` / `write-only` / `read-only` / `n/a`
- Fallback: `keyseq:<keys>` / `deeplink:<uri>` / `unsupported`
- Sources: bracketed refs `[1][3]` pointing at the Sources list
- Status: left `UNVERIFIED` here; set by the 0C verification pass to `VERIFIED` / `LIKELY` / `DISPUTED`

## Protocol notes
Transport, ports, discovery, pairing flow step by step, message framing, keepalive,
error codes, rate limits, known firmware breakage, reference implementations.

## Sources
[1] Title — URL (what it confirms)
