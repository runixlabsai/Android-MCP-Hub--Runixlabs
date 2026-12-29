# Android-MCP-Hub--Runixlabs — Privacy Policy

**Effective Date:** December 29, 2026  
**Application ID:** `com.aistudio.mcphub.vqrtzk`  
**Version:** 2.0 (versionCode 2)

## 1. Local-First Data Storage
Android-MCP-Hub--Runixlabs stores enrolled plugin metadata, routing rules, Zero-Trust policy rules, Shared Context KV entries, traffic inspection logs, and connection health memory **locally on your device** in a private Room database and DataStore preferences.

- Databases, shared preferences, and DataStore files are explicitly **excluded from Android cloud Auto Backup and device-to-device transfer**.
- API keys issued by the hub are stored as SHA-256 hashes; sensitive secrets are encrypted using Android Keystore-backed cryptography.

## 2. Optional AI Governance (Firebase AI Logic)
Cloud AI features (AI Hub Analysis, Autonomous Anomaly Watchdog, Governance Advisor Chat, AI Route Architect, and AI Policy Compiler) are powered by **Firebase AI Logic** protected by **Firebase App Check**.

- Data is sent to the AI service **only** when you invoke an AI feature or explicitly enable the Autonomous Anomaly Watchdog.
- Prompts contain hub configuration context (plugin names, transport types, latency/error summaries, circuit breaker states, and proven-fix outcomes). Plaintext API keys and HMAC secrets are never included.

## 3. Network Security & User-Configured Endpoints
- All external HTTP requests enforce **HTTPS** via `network_security_config.xml`. Cleartext HTTP is permitted strictly for local loopback addresses (`localhost`, `127.0.0.1`, `10.0.2.2`, `10.0.3.2`).
- Outbound requests via `http_relay`, remote manifest discovery, OAuth 2.1 + PKCE sign-in, and Mesh Federation connect solely to endpoints you explicitly configure and approve.
- SSRF shields block cloud metadata endpoints and link-local addresses by default.

## 4. Permissions & Foreground Service Disclosure
- **`INTERNET` / `ACCESS_NETWORK_STATE`**: Required to reach user-configured MCP endpoints, run the local loopback `/mcp` server, and connect to optional AI features.
- **`USE_BIOMETRIC`**: Optional identity confirmation before rotating keys, approving plugins, or triggering Panic Quarantine.
- **`POST_NOTIFICATIONS` / `FOREGROUND_SERVICE` (`dataSync`)**: Used solely when you enable the Always-On Local Gateway so the loopback MCP endpoint remains active and displays a persistent status notification.

## 5. Data Export & Deletion
You control all data locally. You can delete individual plugins, connection memories, snapshots, or logs at any time, export AES-256-GCM encrypted or HMAC-signed workspace bundles, or remove all data by clearing app storage or uninstalling Android-MCP-Hub--Runixlabs.
