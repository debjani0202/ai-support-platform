# Production Deployment & Storage Safeguards Guide

This document describes production deployment topology, mandatory environment configurations, operational limitations, and Cloudflare R2 object storage safeguards for the AI Support Ticket Management Platform.

---

## 0. Current Live Deployment Topology & Operational Status

- **Frontend (Cloudflare Pages):** [https://ai-support-platform-frontend.pages.dev](https://ai-support-platform-frontend.pages.dev)
- **API Communication & Reverse Proxy (Cloudflare Pages Functions):** Browser clients send same-origin `/api/*` requests (`VITE_API_BASE_URL` blank in `frontend/.env.production`). [`frontend/functions/api/[[catchall]].ts`](frontend/functions/api/%5B%5Bcatchall%5D%5D.ts) strips untrusted forwarding headers, validates `CF-Connecting-IP`, injects `X-Proxy-Secret`, `X-Real-Client-IP`, `X-Forwarded-For`, `X-Forwarded-Host`, and `X-Forwarded-Proto`, and forwards requests to the Render backend.
- **Backend (Render Free — Docker):** Multi-stage Docker image (`eclipse-temurin:25-jre`) running Spring Boot `4.1.1` with `SPRING_PROFILES_ACTIVE=prod`. `ProxyAuthenticationFilter` rejects unproxied API requests lacking the shared `X-Proxy-Secret` header (exempting `OPTIONS` preflight, `/api/health`, and `/actuator/health`).
  - **Cold-Start Limitation:** Render Free spins down inactive web services after idle periods; the first request after an idle window incurs container cold-start latency.
- **Database (Neon PostgreSQL 17):** Runtime traffic uses a dedicated least-privilege PostgreSQL role (`ai_support_app`; `postgres` superuser is rejected by `ProductionSecurityValidator`). Flyway is fail-closed disabled in `prod` (`spring.flyway.enabled=false`); schema migrations run out-of-band via `FlywayMigrationRunner` against Neon's direct compute endpoint.
- **Email Delivery (Resend HTTPS):** Configured with `APP_EMAIL_PROVIDER=resend` (`ResendEmailService` over HTTPS port 443, as Render Free blocks outbound SMTP ports). Live end-to-end recipient email delivery verification is **pending** (requires configuring a verified sender domain in `RESEND_FROM_ADDRESS`).
- **Attachment Storage (Ephemeral Render Disk vs. Ready R2):** Although `application-prod.properties` defaults `app.attachments.storage-provider` to `r2`, the active Render deployment currently runs with `APP_ATTACHMENTS_STORAGE_PROVIDER=local`. **Render's local container filesystem is ephemeral and does not guarantee persistence across restarts, sleeps, or redeployments** (database metadata in Neon persists, but local files can be lost). Cloudflare R2 (`R2AttachmentStorageService` and `R2OrphanReconciliationService`) is implemented and unit-tested, but **not yet activated** in production.
- **AI Classification (`APP_AI_PROVIDER=none`):** Production defaults to `none`, running deterministic rule-based category and priority matching only. Local Ollama (`qwen3:4b`) is supported in local `dev`/`docker` setups, while production cloud LLM inference is **currently unavailable / pending**.

---

## 1. Cloudflare R2 Dedicated Bucket Requirement

### Mandatory Security Rule
**A dedicated, isolated Cloudflare R2 bucket exclusively provisioned for this application and environment is STRICTLY MANDATORY.**

> [!CAUTION]
> **NEVER SHARE AN R2 BUCKET WITH ANOTHER APPLICATION, STAGING ENVIRONMENT, OR TENANT.**
> The background orphan reconciliation process permanently deletes unreferenced objects matching standard UUID storage keys (`<UUID>.<ext>`) older than the grace period. Pointing this application at a shared bucket will cause **unrecoverable data loss** of foreign files.

### R2 Token Least-Privilege Permissions
When creating an API token in the Cloudflare Dashboard:
1. **Scope:** Restrict the API token permissions strictly to the dedicated bucket (`Object Read & Write` on `<dedicated-bucket-name>` only).
2. **Account Restrictions:** Do not grant account-wide administrator or multi-bucket access to application credentials.
3. **TTL / Rotation:** Follow standard operational token rotation schedules.

---

## 2. Required Production Environment Variables

Configure the following environment variables for production deployment across **Render (Backend)**, **Cloudflare Pages (Frontend & Proxy)**, and **Out-of-Band Neon Migration / Bootstrap**:

### Render Backend Environment Variables

| Environment Variable | Description | Production Requirement |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile | Must include `prod` (e.g. `prod`) |
| `SPRING_DATASOURCE_URL` | Neon PostgreSQL runtime JDBC URL | Full `jdbc:postgresql://...` URL with TLS (`?sslmode=verify-full`); defaults to `DB_HOST`/`DB_PORT`/`DB_NAME` if unset |
| `DB_USER` | Least-privilege runtime PostgreSQL user | Dedicated runtime role (e.g. `ai_support_app`; superuser `postgres` rejected by `ProductionSecurityValidator`) |
| `DB_PASSWORD` | Runtime PostgreSQL user password | Strong, secure password |
| `JWT_SECRET` | Base64-encoded 256-bit HMAC secret | Minimum 32 random bytes, base64 encoded |
| `APP_PROXY_SECRET` | Reverse-proxy shared secret | Mandatory high-entropy secret matching Cloudflare Pages `PROXY_SECRET` |
| `APP_AUTH_COOKIE_SECURE` | Refresh cookie `Secure` flag | Defaults to `true` in `prod` (required by `ProductionSecurityValidator`; cookies use `HttpOnly`, `SameSite=Lax`, `Path=/api/auth`) |
| `APP_FRONTEND_URL` | Production frontend application URL | Must be absolute HTTPS (e.g. `https://ai-support-platform-frontend.pages.dev`) |
| `APP_CORS_ALLOWED_ORIGINS` | Permitted browser origins | Explicit HTTPS origins (e.g. `https://ai-support-platform-frontend.pages.dev`); no wildcards, no localhost |
| `APP_EMAIL_PROVIDER` | Email provider selection | Defaults to `resend` in `prod` (`gmail`/`smtp` also supported; `console` rejected) |
| `RESEND_API_KEY` | Resend HTTPS API key | Required when `APP_EMAIL_PROVIDER=resend` |
| `RESEND_FROM_ADDRESS` | Verified Resend sender identity | Required for `resend` (`ProductionSecurityValidator` rejects blank); live delivery requires a verified domain address rather than `onboarding@resend.dev` |
| `MANAGEMENT_HEALTH_MAIL_ENABLED` | Actuator mail health indicator toggle | Defaults to `false` in `prod` (outbound SMTP ports are blocked on Render Free); set Render Health Check Path to `/api/health` |
| `APP_AI_PROVIDER` | Production AI classifier mode | Defaults to `none` in `prod` (deterministic rule-based classification only; cloud LLM inference pending) |
| `APP_ATTACHMENTS_STORAGE_PROVIDER` | Attachment storage provider | Defaults to `r2` in `application-prod.properties`; currently set to `local` on Render (ephemeral storage) until R2 credentials are activated |
| `APP_ATTACHMENTS_R2_ENDPOINT` | Cloudflare R2 S3 API endpoint URL | `https://<account-id>.r2.cloudflarestorage.com` |
| `APP_ATTACHMENTS_R2_BUCKET` | Dedicated Cloudflare R2 bucket name | Exclusively dedicated bucket name |
| `APP_ATTACHMENTS_R2_ACCESS_KEY` | Cloudflare R2 API token access key | Bucket-scoped access key |
| `APP_ATTACHMENTS_R2_SECRET_KEY` | Cloudflare R2 API token secret key | Bucket-scoped secret key |
| `APP_ATTACHMENTS_R2_REGION` | S3 region identifier for R2 | `auto` |
| `APP_ATTACHMENTS_R2_RECONCILIATION_ENABLED` | Background orphan cleanup toggle | **`false` by default**; see activation protocol below |
| `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED` | Operator dedicated bucket acknowledgement | **`false` by default**; see activation protocol below |

### Cloudflare Pages Frontend & Functions Proxy Variables

| Environment Variable | Where Configured | Production Requirement |
| :--- | :--- | :--- |
| `VITE_API_BASE_URL` | Pages Build Environment | Leave **empty** (`""`) so requests route relative to `/api` via the same-origin Pages Functions proxy |
| `BACKEND_URL` | Pages Functions Runtime Binding | Root Render backend HTTPS origin (e.g. `https://your-service.onrender.com`, without trailing `/api`) |
| `PROXY_SECRET` | Pages Functions Runtime Binding | Must match `APP_PROXY_SECRET` configured on Render |

### Out-of-Band Neon Migration & One-Time Admin Bootstrap Variables

| Environment Variable | Context | Requirement |
| :--- | :--- | :--- |
| `FLYWAY_URL` | Local/CI `flywayMigrate` CLI | Neon **direct compute** JDBC URL (`?sslmode=verify-full`); pooled (`-pooler.` / port `6543`) endpoints are rejected |
| `FLYWAY_USER` | Local/CI `flywayMigrate` CLI | Schema migration owner role (e.g. `ai_support_db_owner`, matching `scripts/01`–`04`) |
| `FLYWAY_PASSWORD` | Local/CI `flywayMigrate` CLI | Migration role password |
| `APP_ADMIN_PROVISION` | One-time Admin bootstrap run | Set `true` only during initial bootstrap with `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and optional `ADMIN_NAME`; remove afterwards |

---

## 3. R2 Orphan Reconciliation Safeguards & Activation Protocol

### Default State in Production
In `application-prod.properties`, orphan reconciliation is **disabled by default**:
```properties
app.attachments.r2.reconciliation.enabled=false
app.attachments.r2.dedicated-bucket-verified=false
```

### Dedicated-Bucket Activation Safeguard
To eliminate accidental activation on shared or unverified storage, the application's `ProductionSecurityValidator` enforces an explicit startup gate:
- If `app.attachments.r2.reconciliation.enabled=true`, the operator **must explicitly set** `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=true`.
- If reconciliation is enabled while `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=false`, the application **fails to start** with an `IllegalStateException`.
- When reconciliation is disabled (`enabled=false`), normal R2 upload, download, and storage operations function without requiring the verification acknowledgement flag.

> [!IMPORTANT]
> **Operator Acknowledgement vs. Automated Verification**
> Setting `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=true` is an **explicit manual operator assertion**, not an automated bucket ownership proof. Before setting this variable to `true`, the operator must manually verify in the Cloudflare Dashboard that:
> 1. The bucket named in `APP_ATTACHMENTS_R2_BUCKET` was created solely for this application.
> 2. No other applications, developers, or staging environments share this bucket.
> 3. The bucket has no pre-existing legacy files matching the UUID filename pattern.

---

## 4. Reconciliation Behavior & Safety Invariants

When enabled, `R2OrphanReconciliationService` executes on a daily cron schedule (`0 0 3 * * *`, 03:00 AM in the JVM's configured default timezone). Operators must configure the JVM timezone explicitly if a fixed timezone is required.

1. **24-Hour Grace Period:**
   - Any object modified within the last 24 hours (`grace-period-hours: 24`) is strictly ignored and skipped.
   - This prevents race conditions where an upload has succeeded to R2 but the corresponding PostgreSQL database transaction has not yet committed.
2. **Null Timestamp Protection:**
   - Objects with missing or unparseable last-modified timestamps are safely skipped.
3. **Database Fail-Closed Safety Invariant:**
   - An R2 object is **NEVER deleted unless PostgreSQL affirmatively confirms** that no `TicketAttachment` metadata record exists.
   - If PostgreSQL times out, drops connection, or throws any error during metadata lookup, the object is **preserved in storage**.
4. **Listing Error Fail-Safe:**
   - If Cloudflare R2 returns a 5xx error or connection failure during bucket listing, the reconciliation cycle aborts immediately without deleting objects.
5. **Pagination Traversal:**
   - The service utilizes `continuationToken` to traverse multi-page bucket listings (up to 1,000 keys per page).

---

## 5. Multi-Replica Deployment Constraints

The built-in overlap protection in `R2OrphanReconciliationService` relies on a single-JVM `AtomicBoolean`:
```java
private final AtomicBoolean isReconciling = new AtomicBoolean(false);
```

### Horizontal Scaling Warning
In a horizontally scaled deployment with multiple replicas (e.g. 2+ Docker containers, Kubernetes pods, or AWS ECS tasks):
- Every replica running `SPRING_PROFILES_ACTIVE=prod` will schedule and attempt to run reconciliation at 03:00 AM daily in its configured JVM default timezone.
- The in-memory `AtomicBoolean` cannot synchronize across separate JVM processes.

### Operational Requirements for Multi-Replica Environments
Before scaling to multiple application replicas with reconciliation enabled:
1. **Designated Worker Pattern (Recommended):**
   - Keep `APP_ATTACHMENTS_R2_RECONCILIATION_ENABLED=false` on all web-facing API replicas.
   - Run a single, dedicated background worker replica with `APP_ATTACHMENTS_R2_RECONCILIATION_ENABLED=true` and `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=true`.
2. **Distributed Lock (Future Enhancement):**
   - If all replicas share identical configurations, integrate a distributed locking mechanism (e.g., ShedLock using the existing PostgreSQL database or Redis) before enabling reconciliation on all pods.
