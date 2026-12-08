# AI Support Ticket Management Platform

An enterprise-grade, full-stack customer support and ticket management system built with **Java 25**, **Spring Boot 4.1.1**, **React 18**, and **TypeScript**. Designed with production-ready architectural patterns, including hybrid AI ticket categorization with circuit-breaker resilience, dual-token JWT authentication with HTTP-only rotating refresh tokens, S3-compatible Cloudflare R2 / local attachment storage with fail-closed orphan reconciliation, and in-memory sliding-window rate limiting.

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
![Ollama](https://img.shields.io/badge/Ollama-qwen3:4b-000000?style=for-the-badge&logo=ollama&logoColor=white)
![Storage](https://img.shields.io/badge/Storage-Cloudflare_R2_%2F_Local-F38020?style=for-the-badge&logo=cloudflare&logoColor=white)
![Tests](https://img.shields.io/badge/Automated_Tests-948_Executed-success?style=for-the-badge&logo=junit5&logoColor=white)

---

## Executive Summary & Key Capabilities

The **AI Support Ticket Management Platform** provides an end-to-end customer support lifecycle solution for enterprise organizations, strictly enforcing role-based boundaries across three user personas: `CUSTOMER`, `AGENT`, and `ADMIN`.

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
| AI Assistance & Intelligence       | Automatic ticket categorization and priority       |
|                                    | suggestions with deterministic fallback.           |
+------------------------------------+----------------------------------------------------+
```

### Key Platform Capabilities
- **Role-Based Access Control (RBAC):** Strict permissions ensuring customers only access their own tickets, agents manage their assigned queues, and administrators govern system-wide resources.
- **Customer Ticket Editing Guard:** Customers can update non-status metadata (title, description, category, priority) only while a ticket remains in `OPEN` status; status progression is restricted to authorized agents and admins.
- **Enterprise Notification System:** Real-time unread count tracking and notification feed for ticket state changes, assignments, and agent responses.
- **Immutable Audit Logging:** System-level audit trail recording all ticket creations, status transitions, and administrative reassignments.
- **Database Evolution:** Schema versioning managed via Flyway migrations running on startup.

---

## Application Screenshots

| [![Main Dashboard](docs/screenshots/01-main-dashboard.png)](docs/screenshots/01-main-dashboard.png) | [![Ticket Management Queue](docs/screenshots/02-ticket-management-queue.png)](docs/screenshots/02-ticket-management-queue.png) |
| :--- | :--- |
| **Main Dashboard**<br>Real-time ticket metrics, status distributions, priority tracking, and agent triage. | **Ticket Management Queue**<br>Role-scoped queue with debounced search, status and priority filtering, and pagination. |
| [![Ticket Details and Audit Trail](docs/screenshots/03-ticket-details-audit-trail.png)](docs/screenshots/03-ticket-details-audit-trail.png) | [![AI Classification Preview](docs/screenshots/04-ai-classification-preview.png)](docs/screenshots/04-ai-classification-preview.png) |
| **Ticket Details and Audit Trail**<br>Comprehensive ticket view with chronological discussion, attachment management, and immutable audit history. | **AI Classification Preview**<br>Client-side preview displaying completed Payment category and High priority recommendations without ticket creation. |
| [![Admin and Agent Governance](docs/screenshots/05-admin-agent-governance.png)](docs/screenshots/05-admin-agent-governance.png) | [![Login and Authentication](docs/screenshots/06-login-authentication.png)](docs/screenshots/06-login-authentication.png) |
| **Admin and Agent Governance**<br>Administrative control center for evaluating agent promotion requests and managing user lifecycle roles. | **Login and Authentication**<br>Secure entry point featuring rate-limited credential submission, dual-token JWT auth, and role-based redirects. |

---

## Five Key Engineering Highlights

### 1. Hybrid AI Classification with Custom Circuit Breaker Resilience
- **Zero-Latency Fast Path:** A deterministic, rule-based classifier evaluates incoming ticket titles and descriptions against pattern rules to resolve high-frequency categories instantly without network or GPU overhead.
- **Local LLM Inference:** Ambiguous or unclassified tickets fall back to a local Ollama instance running the `qwen3:4b` model via a custom reactive client (`DefaultOllamaClient`).
- **Finite State Circuit Breaker (`AiCircuitBreaker`):** Protects the application thread pool from hanging or unresponsive AI services. Tracks failure rates within a sliding window across `CLOSED`, `OPEN`, and `HALF_OPEN` states. If failures exceed the configured threshold, the circuit trips open, immediately rejecting AI requests and allowing ticket creation to proceed cleanly in an unclassified state.
- **Passive Health Monitoring & Concurrency Limiting:** Background passive health snapshots track error rates and response latencies, while `OllamaConcurrencyLimiter` bounds concurrent model invocations to avoid local daemon starvation.

### 2. Dual-Token JWT Authentication with Refresh Token Rotation & Reuse Detection
- **Short-Lived Access Tokens:** Stateless HS256-signed JWTs (15-minute expiration) carrying user identity, database ID, and verified authorities.
- **Hardened Refresh Tokens:** Persistent refresh tokens stored as cryptographically hashed tokens in PostgreSQL, delivered exclusively via `HttpOnly`, `SameSite=Strict`, `Secure` browser cookies to eliminate XSS token theft vectors.
- **Active Replay & Reuse Detection:** Upon refresh, the existing token is atomically invalidated and rotated to a new token. If an already-rotated token is submitted (indicating token theft or replay attack), the system raises `TokenAlreadyRotatedException` and revokes the entire user token family immediately.
- **Brute-Force & Credential Throttling:** Multi-layered IP and account throttling on `/api/auth/login` and `/api/auth/forgot-password`, combined with SHA-256 hashed password reset tokens with strict 15-minute lifetimes.

### 3. Attachment Storage Abstraction (Local & Cloudflare R2) with Safe Orphan Reconciliation
- **Pluggable Storage SPI:** Clean `AttachmentStorageService` abstraction decoupling controllers from storage providers, supporting local filesystem storage (`LocalAttachmentStorageService`) and Cloudflare R2 object storage (`R2AttachmentStorageService` via AWS S3 SDK v2).
- **Security & MIME Validation:** Rejects dangerous extensions and validates file signatures, enforcing a 10MB per-file ceiling and storing objects under randomized UUID keys (`<UUID>.<ext>`).
- **Fail-Closed Orphan Reconciliation (`R2OrphanReconciliationService`):** Background scheduled task cleaning unreferenced storage objects. Enforces a **24-hour grace period** to avoid deleting files during active multi-step uploads, relies on single-JVM atomic locks, and operates under a **strict fail-closed database invariant**: an object is *never* deleted from storage unless PostgreSQL affirmatively confirms that no attachment metadata record exists.
- **Dedicated-Bucket Startup Gate:** `ProductionSecurityValidator` prevents accidental data loss by refusing to boot with reconciliation enabled unless an operator explicitly asserts `APP_ATTACHMENTS_R2_DEDICATED_BUCKET_VERIFIED=true`.

### 4. Sliding-Window Rate Limiting with Reverse-Proxy Port Stripping
- **Zero-External-Dependency Protection:** High-performance in-memory rate limiting filter (`RateLimitingFilter`, `RateLimitRegistry`) providing token-bucket / sliding-window burst protection without requiring external Redis infrastructure for single-instance deployments.
- **Robust IP Extraction (`ClientIpResolver`):** Defensively parses reverse proxy headers (`X-Forwarded-For`, `X-Real-IP`), isolates client IPv4/IPv6 addresses, and strips ephemeral port numbers appended by certain cloud proxies or ingress controllers, preventing bucket fragmentation and rate-limit bypass.
- **Atomic Global Fallback:** Contains an `AtomicGlobalFallbackLimiter` to bound memory consumption under extreme multi-source traffic surges.

### 5. High-Assurance Automated Testing (948 Total Test Executions)
- **Comprehensive Backend Suite (732 Executions):** 731 passed, 0 failures, 0 errors, 1 skipped (Windows symlink platform assumption). Combines Spring Boot slice tests, MockMvc security validations, Flyway migration tests, JPA specification queries, and concurrency tests.
- **Modern Frontend Suite (216 Tests):** 20 Vitest suites verifying React components, TanStack Query caching, Axios 401 token refresh interceptors, customer edit permission guards, and route boundaries.
- **Deterministic Test Environment:** Isolated database configuration with DPAPI secret loading and automated pre-commit verification.

---

## System Architecture

```mermaid
flowchart TD
    subgraph Client["Frontend Client (Single Page Application)"]
        SPA["React 18 + TypeScript SPA<br/>TanStack Query v5 | React Hook Form | Tailwind CSS"]
    end

    subgraph Gateway["HTTP & Security Layer"]
        Proxy["Reverse Proxy / Port Stripping Resolver"]
        RateLimit["Sliding-Window Rate Limiter Filter<br/>In-Memory Registry + Atomic Fallback"]
        SecFilter["Spring Security Filter Chain<br/>HS256 JWT Access Token + HttpOnly Cookie Auth"]
    end

    subgraph Backend["Spring Boot 4.1.1 Application Services"]
        AuthSvc["AuthService & PasswordResetService<br/>Token Rotation, Reuse Detection, Throttling"]
        TicketSvc["TicketService & AuditLogService<br/>Role-Scoped Access Control, State Transitions"]
        AttachSvc["TicketAttachmentService<br/>MIME & Size Validation"]
        ReconSvc["R2OrphanReconciliationService<br/>Fail-Closed DB Invariants, 24h Grace Period"]
        SecVal["ProductionSecurityValidator<br/>Startup Gate for Production Profiles"]
    end

    subgraph Storage["Attachment Storage Layer (SPI)"]
        LocalStorage["LocalAttachmentStorageService<br/>Filesystem Storage Provider"]
        R2Storage["R2AttachmentStorageService<br/>Cloudflare R2 Object Storage (AWS S3 SDK v2)"]
    end

    subgraph AI["AI Classification Engine"]
        Hybrid["Hybrid Classifier (Primary)<br/>Rule-Based Fast Path"]
        Circuit["AiCircuitBreaker<br/>Closed | Open | Half-Open States"]
        OllamaClient["DefaultOllamaClient<br/>Local Ollama Daemon (qwen3:4b)"]
        Limiter["OllamaConcurrencyLimiter<br/>Thread Protection"]
    end

    subgraph Persistence["Persistence & External Services"]
        DB[("PostgreSQL 17 Database<br/>Flyway Schema Migrations")]
        Mail["Email Service<br/>Gmail SMTP / Console Provider"]
    end

    SPA -->|"HTTPS REST Calls + HttpOnly Cookie"| Proxy
    Proxy --> RateLimit
    RateLimit --> SecFilter
    SecFilter --> Backend

    TicketSvc --> Hybrid
    Hybrid -->|"Rule Miss"| Circuit
    Circuit --> Limiter
    Limiter --> OllamaClient

    TicketSvc --> AttachSvc
    AttachSvc --> LocalStorage
    AttachSvc --> R2Storage
    ReconSvc -->|"Verify Metadata"| DB
    ReconSvc -->|"Purge Orphan Keys"| R2Storage

    AuthSvc --> DB
    AuthSvc --> Mail
    TicketSvc --> DB
```

---

## Technology Stack

| Domain | Technology / Library | Version | Usage |
| :--- | :--- | :--- | :--- |
| **Backend Framework** | Spring Boot | 4.1.1 | Core enterprise application framework |
| **Language Runtime** | Java OpenJDK | 25 | Latest modern Java language features |
| **Security** | Spring Security | 6.x | RBAC, JWT filters, password encoders |
| **Database & ORM** | PostgreSQL & Hibernate | 17 / JPA | Relational persistence, specifications, indexing |
| **Database Migrations** | Flyway | 10.x | Reproducible, versioned SQL schema migrations |
| **Cloud Object Storage** | AWS S3 Java SDK v2 | 2.29.52 | Cloudflare R2 S3-compatible attachment storage |
| **Local AI Engine** | Ollama (`qwen3:4b`) | Native | Local LLM for category & priority inference |
| **Frontend Framework** | React | 18.3.1 | Single-page application UI |
| **Language** | TypeScript | 5.6.2 | Strict type safety across components and APIs |
| **Build & Tooling** | Vite | 6.0.3 | Fast build tooling and HMR dev server |
| **Styling & Components** | Tailwind CSS & Radix UI | 3.4.17 / 1.x | Accessible headless UI primitives and design system |
| **State & Data Fetching**| TanStack Query v5 & Axios | 5.62.0 / 1.7.9 | Asynchronous server state, caching, auto-refresh |
| **Forms & Validation** | React Hook Form & Zod | 7.54.0 / 3.24.0 | Schema validation for user and ticket forms |
| **Testing (Backend)** | JUnit 5 & Spring Boot Test | Standard | Integration, repository, and service unit tests |
| **Testing (Frontend)** | Vitest & React Testing Library | 2.1.9 / 16.3.3 | Component, hook, and end-to-end integration tests |
| **Containerization** | Docker & Docker Compose | Multi-Stage | Containerized builds and isolated network deployment |

---

## Frontend and Backend Capabilities

### Frontend User Interface
- **Responsive Dashboard:** Filter tickets by status (`OPEN`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`), priority, category, or full-text search with debounced inputs.
- **Customer Ticket Edit Modal:** Enables customers to edit open tickets in a controlled dialog without leaving the page, automatically disabling fields once an agent transitions ticket status.
- **Attachment Previews & Management:** Upload and view attachments directly from ticket conversations with visual format icons.
- **Notification Center:** Real-time polling notification bell showing unread count badges with one-click "mark as read".
- **Agent Assignment Controls:** Administrative and agent interface to review pending agent requests and reassign tickets.
- **SPA Deployment Ready:** Static redirect fallbacks configured for Vercel (`vercel.json`) and Netlify (`public/_redirects`).

### Backend Core Engine
- **Stateless REST Architecture:** Fully decoupled RESTful JSON endpoints following clean architectural boundaries.
- **Admin Provisioning CLI (`AdminProvisioningRunner`):** Command-line runner for secure initial administrator creation on cold startup.
- **Multi-Environment Configuration:** Dedicated Spring profiles:
  - `dev`: Local development profile with mock email logging and local filesystem storage.
  - `docker`: Containerized network profile connecting via Docker bridge DNS.
  - `prod`: Hardened production profile validated on startup by `ProductionSecurityValidator`.
- **Comprehensive Actuator Monitoring:** Production health checks, database liveness, disk space, and custom AI health indicators exposed at `/actuator/health` and `/api/health`.

---

## Test Results

The platform is backed by a comprehensive automated test suite spanning both backend and frontend layers:

```
+-----------------------------------------------------------------------------------------+
|                                  AUTOMATED TEST METRICS                                 |
+-------------------+--------------------+---------------+---------------+----------------+
| Test Suite        | Total Executions   | Passed        | Failed/Errors | Skipped        |
+-------------------+--------------------+---------------+---------------+----------------+
| Backend (JUnit 5) | 732                | 731           | 0             | 1 (Platform)   |
| Frontend (Vitest) | 216                | 216           | 0             | 0              |
+-------------------+--------------------+---------------+---------------+----------------+
| TOTAL EXECUTIONS  | 948                | 947           | 0             | 1              |
+-------------------+--------------------+---------------+---------------+----------------+
```

### Skipped Test Details
- **Test:** `com.supportai.ticket.attachment.service.LocalAttachmentStorageServiceTest`
- **Reason:** One test verifies symbolic link traversal handling on Unix filesystems. On Windows workstations without Developer Mode privileges, Java symlink creation is restricted by OS security policy; the test checks OS capabilities and safely skips execution.

---

## Local Setup & Development

### 1. Prerequisites
- **Java 25 OpenJDK**
- **Node.js 20+** and **npm**
- **Docker Desktop** (Engine running)
- **PowerShell** (Windows) or **Bash** (Linux/macOS)
- *(Optional)* **Ollama** with `ollama pull qwen3:4b` for local AI classification (if omitted, the hybrid classifier runs in rule-based fallback mode).

Verify tool versions:
```powershell
java -version
.\gradlew.bat --version
node -v
npm -v
docker --version
```

### 2. Configure Database & Secrets
The application requires PostgreSQL 17 running on port `5434` for local development.

Start a local PostgreSQL container:
```powershell
$env:DB_PASSWORD = "YourSecurePassword123!"

docker run -d `
    --name ai-support-postgres `
    -e POSTGRES_DB=ai_support_db `
    -e POSTGRES_USER=postgres `
    -e "POSTGRES_PASSWORD=$env:DB_PASSWORD" `
    -p 5434:5432 `
    postgres:17
```

Configure required environment variables in your active terminal:
```powershell
$env:DB_PASSWORD = "YourSecurePassword123!"

# Generate a cryptographically secure 256-bit base64 JWT secret
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```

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
The Vite development server will start at `http://localhost:5173`. Open your browser to access the UI.

### 5. Run Automated Tests
Execute backend test suite:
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
> **Security & Network Isolation Note:** The Compose PostgreSQL service is published exclusively on the host loopback interface at `127.0.0.1:${POSTGRES_PORT:-5435}:5432` to prevent database exposure across external network interfaces. The containerized backend application connects through internal Docker DNS at `postgres:5432` on the private `ai-support-network` bridge.

---

## API Endpoint Reference

The platform exposes 38 REST endpoints across authentication, ticket lifecycle, comments, attachments, notifications, and AI services:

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
- Production runtime (`prod`) explicitly sets `spring.flyway.enabled=false`; schema migrations must be executed out-of-band via authorized runner / CLI.
- Development (`dev`), test (`test`), and Docker (`docker`) profiles explicitly declare their respective Flyway migration or validation behaviors.

In production (`SPRING_PROFILES_ACTIVE=prod`), `ProductionSecurityValidator` validates mandatory operational safeguards before serving requests:
- `JWT_SECRET` must be at least 32 random bytes (base64 encoded).
- `APP_FRONTEND_URL` and `APP_CORS_ALLOWED_ORIGINS` must use absolute HTTPS schemes (no wildcards or localhost).
- `APP_EMAIL_PROVIDER` must be configured for real delivery (`gmail` or SMTP); the insecure console mock is rejected.
- Cookie security flags (`Secure`, `HttpOnly`, `SameSite=Strict`) are strictly enforced.

### Explicit Operational Boundaries
- **Cloudflare R2 Object Storage:** The S3 SDK integration, client configuration, and reconciliation logic are fully implemented and unit-tested. Live cloud connectivity requires operator-provisioned Cloudflare credentials (`APP_ATTACHMENTS_R2_ACCESS_KEY`, `APP_ATTACHMENTS_R2_SECRET_KEY`, `APP_ATTACHMENTS_R2_ENDPOINT`). Live Cloudflare R2 bucket connectivity has not been executed against a production tenant.
- **Multi-Replica Orphan Reconciliation:** The built-in orphan reconciliation service utilizes an in-memory `AtomicBoolean` to prevent overlapping runs within a single JVM. For horizontally scaled deployments (2+ replicas), reconciliation should be enabled on a designated single-worker replica, or configured with an external distributed lock (e.g. ShedLock) to prevent concurrent bucket traversals.
- **AI Infrastructure:** AI classification is configured for a local Ollama daemon. In cloud environments without a co-located Ollama instance, the hybrid classification engine operates gracefully in rule-based fallback mode without service degradation.

For complete production deployment instructions, review [DEPLOYMENT.md](file:///c:/study/ai-support-platform/DEPLOYMENT.md).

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

- **Distributed Locks (ShedLock):** Implement distributed database locks for background reconciliation across multi-pod Kubernetes deployments.
- **Real-Time Push Notifications:** Transition from client-side polling to WebSocket or Server-Sent Events (SSE) for instant ticket assignment and comment alerts.
- **Cloud AI Provider Adapters:** Extend the AI classification SPI to support OpenAI / Gemini API providers alongside Ollama.
- **Observability Export:** Add OpenTelemetry tracing and Prometheus metric exporters for enterprise Grafana dashboard visualization.

---

## Project Status

Under active maintenance and development.
