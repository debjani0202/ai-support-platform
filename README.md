# AI Support Ticket Management Platform

An enterprise-grade, full-stack customer support and ticket management system built with **Java 25**, **Spring Boot 4.1.1**, **React 18**, and **TypeScript**. Designed with production-oriented architectural patterns, including hybrid rule-based / local Ollama AI ticket categorization with circuit-breaker resilience, dual-token JWT authentication with `HttpOnly` rotating refresh tokens, pluggable local / Cloudflare R2 attachment storage with fail-closed orphan reconciliation, Cloudflare Pages Functions reverse proxying, and in-memory sliding-window rate limiting.

**Live Frontend:** [https://ai-support-platform-frontend.pages.dev](https://ai-support-platform-frontend.pages.dev)

---

## Technology Badges

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot 4.1.1](https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![React 18](https://img.shields.io/badge/React-18.3.1-20232A?style=for-the-badge&logo=react&logoColor=61DAFB)
![TypeScript](https://img.shields.io/badge/TypeScript-5.6.2-3178C6?style=for-the-badge&logo=typescript&logoColor=white)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-316192?style=for-the-badge&logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Multi--Stage-2496ED?style=for-the-badge&logo=docker&logoColor=white)
![Vite](https://img.shields.io/badge/Vite-6.0.3-646CFF?style=for-the-badge&logo=vite&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind_CSS-3.4.17-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)
![Cloudflare Pages](https://img.shields.io/badge/Cloudflare_Pages-Frontend_%26_Proxy-F38020?style=for-the-badge&logo=cloudflare&logoColor=white)
![Ollama](https://img.shields.io/badge/Ollama-qwen3:4b_(Local)-000000?style=for-the-badge&logo=ollama&logoColor=white)
![Storage](https://img.shields.io/badge/Storage-Local_%2F_R2_(Ready)-F38020?style=for-the-badge&logo=cloudflare&logoColor=white)

---

## Executive Summary & Key Capabilities

The **AI Support Ticket Management Platform** provides an end-to-end customer support lifecycle solution for enterprise organizations, strictly enforcing role-based boundaries across three user personas: `CUSTOMER`, `AGENT`, and `ADMIN`.

- **Live Deployment Stack:** Cloudflare Pages (`https://ai-support-platform-frontend.pages.dev`) serving the SPA and same-origin `/api/*` Pages Functions proxy (`frontend/functions/api/[[catchall]].ts`), backed by Render Free (Dockerized Spring Boot) and Neon PostgreSQL 17 with a dedicated least-privilege runtime role.
- **Current Production Boundaries:** Email uses Resend HTTPS (`APP_EMAIL_PROVIDER=resend`) with live delivery verification pending; attachments currently use Render's ephemeral local filesystem (`Cloudflare R2` is implemented but not yet activated); production AI defaults to `APP_AI_PROVIDER=none` (rule-based matching only, while local `Ollama` is supported in development).

```
+-----------------------------------------------------------------------------------------+
|                                    PLATFORM OVERVIEW                                    |
+------------------------------------+----------------------------------------------------+
| Customer Portal                    | Self-service ticket creation, customer-guarded     |
|                                    | ticket editing (OPEN status), file attachments,    |
|                                    | chronological comments, and password recovery.     |
+------------------------------------+----------------------------------------------------+
| Agent Operations Workspace         | Role-scoped ticket queues, forward-only status     |
|                                    | transitions, internal/external communication, and  |
|                                    | attachment downloads.                              |
+------------------------------------+----------------------------------------------------+
| Administrative Governance          | Agent promotion workflows, user lifecycle control, |
|                                    | ticket assignment, and immutable audit logs.       |
+------------------------------------+----------------------------------------------------+
| AI Assistance & Intelligence       | Deterministic rule-based classification in all     |
|                                    | modes; local Ollama LLM fallback in dev/Docker     |
|                                    | (production cloud LLM integration pending).        |
+------------------------------------+----------------------------------------------------+
```

### Key Platform Capabilities
- **Role-Based Access Control (RBAC):** Strict permissions ensuring customers only access their own tickets, agents manage their assigned queues, and administrators govern system-wide resources.
- **Customer Ticket Editing Guard:** Customers can update non-status metadata (title, description, category, priority) only while a ticket remains in `OPEN` status; status progression is restricted to authorized agents and admins.
- **Polling-Based Notification System:** Unread count tracking via 30-second polling (`NotificationBell`) and a paginated notification feed (`NotificationsPage`) for ticket state changes, assignments, and agent responses.
- **Immutable Audit Logging:** System-level audit trail recording all ticket creations, status transitions, and administrative reassignments.
- **Database Evolution:** Schema versioning managed via Flyway (`12.4.0`), executed on startup in `dev`, validated in `docker`, and run strictly out-of-band in `prod` (`spring.flyway.enabled=false`).

---

## Application Screenshots

| [![Main Dashboard](docs/screenshots/01-main-dashboard.png)](docs/screenshots/01-main-dashboard.png) | [![Ticket Management Queue](docs/screenshots/02-ticket-management-queue.png)](docs/screenshots/02-ticket-management-queue.png) |
| :--- | :--- |
| **Main Dashboard**<br>Ticket metrics, status distributions, priority tracking, and agent triage. | **Ticket Management Queue**<br>Role-scoped queue with debounced search, status and priority filtering, and pagination. |
| [![Ticket Details and Audit Trail](docs/screenshots/03-ticket-details-audit-trail.png)](docs/screenshots/03-ticket-details-audit-trail.png) | [![AI Classification Preview](docs/screenshots/04-ai-classification-preview.png)](docs/screenshots/04-ai-classification-preview.png) |
| **Ticket Details and Audit Trail**<br>Comprehensive ticket view with chronological discussion, attachment management, and immutable audit history. | **AI Classification Preview**<br>Pre-submission classification preview displaying suggested category and priority recommendations without creating a ticket. |
| [![Admin and Agent Governance](docs/screenshots/05-admin-agent-governance.png)](docs/screenshots/05-admin-agent-governance.png) | [![Login and Authentication](docs/screenshots/06-login-authentication.png)](docs/screenshots/06-login-authentication.png) |
| **Admin and Agent Governance**<br>Administrative control center for evaluating agent promotion requests and managing user lifecycle roles. | **Login and Authentication**<br>Secure entry point featuring rate-limited credential submission, dual-token JWT auth, and role-based redirects. |

---

## Five Key Engineering Highlights

### 1. Hybrid AI Classification with Custom Circuit Breaker Resilience
- **Deterministic Rule-Based Fast Path:** In-memory pattern matchers (`RuleBasedTicketCategoryClassifier`, `RuleBasedTicketPriorityClassifier`) resolve high-frequency ticket categories and obvious priority signals without external network or GPU overhead.
- **Local LLM Inference vs. Production Mode:** In local `dev`/`docker` environments (`APP_AI_PROVIDER=ollama`), ambiguous tickets fall back to a local Ollama instance (`qwen3:4b`) via `DefaultOllamaClient` (built on standard synchronous `java.net.http.HttpClient`). In production (`APP_AI_PROVIDER=none` by default), Ollama beans are disabled and cloud LLM inference is not yet available, so only deterministic rule-based classification runs.
- **Finite State Circuit Breaker (`AiCircuitBreaker`):** Protects the application thread pool from hanging or unresponsive local Ollama services. Tracks failure rates across `CLOSED`, `OPEN`, and `HALF_OPEN` states; when failures exceed the threshold, the circuit trips open and ticket creation proceeds cleanly in an unclassified state.
- **Passive Health Monitoring & Concurrency Limiting:** `AiHealthService` evaluates observational health snapshots without mutating circuit state, while `OllamaConcurrencyLimiter` bounds concurrent model invocations (`app.ai.ollama.max-concurrent-requests=2`).

### 2. Dual-Token JWT Authentication with Refresh Token Rotation & Reuse Detection
- **Short-Lived Access Tokens:** Stateless HS256-signed JWTs (`15`-minute expiration, `app.jwt.expiration-ms=900000`) carrying user ID, email, and role claims. The frontend stores session state (`ai_support_session`) in `localStorage` and React `AuthContext` state, syncing across tabs via `storage` events.
- **HttpOnly Rotating Refresh Tokens:** Persistent SHA-256-hashed refresh tokens stored in PostgreSQL (`7`-day default expiration via `APP_AUTH_REFRESH_TOKEN_EXPIRATION_DAYS`), delivered via `HttpOnly`, `SameSite=Lax`, `Secure` (`prod`) cookies scoped to `/api/auth` so JavaScript cannot read the refresh token directly.
- **Active Replay & Reuse Detection:** Upon refresh, the existing token is atomically invalidated and rotated (`RefreshTokenService`). Concurrent requests within a 5-second grace window receive `409 TOKEN_ALREADY_ROTATED` (`TokenAlreadyRotatedException`); submission of a rotated token outside the grace window triggers full token-family revocation. Frontend 401 handling in `client.ts` coordinates single-flight request queuing and cross-tab refresh locks (`navigator.locks` with `localStorage` fallback).
- **Brute-Force & Credential Throttling:** Multi-layered IP and account throttling on `/api/auth/login` and `/api/auth/forgot-password`, combined with SHA-256-hashed password reset tokens with strict **10-minute** lifetimes (`TOKEN_VALIDITY_MINUTES = 10` in `PasswordResetService`) and a 60-second resend cooldown.

### 3. Attachment Storage Abstraction (Local & Cloudflare R2) with Safe Orphan Reconciliation
- **Pluggable Storage SPI:** Clean `AttachmentStorageService` abstraction decoupling controllers from storage providers, supporting local filesystem storage (`LocalAttachmentStorageService`) and Cloudflare R2 object storage (`R2AttachmentStorageService` via AWS S3 SDK v2 `2.29.52`). In the current Render deployment, `local` storage is active (ephemeral container disk), while Cloudflare R2 is implemented and unit-tested but not yet activated.
- **Security & MIME Validation:** `AttachmentFileValidator` rejects dangerous extensions, validates filenames/control characters and magic-byte/UTF-8 content, enforces a 10 MB per-file ceiling (up to 20 attachments per ticket), and stores objects under randomized UUID keys (`<UUID>.<ext>`).
- **Fail-Closed Orphan Reconciliation (`R2OrphanReconciliationService`):** Background scheduled task (`0 0 3 * * *`) cleaning unreferenced R2 storage objects. Enforces a **24-hour grace period**, uses a single-JVM `AtomicBoolean` lock, and operates under a **strict fail-closed database invariant**: an object is *never* deleted from storage unless PostgreSQL affirmatively confirms that no `TicketAttachment` metadata record exists.
- **Dedicated-Bucket Startup Gate:** `ProductionSecurityValidator` prevents accidental data loss by refusing to boot with reconciliation enabled unless an operator explicitly asserts `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=true`.

### 4. Reverse-Proxy Trust Boundary & Sliding-Window Rate Limiting
- **Cloudflare Pages Functions Same-Origin Proxy:** In production, `frontend/functions/api/[[catchall]].ts` intercepts same-origin `/api/*` requests, strips untrusted client forwarding headers, injects `X-Proxy-Secret` (`PROXY_SECRET`) plus validated `X-Real-Client-IP` / `X-Forwarded-For` from `CF-Connecting-IP`, and forwards requests to Render.
- **Backend Proxy Verification (`ProxyAuthenticationFilter`):** When `APP_PROXY_SECRET` is configured, Render rejects unproxied requests to protected API paths using constant-time secret comparison (exempting `OPTIONS` preflight, `/api/health`, and `/actuator/health`).
- **Zero-External-Dependency Rate Limiting:** In-memory sliding-window rate limiting (`RateLimitingFilter`, `RateLimitRegistry`, `AtomicGlobalFallbackLimiter`) with `ClientIpResolver` port-stripping and proxy-authenticated IP resolution.

### 5. Automated Testing Architecture
- **Backend Test Suite (JUnit Jupiter `6.0.3` & Spring Boot Test):** Covers Spring Boot slice tests, MockMvc security and proxy-auth validations, Flyway migration tests, JPA specification queries, rate-limiting concurrency, and R2/local storage invariants (with JaCoCo `0.8.14` coverage reporting).
- **Frontend Test Suite (Vitest `2.1.9` & React Testing Library `16.3.3` on `jsdom` `30.1.3`):** Covers React components, `AppShell`, `ThemeContext`, `NotificationBell` polling, Axios 401 refresh interceptors and cross-tab locks, Cloudflare Pages Functions proxy (`apiProxy.test.ts`), customer edit guards, and route boundaries.
- **CI Execution:** Automated via `.github/workflows/ci.yml` against PostgreSQL 17, Java 25, and Node.js `24.15.0`. (No fresh full-suite run counts are claimed in this documentation update; run the commands in [Local Setup & Development](#local-setup--development) to execute locally.)

---

## System Architecture

```mermaid
flowchart TD
    subgraph Edge["Cloudflare Pages (https://ai-support-platform-frontend.pages.dev)"]
        SPA["React 18.3.1 + TypeScript 5.6.2 SPA<br/>AppShell | AuthContext & ThemeContext | Axios | Tailwind CSS"]
        PagesProxy["Cloudflare Pages Functions Proxy<br/>frontend/functions/api/[[catchall]].ts<br/>Same-origin /api/* | X-Proxy-Secret | CF-Connecting-IP"]
    end

    subgraph Gateway["Render Free (Docker Container - Spring Boot 4.1.1 / Java 25)"]
        ProxyAuth["ProxyAuthenticationFilter<br/>Validates X-Proxy-Secret (Exempts /api/health, /actuator/health)"]
        RateLimit["RateLimitingFilter + ClientIpResolver<br/>Sliding-Window Registry + X-Real-Client-IP"]
        SecFilter["Spring Security 7.1.1 Filter Chain<br/>HS256 JWT Bearer + HttpOnly SameSite=Lax Refresh Cookie"]
    end

    subgraph Backend["Application Services"]
        AuthSvc["AuthService, RefreshTokenService & PasswordResetService<br/>Token Rotation, Reuse Detection, 10m Reset Tokens"]
        TicketSvc["TicketService, NotificationService & TicketAuditLogService<br/>Role-Scoped Access Control, 30s Notification Polling"]
        AttachSvc["TicketAttachmentService & AttachmentFileValidator<br/>Magic-Byte & MIME Validation, 10 MB Limit"]
        ReconSvc["R2OrphanReconciliationService<br/>Fail-Closed DB Invariants, 24h Grace Period"]
        SecVal["ProductionSecurityValidator<br/>Startup Gate for prod Profile"]
    end

    subgraph Storage["Attachment Storage Layer (SPI)"]
        LocalStorage["LocalAttachmentStorageService<br/>Render Ephemeral Disk (Currently Active in Prod) / Local Dev"]
        R2Storage["R2AttachmentStorageService<br/>Cloudflare R2 (AWS S3 SDK v2) — Implemented, Not Activated"]
    end

    subgraph AI["AI Classification Engine"]
        Hybrid["Hybrid Classifiers<br/>Rule-Based Fast Path (Active in All Modes)"]
        Circuit["AiCircuitBreaker & OllamaConcurrencyLimiter"]
        OllamaClient["DefaultOllamaClient (java.net.http.HttpClient)<br/>Local Ollama qwen3:4b (Disabled in Prod: APP_AI_PROVIDER=none)"]
    end

    subgraph Persistence["External Persistence & Email"]
        DB[("Neon PostgreSQL 17<br/>Least-Privilege Role (ai_support_app)<br/>Out-of-Band Flyway 12.4.0 Migrations")]
        Resend["Resend HTTPS API (ResendEmailService)<br/>Prod Default (Live Delivery Verification Pending)"]
        ConsoleMail["Console / Gmail SMTP Email<br/>Local Dev / Optional SMTP"]
    end

    SPA -->|"Same-Origin /api/* + Cookies"| PagesProxy
    PagesProxy -->|"HTTPS + X-Proxy-Secret + X-Real-Client-IP"| ProxyAuth
    ProxyAuth --> RateLimit
    RateLimit --> SecFilter
    SecFilter --> Backend

    TicketSvc --> Hybrid
    Hybrid -->|"Rule Miss (Dev/Docker Only)"| Circuit
    Circuit --> OllamaClient

    TicketSvc --> AttachSvc
    AttachSvc --> LocalStorage
    AttachSvc -.->|"Implemented, Not Activated"| R2Storage
    ReconSvc -.->|"Verify Metadata"| DB
    ReconSvc -.->|"Purge Orphan Keys"| R2Storage

    AuthSvc --> DB
    AuthSvc --> Resend
    AuthSvc -.->|"Dev / Optional"| ConsoleMail
    TicketSvc --> DB
```

---

## Technology Stack

| Domain | Technology / Library | Version | Usage |
| :--- | :--- | :--- | :--- |
| **Backend Framework** | Spring Boot | 4.1.1 | Core enterprise application framework |
| **Language Runtime** | Java OpenJDK | 25 | Toolchain & Docker container runtime (`eclipse-temurin:25`) |
| **Build Tooling (Backend)** | Gradle Wrapper | 9.7.1 | Build, test, JaCoCo (`0.8.14`), out-of-band Flyway tasks |
| **Security** | Spring Security | 7.1.1 | RBAC, OAuth2 Resource Server JWT filters, CORS, password encoding |
| **Database & ORM** | PostgreSQL & Hibernate | 17 / 7.4.5.Final | Neon PostgreSQL 17 (`postgresql` JDBC `42.7.13`), JPA specifications |
| **Database Migrations** | Flyway | 12.4.0 | Versioned SQL schema migrations (`V1`–`V12`) |
| **Cloud Object Storage** | AWS S3 Java SDK v2 | 2.29.52 | Cloudflare R2 S3-compatible storage (implemented, inactive in prod) |
| **Email Delivery** | Resend Java SDK & Spring Mail | 4.30.0 | Resend HTTPS API (`prod` default); Gmail SMTP & Console (`dev`) |
| **Local AI Engine** | Ollama (`qwen3:4b`) | Local | Local LLM fallback via `java.net.http.HttpClient` (`none` in `prod`) |
| **Frontend Framework** | React | 18.3.1 | Single-page application UI |
| **Language** | TypeScript | 5.6.2 | Strict static type checking |
| **Build & Tooling (Frontend)** | Vite | 6.0.3 | Build bundling and HMR dev server (Node.js `24.15.0` in CI) |
| **Styling & Components** | Tailwind CSS & Radix UI | 3.4.17 / 1.1.2 & 2.1.2 | Utility-first styling, dark/light theme, dialog & dropdown primitives |
| **Routing & HTTP Client** | React Router DOM & Axios | 6.28.0 / 1.7.9 | SPA routing, auth/role guards, 401 refresh & queue interceptors |
| **Forms & Validation** | React Hook Form & Zod | 7.54.0 / 3.24.0 | Schema validation for auth, ticket, and comment forms |
| **Testing (Backend)** | JUnit Jupiter & Spring Boot Test | 6.0.3 | Integration, MockMvc security, migration, and unit tests |
| **Testing (Frontend)** | Vitest, Testing Library & jsdom | 2.1.9 / 16.3.3 / 30.1.3 | Component, auth refresh, proxy, theme, and route tests |
| **Hosting & Proxy** | Cloudflare Pages, Render & Neon | Free Tiers / Docker | Edge SPA + `/api` proxy, containerized API, serverless Postgres 17 |

---

## Frontend and Backend Capabilities

### Frontend User Interface
- **Application Shell & Routing (`AppShell`, `AppRoutes`):** Sticky `AppNavbar` with role-aware links (`My Tickets`, `Assigned Tickets`, `All Tickets`, `Agent Requests`), mobile navigation drawer, `AppFooter`, and lazy-loaded route boundaries (`PublicRoute`, `ProtectedRoute`, `AdminRoute`).
- **Theme Management (`ThemeProvider`, `ThemeToggle`):** Supports `light`, `dark`, and `system` preferences persisted in `localStorage` (`ai_support_theme_preference`), reacting to OS `prefers-color-scheme` changes and synchronizing Sonner toast themes.
- **Responsive Dashboard & Ticket Queue:** Filter tickets by status (`OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`), priority, category, or debounced full-text search with pagination.
- **Customer Ticket Edit Modal:** Enables customers to edit open tickets in a controlled dialog without leaving the page, automatically disabling editing once an agent transitions ticket status.
- **Attachment Previews & Management:** Upload and download validated attachments (`pdf`, `png`, `jpg`, `jpeg`, `txt`, up to 10 MB) directly from ticket conversations.
- **Polling-Based Notification Center:** `NotificationBell` polls `/api/notifications/unread-count` every 30 seconds and loads recent notifications on open, paired with `NotificationsPage` for filtering (`All` / `Unread Only`) and bulk read actions.
- **Cloudflare Pages Deployment:** Configured with `frontend/public/_redirects` for SPA deep-linking and `frontend/functions/api/[[catchall]].ts` for same-origin `/api/*` reverse proxying.

### Backend Core Engine
- **Stateless REST Architecture:** Decoupled RESTful JSON endpoints with `ProxyAuthenticationFilter` shared-secret verification in production.
- **Admin Provisioning CLI (`AdminProvisioningRunner`):** Command-line runner (`app.admin.provision=true`) for secure initial administrator creation via environment variables.
- **Multi-Environment Configuration:** Dedicated Spring profiles:
  - `dev`: Local development profile with console email logging, Flyway startup migrations (`ai_support_migrator`), local Ollama (`qwen3:4b`), and local filesystem storage.
  - `docker`: Containerized network profile connecting via Docker bridge DNS (`postgres:5432`) with Flyway schema validation (`Flyway::validate`).
  - `prod`: Hardened production profile validated on startup by `ProductionSecurityValidator` with Flyway fail-closed disabled (`spring.flyway.enabled=false`).
- **Health Monitoring:** Backend readiness and liveness exposed at `/api/health` (`HealthController`) and `/actuator/health` (with `MANAGEMENT_HEALTH_MAIL_ENABLED=false` in `prod` because Render Free blocks outbound SMTP).

---

## Testing & Verification

Automated tests are organized across both backend (`src/test/java`) and frontend (`frontend/src/test`) suites and run in CI (`.github/workflows/ci.yml`) on every push and pull request to `main`:
- **Backend (`./gradlew test`):** Uses JUnit Jupiter (`6.0.3`), Spring Boot Test, and PostgreSQL 17 (port `5435` locally / in CI) with JaCoCo (`0.8.14`) reporting. Note: one test in `LocalAttachmentStorageServiceTest` checks symbolic link traversal handling and safely skips on Windows workstations that lack symlink creation privileges.
- **Frontend (`cd frontend && npm run test:run`):** Uses Vitest (`2.1.9`), React Testing Library (`16.3.3`), and `jsdom` (`30.1.3`) on Node.js `24.15.0`.

> **Note:** Full-suite test execution was not run during this documentation synchronization pass; no fresh pass/fail totals are claimed here. Run the commands below to verify in your environment.

---

## Local Setup & Development

### 1. Prerequisites
- **Java 25 OpenJDK** (Gradle Wrapper `9.7.1` included)
- **Node.js 24.15.0** (recommended, matching `.github/workflows/ci.yml` and `jsdom` `30.1.3` compatibility) and **npm**
- **Docker Desktop** (Engine running)
- **PowerShell** (Windows) or **Bash** (Linux/macOS)
- *(Optional)* **Ollama** with `ollama pull qwen3:4b` for local AI classification (if omitted, the hybrid classifier falls back to deterministic rule-based matching).

Verify tool versions:
```powershell
java -version
.\gradlew.bat --version
node -v
npm -v
docker --version
```

### 2. Configure Database & Secrets
Local standalone development (`application.properties`) connects to PostgreSQL 17 on port **`5435`** using database `ai_support_db`, runtime user `DB_APP_USER` (default `ai_support_app`), and Flyway migration user `DB_MIGRATOR_USER` (default `ai_support_migrator` in `application-dev.properties`).

Start a local PostgreSQL 17 container on port `5435`:
```powershell
$env:POSTGRES_PASSWORD = "YourPostgresAdminPassword123!"

docker run -d `
    --name ai-support-postgres `
    -e POSTGRES_DB=ai_support_db `
    -e POSTGRES_USER=postgres `
    -e "POSTGRES_PASSWORD=$env:POSTGRES_PASSWORD" `
    -p 5435:5432 `
    postgres:17
```

Configure required environment variables in your active terminal (matching `application.properties` and `application-dev.properties`):
```powershell
$env:DB_APP_USER = "ai_support_app"
$env:DB_APP_PASSWORD = "YourAppUserPassword123!"
$env:DB_MIGRATOR_USER = "ai_support_migrator"
$env:DB_MIGRATOR_PASSWORD = "YourMigratorUserPassword123!"

# Generate a cryptographically secure 256-bit base64 JWT secret
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```
*(Ensure the `ai_support_app` and `ai_support_migrator` roles exist in your local `ai_support_db` instance with appropriate privileges, or point `DB_APP_USER`/`DB_MIGRATOR_USER` to your local development roles.)*

### 3. Run Backend Application
From the repository root:
```powershell
.\gradlew.bat bootRun
```
The Gradle `bootRun` task automatically activates the `dev` profile (`-Dspring.profiles.active=dev`), initializing local database tables via Flyway migrations and listening on `http://localhost:8080`.
*(Note: If launching the packaged fat JAR directly without Gradle, explicitly supply `--spring.profiles.active=dev`: `java -jar app.jar --spring.profiles.active=dev`)*.

Verify health in a secondary terminal:
```powershell
Invoke-RestMethod http://localhost:8080/api/health
```

### 4. Run Frontend Application
In a separate terminal:
```powershell
cd frontend
npm install
npm run dev
```
The Vite development server will start at `http://localhost:5173` and proxy `/api/*` requests to `http://localhost:8080`. Open your browser to access the UI.

### 5. Run Automated Tests
Execute backend test suite (uses `ai_support_test_db` on port `5435` with `TEST_DB_PASSWORD` and `JWT_SECRET`):
```powershell
.\gradlew.bat test
```
View HTML test report: `build/reports/tests/test/index.html`
View JaCoCo coverage report: `build/reports/jacoco/test/html/index.html`

Execute frontend Vitest suite:
```powershell
cd frontend
npm run test:run
```

### 6. Run with Docker Compose
To run both backend and PostgreSQL containerized:
```powershell
docker compose up -d --build
```
> **Security & Network Isolation Note:** The Compose PostgreSQL service is published exclusively on the host loopback interface at `127.0.0.1:${POSTGRES_PORT:-5435}:5432` to prevent database exposure across external network interfaces. The containerized backend (`docker` profile) connects through internal Docker DNS at `postgres:5432` on the private `ai-support-network` bridge using `DB_APP_USER` (`ai_support_app`) and `DB_APP_PASSWORD`.

---

## API Endpoint Reference

The platform exposes REST endpoints across authentication, ticket lifecycle, comments, attachments, notifications, user/agent management, health, and AI services (auto-discovered from `@RestController` mappings):

<!-- AUTO_ENDPOINTS:START -->
- `DELETE` `/api/tickets/{id}` | `TicketController`
- `DELETE` `/api/tickets/{ticketId}/attachments/{attachmentId}` | `TicketAttachmentController`
- `GET` `/api/agent-requests/me` | `AgentRequestController`
- `GET` `/api/agent-requests` | `AgentRequestController`
- `GET` `/api/ai/health` | `AiController`
- `GET` `/api/auth/verify-reset-token` | `AuthController`
- `GET` `/api/health` | `HealthController`
- `GET` `/api/notifications/unread-count` | `NotificationController`
- `GET` `/api/notifications` | `NotificationController`
- `GET` `/api/tickets/stats` | `TicketController`
- `GET` `/api/tickets/{id}` | `TicketController`
- `GET` `/api/tickets/{ticketId}/attachments/{attachmentId}/download` | `TicketAttachmentController`
- `GET` `/api/tickets/{ticketId}/attachments` | `TicketAttachmentController`
- `GET` `/api/tickets/{ticketId}/audit-logs` | `TicketAuditLogController`
- `GET` `/api/tickets/{ticketId}/comments` | `TicketCommentController`
- `GET` `/api/tickets` | `TicketController`
- `GET` `/api/users/agents` | `UserController`
- `GET` `/api/users/me` | `UserController`
- `GET` `/api/users` | `UserController`
- `PATCH` `/api/agent-requests/{id}/approve` | `AgentRequestController`
- `PATCH` `/api/agent-requests/{id}/reject` | `AgentRequestController`
- `PATCH` `/api/notifications/read-all` | `NotificationController`
- `PATCH` `/api/notifications/{id}/read` | `NotificationController`
- `PATCH` `/api/tickets/{id}/assign` | `TicketController`
- `PATCH` `/api/users/{id}/role` | `UserController`
- `POST` `/api/agent-requests` | `AgentRequestController`
- `POST` `/api/ai/classify` | `AiController`
- `POST` `/api/ai/suggest-priority` | `AiController`
- `POST` `/api/auth/change-password` | `AuthController`
- `POST` `/api/auth/forgot-password` | `AuthController`
- `POST` `/api/auth/login` | `AuthController`
- `POST` `/api/auth/logout` | `AuthController`
- `POST` `/api/auth/refresh-token` | `AuthController`
- `POST` `/api/auth/register` | `AuthController`
- `POST` `/api/auth/reset-password` | `AuthController`
- `POST` `/api/tickets/{ticketId}/attachments` | `TicketAttachmentController`
- `POST` `/api/tickets/{ticketId}/comments` | `TicketCommentController`
- `POST` `/api/tickets` | `TicketController`
- `POST` `/api/users` | `UserController`
- `PUT` `/api/tickets/{id}` | `TicketController`
<!-- AUTO_ENDPOINTS:END -->

---

## Deployment Readiness & Operational Limitations

### Multi-Profile Readiness & Fail-Safe Profile Activation
The application includes environment-specific configuration profiles (`application-dev.properties`, `application-docker.properties`, `application-prod.properties`).
To prevent silent dev fallback and uncoordinated database migrations in production:
- Base configuration enforces `spring.profiles.default=none` and `spring.flyway.enabled=false`.
- Production runtime (`prod`) explicitly sets `spring.flyway.enabled=false`; schema migrations must be executed out-of-band via authorized runner / CLI (`FlywayMigrationRunner`).
- Development (`dev`), test (`test`), and Docker (`docker`) profiles explicitly declare their respective Flyway migration or validation behaviors.

In production (`SPRING_PROFILES_ACTIVE=prod`), `ProductionSecurityValidator` validates mandatory operational safeguards before serving requests:
- `JWT_SECRET` must be at least 32 random bytes (base64 encoded).
- `APP_PROXY_SECRET` must be non-blank to enforce the Cloudflare Pages Functions trust boundary.
- `DB_USER` must be a dedicated least-privilege runtime role (`postgres` is rejected).
- `APP_FRONTEND_URL` and `APP_CORS_ALLOWED_ORIGINS` must use absolute HTTPS schemes (no wildcards or localhost).
- `APP_EMAIL_PROVIDER` must be configured for real delivery (`resend` default in `prod`, or `gmail`/`smtp`); the insecure `console` mock is rejected.
- Cookie security flags (`Secure`, `HttpOnly`, `SameSite=Lax`) are enforced (`app.auth.cookie.secure` must be `true`).

### Explicit Operational Boundaries
- **Render Free Cold-Start Latency:** The production backend runs on Render Free inside a Docker container. Render Free spins down inactive web services after periods of inactivity, so the first request after an idle window incurs container cold-start latency.
- **Ephemeral Local Attachment Storage on Render:** While `application-prod.properties` supports Cloudflare R2 (`r2`) as the default storage provider, the live Render deployment is currently configured to use local filesystem storage (`APP_ATTACHMENTS_STORAGE_PROVIDER=local`). Render's container filesystem is ephemeral and does **not** guarantee file persistence across restarts, sleeps, or redeployments; only attachment metadata persists in Neon PostgreSQL until R2 is activated.
- **Cloudflare R2 Object Storage (Implemented, Not Activated):** The S3 SDK integration (`R2AttachmentStorageService`), client configuration (`R2ClientConfig`), and fail-closed orphan reconciliation (`R2OrphanReconciliationService`) are implemented and unit-tested, but live Cloudflare R2 storage is not yet activated in production. Activation requires operator-provisioned Cloudflare credentials (`APP_ATTACHMENTS_R2_ENDPOINT`, `APP_ATTACHMENTS_R2_BUCKET`, `APP_ATTACHMENTS_R2_ACCESS_KEY`, `APP_ATTACHMENTS_R2_SECRET_KEY`).
- **Multi-Replica Orphan Reconciliation:** The built-in orphan reconciliation service utilizes an in-memory `AtomicBoolean` to prevent overlapping runs within a single JVM. For horizontally scaled deployments (2+ replicas), reconciliation should be enabled on a designated single-worker replica, or configured with an external distributed lock (e.g., ShedLock) to prevent concurrent bucket traversals.
- **Email Delivery Verification Pending:** Production email integration is wired via the Resend HTTPS API (`ResendEmailService`) over port 443 because Render Free blocks outbound SMTP ports. Live end-to-end recipient email delivery verification is pending configuration of a verified sender domain (`RESEND_FROM_ADDRESS`).
- **AI Infrastructure (Local Ollama vs. Production `none`):** Local Ollama (`qwen3:4b`) classification is supported in `dev` and `docker` profiles. In production (`application-prod.properties`), `APP_AI_PROVIDER` defaults to `none` and no cloud LLM adapter or hosted Ollama service is active, so production LLM inference is unavailable and classification relies solely on deterministic rule-based matching (`GET /api/ai/health` returns `503 Service Unavailable`).

For complete production deployment instructions, review [DEPLOYMENT.md](DEPLOYMENT.md).

---

## Project Structure

<!-- AUTO:START -->

<details>
<summary>Click to view Java Source Structure (139 source files)</summary>

- `src/main/java/com/supportai/AiSupportPlatformApplication.java`
- `src/main/java/com/supportai/ai/HybridTicketCategoryClassifier.java`
- `src/main/java/com/supportai/ai/HybridTicketPriorityClassifier.java`
- `src/main/java/com/supportai/ai/OllamaConcurrencyLimiter.java`
- `src/main/java/com/supportai/ai/OllamaTicketCategoryClassifier.java`
- `src/main/java/com/supportai/ai/OllamaTicketPriorityClassifier.java`
- `src/main/java/com/supportai/ai/RuleBasedTicketCategoryClassifier.java`
- `src/main/java/com/supportai/ai/RuleBasedTicketPriorityClassifier.java`
- `src/main/java/com/supportai/ai/TicketCategoryClassifier.java`
- `src/main/java/com/supportai/ai/TicketPriorityClassifier.java`
- `src/main/java/com/supportai/ai/client/DefaultOllamaClient.java`
- `src/main/java/com/supportai/ai/client/OllamaChatMessage.java`
- `src/main/java/com/supportai/ai/client/OllamaChatOptions.java`
- `src/main/java/com/supportai/ai/client/OllamaClient.java`
- `src/main/java/com/supportai/ai/client/OllamaHealthStatus.java`
- `src/main/java/com/supportai/ai/client/OllamaHttpException.java`
- `src/main/java/com/supportai/ai/controller/AiController.java`
- `src/main/java/com/supportai/ai/dto/AiHealthResponse.java`
- `src/main/java/com/supportai/ai/dto/ClassifyTicketRequest.java`
- `src/main/java/com/supportai/ai/dto/ClassifyTicketResponse.java`
- `src/main/java/com/supportai/ai/dto/SuggestTicketPriorityRequest.java`
- `src/main/java/com/supportai/ai/dto/SuggestTicketPriorityResponse.java`
- `src/main/java/com/supportai/ai/resilience/AiCircuitBreaker.java`
- `src/main/java/com/supportai/ai/resilience/AiCircuitBreakerOpenException.java`
- `src/main/java/com/supportai/ai/resilience/CircuitBreakerSnapshot.java`
- `src/main/java/com/supportai/ai/resilience/CircuitBreakerToken.java`
- `src/main/java/com/supportai/ai/resilience/PassiveHealthSnapshot.java`
- `src/main/java/com/supportai/ai/service/AiHealthService.java`
- `src/main/java/com/supportai/audit/controller/TicketAuditLogController.java`
- `src/main/java/com/supportai/audit/dto/TicketAuditLogResponse.java`
- `src/main/java/com/supportai/audit/entity/TicketAuditLog.java`
- `src/main/java/com/supportai/audit/repository/TicketAuditLogRepository.java`
- `src/main/java/com/supportai/audit/service/TicketAuditLogService.java`
- `src/main/java/com/supportai/auth/controller/AuthController.java`
- `src/main/java/com/supportai/auth/dto/AuthResponse.java`
- `src/main/java/com/supportai/auth/dto/AuthResult.java`
- `src/main/java/com/supportai/auth/dto/ChangePasswordRequest.java`
- `src/main/java/com/supportai/auth/dto/ForgotPasswordRequest.java`
- `src/main/java/com/supportai/auth/dto/ForgotPasswordResponse.java`
- `src/main/java/com/supportai/auth/dto/LoginRequest.java`
- `src/main/java/com/supportai/auth/dto/LoginResponse.java`
- `src/main/java/com/supportai/auth/dto/RegisterRequest.java`
- `src/main/java/com/supportai/auth/dto/ResetPasswordRequest.java`
- `src/main/java/com/supportai/auth/dto/VerifyResetTokenResponse.java`
- `src/main/java/com/supportai/auth/entity/PasswordResetToken.java`
- `src/main/java/com/supportai/auth/entity/RefreshToken.java`
- `src/main/java/com/supportai/auth/repository/PasswordResetTokenRepository.java`
- `src/main/java/com/supportai/auth/repository/RefreshTokenRepository.java`
- `src/main/java/com/supportai/auth/service/AuthService.java`
- `src/main/java/com/supportai/auth/service/PasswordResetService.java`
- `src/main/java/com/supportai/auth/service/RefreshTokenService.java`
- `src/main/java/com/supportai/common/email/ConsoleEmailService.java`
- `src/main/java/com/supportai/common/email/EmailDeliveryException.java`
- `src/main/java/com/supportai/common/email/EmailService.java`
- `src/main/java/com/supportai/common/email/GmailEmailService.java`
- `src/main/java/com/supportai/common/email/ResendEmailService.java`
- `src/main/java/com/supportai/config/FlywayConfig.java`
- `src/main/java/com/supportai/config/PasswordConfig.java`
- `src/main/java/com/supportai/config/RateLimitingConfig.java`
- `src/main/java/com/supportai/exception/ConflictException.java`
- `src/main/java/com/supportai/exception/ForbiddenException.java`
- `src/main/java/com/supportai/exception/GlobalExceptionHandler.java`
- `src/main/java/com/supportai/exception/InvalidRefreshTokenException.java`
- `src/main/java/com/supportai/exception/RateLimitExceededException.java`
- `src/main/java/com/supportai/exception/ResourceNotFoundException.java`
- `src/main/java/com/supportai/exception/TokenAlreadyRotatedException.java`
- `src/main/java/com/supportai/health/HealthController.java`
- `src/main/java/com/supportai/migration/FlywayMigrationRunner.java`
- `src/main/java/com/supportai/notification/controller/NotificationController.java`
- `src/main/java/com/supportai/notification/dto/NotificationResponse.java`
- `src/main/java/com/supportai/notification/entity/Notification.java`
- `src/main/java/com/supportai/notification/repository/NotificationRepository.java`
- `src/main/java/com/supportai/notification/service/NotificationService.java`
- `src/main/java/com/supportai/rate/AtomicGlobalFallbackLimiter.java`
- `src/main/java/com/supportai/rate/ClientIpResolver.java`
- `src/main/java/com/supportai/rate/NanoTicker.java`
- `src/main/java/com/supportai/rate/RateLimitAnomalyLogger.java`
- `src/main/java/com/supportai/rate/RateLimitRegistry.java`
- `src/main/java/com/supportai/rate/RateLimitResult.java`
- `src/main/java/com/supportai/rate/RateLimitState.java`
- `src/main/java/com/supportai/rate/RateLimitingFilter.java`
- `src/main/java/com/supportai/security/ProductionSecurityValidator.java`
- `src/main/java/com/supportai/security/ProxyAuthenticationFilter.java`
- `src/main/java/com/supportai/security/SecurityConfig.java`
- `src/main/java/com/supportai/security/jwt/JwtConfig.java`
- `src/main/java/com/supportai/security/jwt/JwtService.java`
- `src/main/java/com/supportai/ticket/attachment/config/AttachmentStorageProperties.java`
- `src/main/java/com/supportai/ticket/attachment/config/R2ClientConfig.java`
- `src/main/java/com/supportai/ticket/attachment/controller/TicketAttachmentController.java`
- `src/main/java/com/supportai/ticket/attachment/dto/AttachmentDownload.java`
- `src/main/java/com/supportai/ticket/attachment/dto/AttachmentResponse.java`
- `src/main/java/com/supportai/ticket/attachment/entity/TicketAttachment.java`
- `src/main/java/com/supportai/ticket/attachment/repository/TicketAttachmentRepository.java`
- `src/main/java/com/supportai/ticket/attachment/service/AttachmentStorageService.java`
- `src/main/java/com/supportai/ticket/attachment/service/LocalAttachmentStorageService.java`
- `src/main/java/com/supportai/ticket/attachment/service/R2AttachmentStorageService.java`
- `src/main/java/com/supportai/ticket/attachment/service/R2OrphanReconciliationService.java`
- `src/main/java/com/supportai/ticket/attachment/service/TicketAttachmentService.java`
- `src/main/java/com/supportai/ticket/attachment/validation/AttachmentFileValidator.java`
- `src/main/java/com/supportai/ticket/comment/controller/TicketCommentController.java`
- `src/main/java/com/supportai/ticket/comment/dto/CommentResponse.java`
- `src/main/java/com/supportai/ticket/comment/dto/CreateCommentRequest.java`
- `src/main/java/com/supportai/ticket/comment/entity/TicketComment.java`
- `src/main/java/com/supportai/ticket/comment/repository/TicketCommentRepository.java`
- `src/main/java/com/supportai/ticket/comment/service/TicketCommentService.java`
- `src/main/java/com/supportai/ticket/controller/TicketController.java`
- `src/main/java/com/supportai/ticket/dto/AssignTicketRequest.java`
- `src/main/java/com/supportai/ticket/dto/CreateTicketRequest.java`
- `src/main/java/com/supportai/ticket/dto/PageResponse.java`
- `src/main/java/com/supportai/ticket/dto/TicketResponse.java`
- `src/main/java/com/supportai/ticket/dto/TicketStatsResponse.java`
- `src/main/java/com/supportai/ticket/dto/UpdateTicketRequest.java`
- `src/main/java/com/supportai/ticket/entity/Ticket.java`
- `src/main/java/com/supportai/ticket/entity/TicketCategory.java`
- `src/main/java/com/supportai/ticket/entity/TicketPriority.java`
- `src/main/java/com/supportai/ticket/repository/TicketRepository.java`
- `src/main/java/com/supportai/ticket/repository/TicketSpecifications.java`
- `src/main/java/com/supportai/ticket/service/TicketService.java`
- `src/main/java/com/supportai/user/cli/AdminProvisioningRunner.java`
- `src/main/java/com/supportai/user/controller/AgentRequestController.java`
- `src/main/java/com/supportai/user/controller/UserController.java`
- `src/main/java/com/supportai/user/dto/AdminCreateUserRequest.java`
- `src/main/java/com/supportai/user/dto/AgentRequestResponse.java`
- `src/main/java/com/supportai/user/dto/AgentResponse.java`
- `src/main/java/com/supportai/user/dto/ApproveAgentRequestDto.java`
- `src/main/java/com/supportai/user/dto/CreateAgentRequestDto.java`
- `src/main/java/com/supportai/user/dto/RejectAgentRequestDto.java`
- `src/main/java/com/supportai/user/dto/UpdateUserRoleRequest.java`
- `src/main/java/com/supportai/user/dto/UserProfileResponse.java`
- `src/main/java/com/supportai/user/dto/UserSummaryResponse.java`
- `src/main/java/com/supportai/user/entity/AgentRequest.java`
- `src/main/java/com/supportai/user/entity/AgentRequestStatus.java`
- `src/main/java/com/supportai/user/entity/Role.java`
- `src/main/java/com/supportai/user/entity/User.java`
- `src/main/java/com/supportai/user/repository/AgentRequestRepository.java`
- `src/main/java/com/supportai/user/repository/UserRepository.java`
- `src/main/java/com/supportai/user/repository/UserSpecifications.java`
- `src/main/java/com/supportai/user/service/AgentRequestService.java`
- `src/main/java/com/supportai/user/service/UserService.java`

</details>

<details>
<summary>Click to view Gradle Dependencies</summary>

- `implementation("org.springframework.boot:spring-boot-starter-actuator")`
- `implementation("org.springframework.boot:spring-boot-starter-data-jpa")`
- `implementation("org.springframework.boot:spring-boot-starter-flyway")`
- `implementation("org.springframework.boot:spring-boot-starter-security")`
- `implementation("org.springframework.boot:spring-boot-starter-validation")`
- `implementation("org.springframework.boot:spring-boot-starter-webmvc")`
- `implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")`
- `implementation("org.flywaydb:flyway-database-postgresql")`
- `runtimeOnly("org.postgresql:postgresql")`
- `testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")`
- `testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")`
- `testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")`
- `testImplementation("org.springframework.boot:spring-boot-starter-security-test")`
- `testImplementation("org.springframework.boot:spring-boot-starter-validation-test")`
- `testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")`
- `testRuntimeOnly("org.junit.platform:junit-platform-launcher")`
- `implementation("org.springframework.boot:spring-boot-starter-mail")`
- `implementation("com.resend:resend-java:4.30.0")`
- `implementation(platform("software.amazon.awssdk:bom:2.29.52"))`
- `implementation("software.amazon.awssdk:s3")`

</details>
<!-- AUTO:END -->

---

## Future Improvements

- **Cloudflare R2 & Verified Email Activation:** Activate Cloudflare R2 persistent attachment storage in production and complete live recipient delivery verification via a verified Resend domain.
- **Cloud AI Provider Adapters:** Extend the AI classification SPI to support production cloud LLM providers (e.g., OpenAI / Gemini API) alongside local Ollama.
- **Distributed Locks (ShedLock):** Implement distributed database locks for background reconciliation across multi-pod deployments.
- **Real-Time Push Notifications:** Transition from 30-second client-side polling to WebSocket or Server-Sent Events (SSE) for instant ticket assignment and comment alerts.
- **Observability Export:** Add OpenTelemetry tracing and Prometheus metric exporters for enterprise Grafana dashboard visualization.

---

## Project Status

Under active maintenance and development.
