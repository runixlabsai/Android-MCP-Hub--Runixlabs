# Android-MCP-Hub--Runixlabs

> **GitHub About (One-Line Description):**  
> Local-first Android MCP gateway with plugin registry, DAG routing, Zero-Trust policies, OAuth 2.1 + PKCE, stdio HTTP bridge generator, and AI Governance powered by Firebase AI Logic.

---

## Overview

**Android-MCP-Hub--Runixlabs** (`com.aistudio.mcphub.vqrtzk`) turns an Android device into a full-featured **Model Context Protocol (MCP)** master hub, routing gateway, and observability console. It connects remote MCP servers (Streamable HTTP, SSE, WebSocket), REST/OpenAPI adapters, Android Share Intents, deep links, and desktop/Termux `stdio` servers (via an auto-generated Python HTTP bridge kit) behind a unified Zero-Trust security boundary.

Built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, **DataStore**, **OkHttp**, and **Firebase AI Logic** (protected by **Firebase App Check**), the hub keeps configuration, credentials, connection memory, and traffic logs strictly local on-device while offering optional AI-assisted diagnostics, closed-loop self-healing, and natural-language route/policy builders.

---

## Key Capabilities

### 1. Universal Plugin Registry & Protocol Gateway
- **Live Loopback MCP Server (`127.0.0.1:<port>/mcp`)**: JSON-RPC 2.0 endpoint with Bearer token auth, per-plugin SHA-256 hashed API keys, HMAC-SHA256 request signing, replay protection (`X-Hub-Nonce` + `X-Hub-Timestamp`), and sliding-window rate limits.
- **Multi-Transport Enrollment**: Streamable HTTP, SSE, WebSocket, and Android Intent (`mcphub://`, `ACTION_SEND`) integrations with remote manifest discovery, OpenAPI spec import, QR pairing, and LAN service discovery.
- **Smart `stdio` Importer & Bridge Kit**: Detects desktop/Termux `command`/`args`/`env` `mcpServers` entries (since Android cannot spawn arbitrary desktop subprocesses) and generates ready-to-run **Python Streamable HTTP + Bearer Auth bridge scripts** with SHA-256 payload digests.
- **Built-in Core Plugins**: `Local Hub Core` (`device_status`, `echo`, `transform_json`, `http_relay`, `list_plugins`), `Shared Context KV` blackboard, and `Android Intent Gateway`.

### 2. Cross-System DAG Routing Engine
- Chain multi-step workflows across plugins with variable interpolation (`{{prev.result}}`, `{{input.text}}`), conditional branches, retries, parallel execution groups, and **Saga compensating rollbacks**.
- Trigger routes manually, on Android Share Intents, deep links (`mcphub://route?id=...`), scheduled triggers, or internal **Event Pub/Sub** topics (`KV_UPDATED`, `PLUGIN_DEGRADED`, `ANOMALY_SPIKE`, `DLQ_ADDED`, `RECALIBRATED`).

### 3. AI Governance & Studio Hub *(Firebase AI Logic + App Check)*
- **Govern**: Live diagnostic scan of active and archived connections, circuit breakers, EWMA Z-score latency anomalies, schema drift, SLOs, and HTTP/2 pool diagnostics with structured recalibration proposals.
- **Closed-Loop Self-Healing**: Tracks post-recalibration outcomes (`IMPROVED`, `NEUTRAL`, `REGRESSED`, `ROLLED_BACK`) and remembers `provenFixesCsv` per plugin.
- **Permanent Connection Memory**: Retains historical telemetry for both active and previously removed integrations so diagnostics account for recurring regressions.
- **Studio**: Natural-language **AI Route Architect** (compiles plain English into DAG routing rules) and **AI Policy Compiler** (compiles intent into enforceable Zero-Trust policy rules).
- **Chat**: Interactive troubleshooting advisor grounded in live hub telemetry snapshots.
- **Ops**: One-tap config snapshots/rollback, pub/sub triggers, runtime shields, ECDSA P-256 hardware mTLS identity, and EWMA anomaly logs.
- Uses `gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`, strict `Schema.obj(...)` structured output, streaming chat, and zero hardcoded/mock AI fallbacks.

### 4. Zero-Trust Security & Resilience
- **Declarative Policy Engine**: `DENY_TOOL`, `HOST_ALLOWLIST`, `TIME_WINDOW`, `CAPABILITY_LEASE`, and **`REQUIRE_APPROVAL`** (60-second Human-in-the-Loop approval dialog before execution).
- **OAuth 2.1 + PKCE (`S256`)**: Launches the system browser and exchanges authorization codes on `mcphub://oauth/callback` with constant-time CSRF state validation—no embedded WebViews.
- **Defense-in-Depth Shields**: JSON-bomb depth/size guard, local JSON Schema gate, SSRF private-IP/cloud-metadata blocker, and output DLP scanner.
- **Adaptive Fault Tolerance**: 3-state circuit breakers (`CLOSED → OPEN → HALF_OPEN` with jittered backoff), hedged speculative failover, backpressure shedding, and dead-letter queue (DLQ) replay.
- **Hardening & Backup Hygiene**: Biometric confirmation for sensitive actions and Panic Quarantine, hardware Android Keystore ECDSA P-256 client identity, HTTPS-only `network_security_config.xml` (loopback-only cleartext), and explicit exclusion of databases, SharedPreferences, and DataStore from Android Auto Backup.

### 5. Observability, Portability & Android Integration
- **Traffic Inspector**: Live frame viewer, W3C trace waterfalls, full-database search, request replay, and recursive **JSON Diff Viewer** for canary/shadow comparisons.
- **Performance Lab**: TTL LRU cache with single-flight deduplication, chaos injection, SLO evaluation, canary weights, and benchmark runner.
- **Portability**: Plaintext-secret-stripped config export, OpenTelemetry OTLP/JSON trace export, AES-256-GCM encrypted backup/restore, and **HMAC-SHA256 signed workspace bundles**.
- **Android System Polish**: Adaptive light/dark Material 3 UI with `Space Grotesk` / `Inter` / `JetBrains Mono`, Android 13+ Material You monochrome icon, Quick Start Checklist, Quick Settings tile, Home Screen status widget, optional `dataSync` foreground gateway with smooth `POST_NOTIFICATIONS` permission handling, and App Shortcuts (`AI Analyze`, `Quick Route`, `Panic Stop`).

---

## Project Architecture

```text
app/src/main/java/com/example/
├── ai/             # Firebase AI Logic engine, App Check init, telemetry context builder
├── data/
│   ├── local/      # Room database (v6, explicit MIGRATION_5_6), DAOs, entities, seeder
│   ├── model/      # Domain models, manifest parser, RouteStep DAG/Saga serialization
│   ├── preferences/# DataStore preferences
│   └── repository/ # Central HubRepository orchestrating server, routes, AI, & policies
├── performance/    # Cache, EWMA anomaly detector, chaos/SLO/canary, JSON/SSRF/DLP gates
├── protocol/       # LocalMcpServer, McpProtocolClient, config portability, JsonDiffUtil
├── security/       # PolicyEngine, RateLimiterAndGuard, OAuthPkceManager, Crypto/Tokens
├── system/         # Quick Settings tile, Home Screen widget, Foreground Gateway service
└── ui/             # HubViewModel, adaptive McpHubApp shell, Material 3 screens & theme
```

- **Application ID:** `com.aistudio.mcphub.vqrtzk` *(registered for Play Console; do not modify)*
- **Internal Namespace:** `com.example` *(preserved for R class and package layout)*
- **Current Version:** `2.0` (`versionCode = 2`)
- **Min / Compile / Target SDK:** `24` / `37` / `37`

---

## Build & Verification

```bash
# Debug build
./gradlew :app:assembleDebug

# Unit tests, Robolectric Compose UI tests, & release security verification tests
./gradlew :app:testDebugUnitTest

# Release R8 shrinking & obfuscation verification
./gradlew :app:minifyReleaseWithR8
```

Test suites live under `app/src/test/java/com/example/`:
- `HubCoreLogicTest.kt` — `PolicyEngine`, `RateLimiterAndGuard`, `JsonSecurityAndSchemaGate`, `HubConfigPortability` (`stdio` detection, bridge script, signed bundles), `JsonDiffUtil`, `OAuthPkceManager`, and `RouteStep` Saga roundtrips.
- `HubModalUiTest.kt` — Robolectric Compose UI tests for AI Governance loading/error states, AI Studio route/policy draft saves, and the Dashboard Quick Start Checklist.
- `HubReleaseVerificationTest.kt` — Automated checks for `app_name` / version metadata, `network_security_config.xml` HTTPS enforcement, backup exclusion rules, and Room `MIGRATION_5_6`.

---

## Security & Compliance Docs
- [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) — Local-first storage, optional Firebase AI Logic disclosure, transport security, and permissions.
- [`RELEASE_NOTES.md`](RELEASE_NOTES.md) — v2.0 changelog, Play Console Data Safety summary, `dataSync` foreground service declaration, and physical-device QA checklist.

---

*Built by **Runixlabs**.*
