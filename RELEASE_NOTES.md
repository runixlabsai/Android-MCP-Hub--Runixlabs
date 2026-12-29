# Android-MCP-Hub--Runixlabs v2.0 — Release Notes & Play Console Checklist

## What's New in v2.0 (versionCode 2)
- **Universal Android-MCP-Hub--Runixlabs Gateway**: Enroll HTTP/Streamable HTTP, SSE, WebSocket, and Android Intent plugins with capability discovery, OpenAPI import, and LAN scanning.
- **Cross-System Routing Engine**: Chain multi-step DAG workflows with conditional branching, retries, parallel execution groups, and Saga compensating rollbacks.
- **AI Governance & Studio Hub**: Powered by Firebase AI Logic with permanent connection memory, closed-loop self-healing with automatic verification/rollback, interactive Advisor chat, natural-language Route Architect, and natural-language Policy Compiler.
- **Zero-Trust Security**: Per-plugin SHA-256 API keys & HMAC replay protection, declarative policies (`DENY_TOOL`, `HOST_ALLOWLIST`, `TIME_WINDOW`, `CAPABILITY_LEASE`, `REQUIRE_APPROVAL` human-in-the-loop gate), OAuth 2.1 + PKCE (`S256`) browser sign-in, biometric locks, Panic Quarantine confirmation, and hardware ECDSA P-256 mTLS identity.
- **Smart `stdio` Importer & Bridge Kit**: Automatically detects desktop/Termux `command`-based `mcpServers` entries and generates ready-to-run Python Streamable HTTP + Bearer Auth bridge scripts.
- **Observability & Portability**: Full-database traffic search, recursive JSON diff viewer for shadow/canary frames, OpenTelemetry OTLP/JSON export, SLO rules, dead-letter queue replay, AES-256-GCM encrypted backups, and HMAC-SHA256 signed workspace bundles.
- **Android Integration**: Adaptive light/dark UI, Quick Start Checklist, Quick Settings tile, Home Screen status widget, incoming Share Sheet routing, and App Shortcuts (`AI Analyze`, `Quick Route`, `Panic Stop`).

## Google Play Console Form Summary
- **Data Safety**:
  - *Data encrypted in transit*: Yes (HTTPS enforced for all external traffic).
  - *Data deletion*: Users can clear logs, memories, plugins, and app storage directly on-device.
  - *Cloud backup*: Local databases and DataStore secrets excluded from Auto Backup.
  - *AI processing*: Optional; triggered by user action or opt-in Watchdog via Firebase AI Logic.
- **Foreground Service Declaration (`dataSync`)**: Optional user-toggled Always-On Local Gateway keeping the local loopback MCP JSON-RPC endpoint reachable by companion apps on the device.
- **Physical Device Verification Checklist**:
  - [ ] Toggle Quick Settings tile and inspect Home Screen widget updates
  - [ ] Share text/JSON from another app into Android-MCP-Hub--Runixlabs via Android Share Sheet
  - [ ] Test `mcphub://oauth/callback` browser return on an OAuth 2.1 + PKCE server
  - [ ] Trigger `AI Analyze`, `Quick Route`, and `Panic Stop` launcher shortcuts
  - [ ] Verify signed release APK/AAB smoke test with R8 shrinking enabled
  - [ ] Capture light & dark store screenshots (Dashboard, AI Studio, Traffic Diff, Policies)
