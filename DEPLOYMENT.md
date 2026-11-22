# Production Deployment & Storage Safeguards Guide

This document describes production deployment procedures, mandatory environment configurations, and Cloudflare R2 object storage safeguards for the AI Support Ticket Management Platform.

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

Configure the following environment variables in production (e.g. AWS ECS, Kubernetes Secrets, or production `.env`):

| Environment Variable | Description | Production Requirement |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile | Must include `prod` (e.g. `prod` or `docker,prod`) |
| `DB_PASSWORD` | PostgreSQL database user password | Strong, secure password |
| `JWT_SECRET` | Base64-encoded 256-bit HMAC secret | Minimum 32 random bytes, base64 encoded |
| `APP_FRONTEND_URL` | Production frontend application URL | Must be absolute HTTPS (e.g. `https://support.example.com`) |
| `APP_CORS_ALLOWED_ORIGINS` | Permitted browser origins | Explicit HTTPS origins; no wildcards, no localhost |
| `APP_EMAIL_PROVIDER` | Email provider selection | `gmail` (or enterprise SMTP provider); `console` rejected |
| `APP_ATTACHMENTS_STORAGE_PROVIDER` | Attachment storage provider | `r2` for cloud object storage, or `local` |
| `APP_ATTACHMENTS_R2_ENDPOINT` | Cloudflare R2 S3 API endpoint URL | `https://<account-id>.r2.cloudflarestorage.com` |
| `APP_ATTACHMENTS_R2_BUCKET` | Dedicated Cloudflare R2 bucket name | Exclusively dedicated bucket name |
| `APP_ATTACHMENTS_R2_ACCESS_KEY` | Cloudflare R2 API token access key | Bucket-scoped access key |
| `APP_ATTACHMENTS_R2_SECRET_KEY` | Cloudflare R2 API token secret key | Bucket-scoped secret key |
| `APP_ATTACHMENTS_R2_REGION` | S3 region identifier for R2 | `auto` |
| `APP_ATTACHMENTS_R2_RECONCILIATION_ENABLED` | Background orphan cleanup toggle | **`false` by default**; see activation protocol below |
| `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED` | Operator dedicated bucket acknowledgement | **`false` by default**; see activation protocol below |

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
