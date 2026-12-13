# Support Management Platform

A **backend-focused full-stack customer support and ticket management application** built with **Java 25**, **Spring Boot 4.1.1**, **PostgreSQL 17**, **React 18**, and **TypeScript 5.6**. Designed with production-oriented engineering practices, the backend emphasizes concurrency-safe authentication, bounded in-memory sliding-window rate limiting, explicit transaction boundaries, PostgreSQL advisory and pessimistic locking, least-privilege database access, fail-closed startup validation, and deterministic rule-based / optional local Ollama classification as a supporting feature.

**Live Application:** [https://ai-support-platform-frontend.pages.dev](https://ai-support-platform-frontend.pages.dev) *(Frontend, backend, and database deployed via Cloudflare Pages, Render, and Neon respectively.)*

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot 4.1.1](https://img.shields.io/badge/Spring_Boot-4.1.1-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Spring Security 7.1.1](https://img.shields.io/badge/Spring_Security-7.1.1-6DB33F?style=flat-square&logo=springsecurity&logoColor=white)
![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL-17-316192?style=flat-square&logo=postgresql&logoColor=white)
![React 18.3.1](https://img.shields.io/badge/React-18.3.1-20232A?style=flat-square&logo=react&logoColor=61DAFB)
![TypeScript 5.6.2](https://img.shields.io/badge/TypeScript-5.6.2-3178C6?style=flat-square&logo=typescript&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Multi--Stage-2496ED?style=flat-square&logo=docker&logoColor=white)

<details>
<summary><strong>Table of Contents</strong></summary>

1. [Introduction](#support-management-platform)
2. [Project at a Glance](#project-at-a-glance)
3. [Key Backend Engineering Highlights](#key-backend-engineering-highlights)
4. [System Architecture](#system-architecture)
5. [Backend Architecture](#backend-architecture)
6. [Application Features](#application-features)
7. [Application Screenshots](#application-screenshots)
8. [Technology Stack](#technology-stack)
9. [Database Architecture](#database-architecture)
10. [Security Architecture](#security-architecture)
11. [Testing and Quality Assurance](#testing-and-quality-assurance)
12. [Full-Stack Cloud Deployment](#full-stack-cloud-deployment)
13. [Local Installation and Development](#local-installation-and-development)
14. [API Reference](#api-reference)
15. [Project Structure](#project-structure)
16. [Current Limitations](#current-limitations)
17. [Future Improvements](#future-improvements)
18. [Project Status](#project-status)

</details>

---

## Project at a Glance

| Metric | Verified Value | Verification Basis / Notes |
| :--- | :--- | :--- |
| **REST API Endpoints** | **40** endpoint mappings | Auto-discovered across 10 `@RestController` classes (`AUTO_ENDPOINTS`) |
| **Database Migrations** | **12** Flyway SQL scripts (`V1`–`V12`) | Stored under `src/main/resources/db/migration/` |
| **Backend Source Files** | **139** Java main files | Verified under `src/main/java/com/supportai/` (+ `68` Java test files) |
| **Supported User Roles** | **3** roles (`CUSTOMER`, `AGENT`, `ADMIN`) | Enforced in `SecurityConfig` and domain services |
| **Backend Automated Tests (Local)** | **792** passed / **2** skipped / **0** failures | Local JUnit XML reports (`794` total across `73` suites) |
| **Frontend Automated Tests (Local)** | **313** passed across **33** suites | Recorded local Vitest execution baseline (`frontend/src/test/`) |
| **Combined Verified Local Tests** | **1,105** passed (`0` failures, `2` skipped) | Local test execution reports; **not** live GitHub Actions CI telemetry |

> **Verification Note:** These metrics reflect verified local test reports and source files in this repository, rather than live remote GitHub Actions pipeline results.

---

## Key Backend Engineering Highlights

1. **Custom Sliding-Window Rate Limiting Using Circular Ring Buffers:** Enforces rolling 60-second API limits (`RateLimitingFilter`, `RateLimitState`) over fixed-size `long[]` arrays using monotonic `System.nanoTime()` (`NanoTicker`) and wrap-safe two's-complement arithmetic, eliminating fixed-window boundary bursts without external Redis dependencies.
2. **CAS-Based Capacity Management & Fallback Concurrency Control:** Bounds registry growth (`RateLimitRegistry`) with `AtomicInteger` slot reservation and per-key `synchronized` monitors acquired prior to `ConcurrentHashMap.putIfAbsent`, overflowing saturated registries to a lock-free `AtomicReference<EpochState>` fallback ceiling (`AtomicGlobalFallbackLimiter`).
3. **JWT Authentication, Refresh Rotation & Replay Detection:** Pairs 15-minute HS256 JWT access tokens with 7-day SHA-256-hashed `HttpOnly` `SameSite=Lax` refresh cookies (`RefreshTokenService`), returning `409 TOKEN_ALREADY_ROTATED` within a 5-second grace period so concurrent multi-tab client refreshes coordinate safely instead of triggering false logouts.
4. **Token-Family Revocation:** Links all rotated refresh tokens from a login session under a shared `token_family` UUID and revokes the entire chain upon reuse outside the 5-second grace window or invalid successor state, clearing the refresh cookie on `401`.
5. **PostgreSQL Advisory & Pessimistic Locking:** Uses `pg_advisory_xact_lock(bigint)` and `LockModeType.PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) to serialize concurrent refresh rotations, password resets, last-admin demotion checks, attachment 20-file quotas, and agent request reviews.
6. **Transaction Management & Rollback Compensation:** Isolates AI inference, email dispatch, and pre-lock streaming file validation outside write transactions via `Propagation.NOT_SUPPORTED`, while compensating attachment uploads stored inside `TransactionOperations` via `TransactionSynchronization.afterCompletion` rollback cleanup and `afterCommit` deletion.
7. **Resource-Level Authorization & RBAC:** Combines Spring Security URL rules (`SecurityConfig`) with service-layer ownership checks (`TicketService`, `TicketAttachmentService`, `NotificationService`, `TicketAuditLogService`), restricting customer edits to `title` and `description` on non-`CLOSED` tickets.
8. **Secure Attachment Handling & Header Inspection:** `AttachmentFileValidator` sanitizes filenames, enforces `<= 10 MB` and `20`/ticket limits, allows only `pdf`/`png`/`jpg`/`jpeg`/`txt`, inspects magic headers or streaming UTF-8 bytes rejecting executable signatures (`MZ`, `ELF`, `PK`), and stores files under `<UUID>.<ext>` keys.
9. **Storage Provider Abstraction & Orphan Reconciliation:** `AttachmentStorageService` supports local filesystem storage and Cloudflare R2 (AWS S3 SDK v2 `2.29.52`), paired with `R2OrphanReconciliationService` enforcing a 24-hour grace period, UUID key filtering, and fail-closed PostgreSQL verification *(R2 implemented, currently inactive in prod)*.
10. **Secure Reverse-Proxy Authentication:** Production traffic flows through Cloudflare Pages Functions (`frontend/functions/api/[[catchall]].ts`), which strips untrusted forwarding headers and injects `X-Proxy-Secret` + validated `CF-Connecting-IP`; Render verifies the secret in constant time (`MessageDigest.isEqual`) inside `ProxyAuthenticationFilter`.
11. **Fail-Closed Production Startup Validation:** Enforces `spring.profiles.default=none` and `spring.flyway.enabled=false` at base configuration; in `prod`, `ProductionSecurityValidator` (`ApplicationRunner`) aborts startup on unsafe cookies, HTTP/wildcard CORS, superuser `postgres` DB role, blank `APP_PROXY_SECRET`, `console` mail, or unverified R2 reconciliation.
12. **Out-of-Band Flyway Migrations & Least-Privilege DB Access:** Runs `V1`–`V12` out-of-band via `FlywayMigrationRunner` (rejecting pooled Neon endpoints and requiring `?sslmode=verify-full`), while runtime traffic uses `ai_support_app` with zero DDL rights and append-only `ticket_audit_logs` grants.
13. **Hardened Password Recovery:** `PasswordResetService` stores 10-minute SHA-256 hashes of 32-byte `SecureRandom` tokens, enforces 60-second cooldowns and `3/15m` account limits, returns generic anti-enumeration responses, pairs with dummy BCrypt verification in `AuthService.login()`, and revokes active refresh tokens on reset.
14. **Automated Testing & Continuous Integration:** Combines unit tests, MockMvc security slices, and multi-threaded PostgreSQL concurrency integration tests (`CountDownLatch` + `ExecutorService`) with Vitest/React Testing Library UI & proxy tests under `.github/workflows/ci.yml`.
15. **Circuit Breaker, Semaphore Bulkhead & Supporting AI Classification:** Deterministic rule-based matchers execute first, optionally falling back to local Ollama (`qwen3:4b`) in `dev`/`docker` behind a generation-fenced `AiCircuitBreaker` (`failureThreshold=3`, `30s` open cooldown) and `Semaphore(2)` bulkhead (`APP_AI_PROVIDER=none` in prod).

<details>
<summary><strong>Deep Dive: Complexity, Lock Ordering, Transaction Boundaries & Validation Scope</strong></summary>

- **Rate Limiter Algorithmic Complexity & Bounds:**
  - `RateLimitState.tryAcquire()` and `isThrottled()` do **not** loop to remove multiple expired timestamps during one call; once full (`count == capacity`), `tryAcquire()` checks and lazily overwrites only the single oldest slot at `timestamps[head]` and advances `head = (head + 1) % capacity`, giving **`O(1)` amortized and worst-case time** per request and **`O(capacity)` fixed heap space** (`long[capacity]`). When multiple timestamps expire during idle periods, they remain in the buffer and are overwritten lazily one per subsequent arrival as `head` wraps (and `getOrderedTimestampsSnapshot()` runs in `O(capacity)` for snapshots/tests).
  - `RateLimitRegistry.processKey()` runs in **`O(1)` expected / amortized time** on existing tracked keys (`ConcurrentHashMap.get` + `RateLimitState.tryAcquire`), subject to loop retries if concurrent eviction detaches a bucket mid-wait; bounded inline eviction (`tryEvictOneExpiredEntry()`) inspects at most `32` map entries before delegating to `AtomicGlobalFallbackLimiter` (CAS retry loop); scheduled maintenance (`sweepExpiredEntries()`) runs in **`O(N)`** time over active entries every `15` minutes.
  - `allocatedSlots` (`AtomicInteger`) caps tracked buckets at `maxEntries` (`10,000` IP, `5,000` user, `5,000` account) to **bound memory growth** under high-cardinality traffic.
- **Database Locking & Deadlock Risk Reduction:** `RefreshTokenService` acquires locks in a fixed hierarchy—`User` advisory lock (`pg_advisory_xact_lock`) -> `Family` advisory lock -> Row `FOR UPDATE`—**reducing deadlock risk** across concurrent rotation, logout, and password reset transactions. Global admin demotion serializes on `ADMIN_ROLE_MUTATION_LOCK_KEY` (`84920491823L`) + `entityManager.refresh()` + `countByRole(ADMIN) <= 1`.
- **Explicit Transaction Boundary Split:**
  - *External work outside DB transactions:* `TicketService.createTicket` runs AI classification (`classify`), `PasswordResetService.forgotPassword` sends email, and `TicketAttachmentService.uploadAttachment` performs pre-lock ticket checks and streaming `AttachmentFileValidator.validate(file)` inspection under `@Transactional(propagation = Propagation.NOT_SUPPORTED)`.
  - *Storage inside DB transactions:* `uploadAttachment` acquires `LockModeType.PESSIMISTIC_WRITE` on the parent ticket, re-checks the 20-file quota, calls **`storageService.store(file, ...)` inside `TransactionOperations.execute(...)`**, and registers `TransactionSynchronization.afterCompletion(status != STATUS_COMMITTED)` so rolled-back uploads delete their stored blob. `deleteAttachment` deletes/flushes DB metadata inside the transaction and removes the physical blob inside `afterCommit()`.
- **Attachment Validation Scope & Limitations:** Checks filename characters (`1..255`, no NUL, ISO controls, Bidi overrides, `/`, `\`, `..`), extension/MIME allowlist, size `<= 10 MB`, leading magic headers (`%PDF-`, PNG `89 50 4E 47`, JPEG `FF D8 FF`), and `.txt` streaming UTF-8 validity rejecting leading binary headers (`MZ`, `ELF`, `PK`). It provides content-header defense-in-depth, **not** antivirus malware scanning or deep parser sandboxing.

</details>

---

## System Architecture

```mermaid
flowchart TD
    Browser["Users / Browser<br/>(CUSTOMER, AGENT, ADMIN)"]

    subgraph Edge["Cloudflare Pages — Active Production Entry Point"]
        SPA["React 18.3.1 + TypeScript 5.6.2 SPA<br/>AppShell | AuthContext | ThemeContext | Axios 1.7.9"]
        Proxy["Cloudflare Pages Functions Proxy<br/>frontend/functions/api/[[catchall]].ts<br/>Strips Spoofed Headers | X-Proxy-Secret | X-Real-Client-IP"]
    end

    subgraph Runtime["Render Free Docker Container — Java 25 / Spring Boot 4.1.1 (Active Prod)"]
        ProxyFilter["1. ProxyAuthenticationFilter<br/>Constant-Time X-Proxy-Secret Verification"]
        SecFilter["2. BearerTokenAuthenticationFilter<br/>JwtDecoder (HS256) + Claims Validation"]
        RateFilter["3. RateLimitingFilter + ClientIpResolver<br/>Ring-Buffer Registry + CAS Fallback Limiter"]
        RbacFilter["4. Spring Security AuthorizationFilter<br/>Role-Based Endpoint Rules"]
        Services["Application Services<br/>AuthService | RefreshTokenService | TicketService<br/>TicketAttachmentService | PasswordResetService | UserService"]
        SecVal["ProductionSecurityValidator (ApplicationRunner)<br/>Fail-Closed Startup Checks (prod profile)"]
        Repos["Spring Data JPA & Hibernate 7.4.5<br/>Specifications | JPQL Projections | Advisory & Row Locks"]
    end

    subgraph StorageSPI["Attachment Storage SPI (AttachmentStorageService)"]
        LocalFS["LocalAttachmentStorageService<br/>Render Ephemeral Disk (Active in Prod) / Local Dev Volume"]
        R2["R2AttachmentStorageService + Orphan Reconciliation<br/>Cloudflare R2 via AWS S3 SDK v2 (Implemented, Inactive in Prod)"]
    end

    subgraph EmailSPI["Email Delivery SPI (EmailService)"]
        Resend["ResendEmailService (HTTPS :443)<br/>Active Prod Default (Live Delivery Verification Pending)"]
        LocalMail["ConsoleEmailService / Optional Gmail SMTP<br/>Local Dev Only"]
    end

    subgraph AISPI["AI Classification (Supporting Feature)"]
        RuleAI["Rule-Based Matchers<br/>Active in All Environments"]
        Ollama["DefaultOllamaClient + AiCircuitBreaker + Semaphore(2)<br/>Local Ollama qwen3:4b (Dev/Docker Only; Prod Default: none)"]
    end

    Neon[("Neon PostgreSQL 17 (Active Prod)<br/>Least-Privilege Role: ai_support_app (TLS)<br/>Out-of-Band Flyway 12.4.0 (V1-V12)")]

    Browser -->|"HTTPS Same-Origin /api/* + Lax Cookie"| SPA
    SPA -->|"Same-Origin /api/*"| Proxy
    Proxy -->|"HTTPS + X-Proxy-Secret + X-Real-Client-IP"| ProxyFilter
    ProxyFilter --> SecFilter
    SecFilter --> RateFilter
    RateFilter --> RbacFilter
    RbacFilter --> Services
    SecVal -.->|"Aborts Startup on Unsafe Prod Config"| Services
    Services --> Repos
    Repos -->|"JDBC TLS (?sslmode=verify-full)"| Neon
    Services --> LocalFS
    Services -.->|"Implemented, Inactive in Prod"| R2
    Services --> Resend
    Services -.->|"Local Dev / Optional"| LocalMail
    Services --> RuleAI
    RuleAI -.->|"Rule Miss (Dev/Docker Only)"| Ollama
```

---

## Backend Architecture

The backend (`com.supportai.*`) uses a **feature-first modular monolith** layout encapsulating domain controllers, services, DTOs, repositories, entities, and exception types inside module packages (`ai`, `audit`, `auth`, `common.email`, `config`, `exception`, `health`, `migration`, `notification`, `rate`, `security`, `ticket`, `user`).

```mermaid
flowchart LR
    HTTP["HTTP Request"] --> Filters["Security Filter Chain (Exact Order)<br/>1. ProxyAuthenticationFilter -> 2. BearerTokenAuthenticationFilter<br/>3. RateLimitingFilter -> 4. AuthorizationFilter"]
    Filters --> Ctrl["Controller Layer (10 @RestControllers)<br/>@Valid DTO Binding | Principal ID/Role | Origin Check"]
    Ctrl --> Svc["Service & SPI Layer<br/>Domain Rules | Ownership | NOT_SUPPORTED + TxOps<br/>Storage / Email / Classifier Interfaces"]
    Svc --> Repo["Repository Layer (Spring Data JPA)<br/>JpaSpecificationExecutor | DTO Projections<br/>@EntityGraph | PESSIMISTIC_WRITE | pg_advisory_xact_lock"]
    Repo --> DB[("PostgreSQL 17<br/>9 Domain Tables")]
    Ctrl -.-> Ex["GlobalExceptionHandler (@RestControllerAdvice)<br/>Uniform JSON | 401 Cookie Clear | 409/413/429 Headers"]
```

- **Controllers, Services & Repositories:** Controllers validate immutable Java `record` request DTOs (`@Valid`) and delegate to service interfaces/classes; repositories execute dynamic queries (`TicketSpecifications`, `UserSpecifications`), aggregate JPQL projections (`TicketStatsResponse`), `@EntityGraph` fetches (`TicketAttachmentRepository`), and bulk `@Modifying(clearAutomatically = true)` updates.
- **Dependency Injection & Conditional Wiring:** Constructor injection (`@Autowired` on primary production constructors) wires beans cleanly; `@ConditionalOnProperty` toggles `DefaultOllamaClient`, `ResendEmailService`, and `R2ClientConfig`, while `FilterRegistrationBean.setEnabled(false)` ensures custom security/rate filters run only once inside `SecurityFilterChain`.
- **Exception Handling:** `GlobalExceptionHandler` normalizes validation, security, conflict (`409 TOKEN_ALREADY_ROTATED`), payload size (`413` unwrapped from Tomcat `MultipartException`), and throttling (`429` + `Retry-After`) errors without stack traces, while `server.error.include-message=never` prevents accidental detail leakage.
- **Design Patterns & Transaction Boundaries:** Strategy/SPI (`AttachmentStorageService`, `EmailService`, classifiers), Specification (`TicketSpecifications`), State Machine (`TicketService.validateStatusTransition`, `AiCircuitBreaker`), and `TransactionOperations` / `TransactionSynchronization` compensation around external I/O.

---

## Application Features

| Role | Capabilities Verified in Backend Services & React UI |
| :--- | :--- |
| **Customer** | Register (`POST /api/auth/register`), log in/out, change or reset password, create tickets (optional category auto-suggested via rule-based / local Ollama classifier), search and filter own tickets, **edit `title` and `description` on own non-`CLOSED` tickets (`OPEN`, `IN_PROGRESS`, `RESOLVED`)** while blocked from altering status/category/priority or any `CLOSED` ticket, upload/download/delete own attachments (`<= 10 MB`, `20`/ticket max), comment on own tickets, poll notifications every 30 seconds, and request Agent promotion (`POST /api/agent-requests`). |
| **Agent** | View dashboard stats and ticket queues scoped strictly to assigned tickets (`assignedTo == currentUserId`), update ticket category/priority, advance statuses strictly forward (`OPEN -> IN_PROGRESS -> RESOLVED -> CLOSED`), comment on assigned tickets, manage attachments on non-`CLOSED` assigned tickets, and soft-delete assigned tickets. |
| **Administrator** | View all non-deleted tickets and system dashboard counts, assign/reassign tickets to `AGENT` users (`PATCH /api/tickets/{id}/assign`), update any ticket and progress forward-only statuses, inspect append-only audit trails (`GET /api/tickets/{ticketId}/audit-logs`) including soft-deleted tickets, approve/reject pending Agent access requests, create users (`POST /api/users`), filter user accounts, and update roles with self-demotion and last-admin protection. |

<details>
<summary><strong>UI Verification Note: Customer Ticket Editing Rules</strong></summary>

Both `TicketService.updateTicket` and React's `TicketDetailPage` / `EditTicketModal` permit an owning `CUSTOMER` to update `title` and `description` as long as `ticket.status !== 'CLOSED'` (covering `OPEN`, `IN_PROGRESS`, and `RESOLVED` states), while strictly forbidding status, category, or priority modifications (`403 Forbidden`). Verified in `TicketServiceTest` and `TicketDetailPageEditButton.test.tsx`.

</details>

---

## Application Screenshots

The React SPA (`frontend/src/`) implements six primary application workflows across role-scoped routes:

- **Dashboard (`/dashboard`):** Role-scoped metric cards (`total`, `open`, `inProgress`, `resolved`), recent ticket activity, and quick triage actions.
- **Ticket Queue (`/tickets`):** Debounced keyword/#ID search, status/priority/category filters, allowlisted column sorting, and pagination.
- **Ticket Detail & Audit History (`/tickets/:id`):** Chronological discussion thread, validated attachment panel, status/assignment/edit modals, and admin audit timeline.
- **Ticket Creation & Classification Preview (`/tickets/new`):** Pre-submission category and priority suggestion preview with safe fallback.
- **Admin Governance (`/admin/agent-requests`):** Agent promotion request review queue (approve/reject with reason validation) and user role administration.
- **Authentication & Recovery (`/login`, `/forgot-password`, `/reset-password`):** Rate-limited credential login, password recovery flow, and multi-tab session initialization.

> **Tracking Status Note:** Rendered screenshot PNGs (`01-main-dashboard.png` through `06-login-authentication.png`) exist locally in `docs/screenshots/`, but the `docs/` directory is currently **untracked in Git**. Image embeds are intentionally omitted from `README.md` until those files are reviewed and tracked, avoiding broken links on GitHub without staging untracked files.

---

## Technology Stack

### Backend
| Technology | Verified Version | Usage |
| :--- | :--- | :--- |
| **Java (OpenJDK / Eclipse Temurin)** | `25` | Application toolchain & multi-stage Docker runtime |
| **Spring Boot** | `4.1.1` | Core framework (`webmvc`, `actuator`, `validation`, `mail`) |
| **Spring Data JPA / Hibernate** | `4.1.1` / `7.4.5.Final` | ORM, `JpaSpecificationExecutor`, JPQL projections, locking |
| **AWS S3 Java SDK v2** | `2.29.52` | Cloudflare R2 storage & orphan reconciliation (`software.amazon.awssdk:s3`) |
| **Resend Java SDK** | `4.30.0` | HTTPS (`:443`) password-reset email delivery (`com.resend:resend-java`) |
| **Ollama (Local LLM, Supporting)** | `qwen3:4b` | Local classification fallback via `java.net.http.HttpClient` (`none` in prod) |

### Frontend
| Technology | Verified Version | Usage |
| :--- | :--- | :--- |
| **React & React DOM** | `18.3.1` | Single-page application UI, contexts (`AuthContext`, `ThemeContext`), hooks |
| **TypeScript** | `5.6.2` | Compile-time type safety (`tsc -b && vite build`) |
| **React Router DOM** | `6.28.0` | Lazy-loaded routes and UI route guards (`ProtectedRoute`, `AdminRoute`) |
| **Axios** | `1.7.9` | HTTP client with 401 queuing, `navigator.locks`, and `409` polling recovery |
| **React Hook Form & Zod** | `7.54.0` / `3.24.0` | Schema-validated auth, ticket, and comment forms (`@hookform/resolvers` `3.9.1`) |
| **Tailwind CSS & Radix UI** | `3.4.17` / Dialog `1.1.2`, Dropdown `2.1.2` | Responsive dark/light theme UI, `lucide-react` (`0.468.0`), `sonner` (`1.7.1`) |

### Database
| Technology | Verified Version | Usage |
| :--- | :--- | :--- |
| **PostgreSQL (Neon / Docker)** | `17` | Primary persistence, advisory locks, partial unique index, row locks |
| **PostgreSQL JDBC Driver** | `42.7.13` | JDBC driver with TLS verification (`?sslmode=verify-full`) |
| **Flyway** | `12.4.0` | Versioned SQL migrations `V1`–`V12` (`flyway-database-postgresql`) |
| **HikariCP** | Managed by Boot `4.1.1` | Connection pooling (`max=20`, `minIdle=5`, `leakDetectionThreshold=5000ms` in prod) |

### Security
| Component | Verified Version / Mechanism | Usage |
| :--- | :--- | :--- |
| **Spring Security & OAuth2 Resource Server** | `7.1.1` | Stateless HS256 JWT validation, URL RBAC, CORS, BCrypt |
| **Custom Rate Limiter (`com.supportai.rate`)** | In-repo Java implementation | Circular ring buffers, CAS capacity bounds, lock-free epoch fallback |
| **Reverse-Proxy Trust Filter** | `ProxyAuthenticationFilter` | Constant-time `MessageDigest.isEqual` check on `X-Proxy-Secret` |
| **Attachment Header Validator** | `AttachmentFileValidator` | Filename/extension/MIME checks, magic headers, UTF-8 text validation |

### Testing
| Tool / Framework | Verified Version | Usage |
| :--- | :--- | :--- |
| **JUnit Jupiter** | `6.0.3` | Backend unit, MockMvc slice, migration, and concurrency integration suites |
| **Mockito & Spring Boot Test** | Managed by Boot `4.1.1` | Isolated service mocks and real PostgreSQL integration execution |
| **JaCoCo** | `0.8.14` | HTML and XML code-coverage report generation |
| **Vitest & Testing Library** | `2.1.9` / React `16.3.3` | Component, hook, 401 refresh, and proxy tests (`jsdom` `30.1.3`) |

### Build Tools
| Tool | Verified Version | Usage |
| :--- | :--- | :--- |
| **Gradle Wrapper** | `9.7.1` | Backend builds, tests, `flywayMigrate`/`Info`/`Validate`, `updateReadme` |
| **Spring Dependency Management** | `1.1.7` | BOM dependency alignment |
| **Node.js & Vite** | `24.15.0` (CI) / `6.0.3` | Local `/api` proxy, production bundling, ESLint `9.19.0` |

### Deployment and Infrastructure
| Service | Configuration | Usage |
| :--- | :--- | :--- |
| **Cloudflare Pages & Functions** | Edge SPA + `[[catchall]].ts` | Static SPA hosting (`_redirects`) + same-origin `/api/*` proxy (`_routes.json`) |
| **Render Free (Docker)** | `eclipse-temurin:25-jdk` -> `25-jre` | Non-root (`spring:spring`) backend container hosting |
| **Neon PostgreSQL & Resend** | Postgres `17` / HTTPS `:443` | Cloud relational database and SMTP-free password-reset email API |
| **GitHub Actions** | `.github/workflows/ci.yml` | Parallel backend (`postgres:17`, Java `25`) and frontend (Node `24.15.0`) CI |

---

## Database Architecture

PostgreSQL 17 stores **9 domain tables** plus `flyway_schema_history` with **zero SQL triggers**, enforcing integrity through foreign keys (`ON DELETE RESTRICT` on audit logs and attachments), `CHECK` constraints, `UNIQUE` constraints, and a partial unique index preventing duplicate pending agent requests.

```mermaid
erDiagram
    users ||--o{ tickets : "created_by"
    users ||--o{ tickets : "assigned_to nullable"
    users ||--o{ refresh_tokens : "user_id CASCADE"
    users ||--o{ password_reset_tokens : "user_id CASCADE"
    users ||--o{ agent_requests : "user_id CASCADE"
    users ||--o{ notifications : "recipient_id CASCADE"
    users ||--o{ ticket_comments : "author_id"
    users ||--o{ ticket_audit_logs : "actor_id"
    users ||--o{ ticket_attachments : "uploaded_by RESTRICT"

    tickets ||--o{ ticket_comments : "ticket_id CASCADE"
    tickets ||--o{ ticket_audit_logs : "ticket_id RESTRICT"
    tickets ||--o{ ticket_attachments : "ticket_id RESTRICT"
    tickets ||--o{ notifications : "ticket_id SET NULL"

    users {
        bigint id PK
        varchar name
        varchar email UK
        varchar password
        varchar role "CHECK: CUSTOMER | AGENT | ADMIN"
    }
    tickets {
        bigint id PK
        bigint created_by FK
        bigint assigned_to FK
        varchar title
        text description
        varchar status "DEFAULT OPEN"
        varchar category "6 enum values or NULL"
        varchar priority "LOW | MEDIUM | HIGH | URGENT"
        timestamp deleted_at "Soft delete"
    }
    refresh_tokens {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        varchar token_family "UUID indexed"
        varchar replaced_by_token_hash
        timestamp revoked_at
        timestamp expires_at
    }
    password_reset_tokens {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        timestamp expires_at
        timestamp used_at
    }
    agent_requests {
        bigint id PK
        bigint user_id FK
        bigint reviewed_by FK
        varchar status "Partial UK WHERE PENDING"
        text reason
        text rejection_reason "CHK len >= 5 iff REJECTED"
    }
    notifications {
        bigint id PK
        bigint recipient_id FK
        bigint ticket_id FK
        varchar type "CHECK: 5 enum types"
        boolean is_read
    }
    ticket_comments {
        bigint id PK
        bigint ticket_id FK
        bigint author_id FK
        text content
    }
    ticket_audit_logs {
        bigint id PK
        bigint ticket_id FK
        bigint actor_id FK
        varchar action
        varchar old_value
        varchar new_value
    }
    ticket_attachments {
        bigint id PK
        bigint ticket_id FK
        bigint uploaded_by FK
        varchar original_filename
        varchar stored_filename UK
        bigint file_size "CHK 1..10MB"
    }
```

<details>
<summary><strong>Flyway Migrations (V1–V12), Indexing & Least-Privilege Runtime Role Details</strong></summary>

- **Migration History (`V1`–`V12`):** `V1` (`tickets`), `V2` (`users`), `V3` (`tickets` FKs, checks, indexes), `V4` (`ticket_comments`), `V5` (`ticket_audit_logs`), `V6` (`notifications`), `V7` (`password_reset_tokens`), `V8` (`tickets.deleted_at` soft delete + changing audit log FK to `ON DELETE RESTRICT`), `V9` (`agent_requests` + `uk_agent_requests_pending_per_user` partial unique index + rejection length check), `V10` (`refresh_tokens`), `V11` (`ticket_attachments` with `RESTRICT` FKs and `1..10485760` byte check), and `V12` (adds 5 missing FK indexes—`author_id`, `actor_id`, `ticket_id`, `reviewed_by`, `uploaded_by`—and drops 2 redundant `UNIQUE`-backed indexes).
- **Least-Privilege Role (`ai_support_app`):** Provisioned by [`scripts/01_provision_ai_support_app.sql`](scripts/01_provision_ai_support_app.sql)–[`scripts/03_verify_ai_support_app.sql`](scripts/03_verify_ai_support_app.sql). Configured with `NOSUPERUSER`, `NOINHERIT`, `NOCREATEDB`, `NOCREATEROLE`, zero `CREATE`/DDL rights, zero `flyway_schema_history` rights, zero sequence grants, `SELECT`/`INSERT`-only grants on `ticket_audit_logs` and `ticket_comments`, and explicit `EXECUTE` permission on `pg_advisory_xact_lock(bigint)`. Schema migrations execute strictly out-of-band via `FlywayMigrationRunner` under the migration owner role.

</details>

---

## Security Architecture

- **JWT Access Tokens (`JwtConfig`, `JwtService`):** Short-lived stateless HS256 JWTs (`15`-minute / `900,000` ms TTL) signed with a mandatory >=256-bit Base64 secret and validated for exact issuer (`ai-support-platform`), valid `Role` enum claim, and numeric `sub` (`[1-9]\d*`). Stored in browser `localStorage` (`ai_support_session`) for reload persistence and multi-tab synchronization—because `localStorage` is accessible to JavaScript, **access tokens remain readable in the event of an XSS vulnerability** (React JSX output escaping acts as a UI mitigation, not a complete XSS security guarantee).
- **HttpOnly Refresh Cookies, Rotation & Family Revocation (`RefreshTokenService`):** `256`-bit `SecureRandom` refresh tokens are stored as SHA-256 hashes in PostgreSQL (`7`-day default TTL) and transmitted in `HttpOnly`, `SameSite=Lax`, `Secure` (`prod`) cookies scoped to `/api/auth`. Rotation enforces a `User` -> `Family` -> `Row` lock order; concurrent refreshes within a `5`-second grace window receive `409 TOKEN_ALREADY_ROTATED` (`TokenAlreadyRotatedException`), while reuse outside that window revokes the entire `token_family` and clears the cookie (`max-age=0`).
- **CORS, Origin Validation & Cookie CSRF Controls:** `SecurityConfig` requires explicit origin lists (rejecting `*` or blank entries) and disables Spring CSRF tokens for stateless Bearer APIs. To mitigate cross-site request forgery on cookie-authenticated endpoints (`/api/auth/refresh-token`, `/api/auth/logout`), `AuthController` validates `Origin` (or `Referer`) headers against allowed origins, while same-origin Cloudflare Pages routing keeps `SameSite=Lax` cookies first-party.
- **Password Reset & Timing Mitigation:** `PasswordResetService` generates 32-byte `SecureRandom` tokens, stores SHA-256 hashes (`10`-minute TTL), enforces a `60`-second cooldown plus `3/15m` account limit, returns generic anti-enumeration responses, masks emails/JDBC URLs in logs, and revokes all user refresh tokens on reset. In `AuthService.login()`, missing emails run a dummy BCrypt comparison (`DUMMY_BCRYPT_HASH`) to **mitigate timing-based user enumeration**.
- **Reverse-Proxy Trust Boundary & Rate Limiting:** `ProxyAuthenticationFilter` validates `X-Proxy-Secret` in constant time (`MessageDigest.isEqual`) before `BearerTokenAuthenticationFilter` and `RateLimitingFilter`. `ClientIpResolver` trusts `X-Real-Client-IP` only when proxy-authenticated and strips ephemeral ports. Auth routes limit IP (`login` `10/60s`, `register` `5/60s`, `forgot-password` `5/60s`) and account failures (`login` `5/15m`, `forgot-password` `3/15m`), while AI routes limit both user (`20/60s`) and IP (`60/60s`).
- **Fail-Closed Startup Validation:** In `prod`, `ProductionSecurityValidator` (`ApplicationRunner`) aborts application startup with an `IllegalStateException` unless `JWT_SECRET`, non-blank `APP_PROXY_SECRET`, non-`postgres` `DB_USER`, HTTPS URLs, `cookie.secure=true`, non-`console` email, and verified R2 reconciliation flags are satisfied.

---

## Testing and Quality Assurance

- **Backend Strategy:** JUnit Jupiter `6.0.3`, Mockito, Spring MVC security/filter tests, JPA repository specification/projection tests, Flyway configuration/runner tests, and multi-threaded `@SpringBootTest` PostgreSQL `17` concurrency integration tests (`CountDownLatch` + `ExecutorService`), with JaCoCo `0.8.14` XML/HTML reporting.
- **Frontend Strategy:** Vitest `2.1.9`, React Testing Library `16.3.3`, and `jsdom` `30.1.3` testing role-scoped dashboards, customer edit guards, `NotificationBell` polling, `ThemeContext`, Axios 401 single-flight refresh & `navigator.locks` (`authRefresh.test.ts`), and Cloudflare proxy header/cookie handling (`apiProxy.test.ts`).
- **CI Workflow:** [`.github/workflows/ci.yml`](.github/workflows/ci.yml) executes parallel backend (`postgres:17` on port `5435`, Temurin Java `25`, `SPRING_PROFILES_ACTIVE=test`) and frontend (Node `24.15.0`, `npm ci`, `npm run test:run`, `npm run build`) jobs on pushes and pull requests to `main`.

### Verified Local Test Results

| Suite Scope | Passed | Skipped | Failures / Errors | Suites | Verification Source |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **Backend (`./gradlew test`)** | **792** | **2*** | **0** | **73** XML suites | `build/test-results/test/TEST-*.xml` (`794` total) |
| **Frontend (`npm run test:run`)** | **313** | **0** | **0** | **33** suites | Recorded local audit baseline (`P5.5` / `P5.6.3`)** |
| **Combined Local Totals** | **1,105** | **2** | **0** | **106** | Verified local environment reports only |

- \* **Two environment-scoped backend skips:** `LocalAttachmentStorageServiceTest` (symlink creation check skipped on Windows lacking symlink privilege) and `DatabaseAuthenticationVerificationTest` (positive TCP test skipped when optional `DB_APP_PASSWORD` is unset).
- \** **Frontend note:** `apiProxy.test.ts` is present among the `33` `.test.*` files in `frontend/src/test/`. Code coverage percentages and live GitHub Actions run status are not claimed without live workflow telemetry.

---

## Full-Stack Cloud Deployment

The **complete full-stack application** is deployed across managed cloud hosting providers, with Cloudflare Pages acting as the unified public entry point:

| Component | Hosting Platform | Active Production Configuration |
| :--- | :--- | :--- |
| **React Frontend** | Cloudflare Pages | Serves `frontend/dist/` at `https://ai-support-platform-frontend.pages.dev` (`_redirects` for SPA routing) |
| **Secure Reverse Proxy** | Cloudflare Pages Functions | `frontend/functions/api/[[catchall]].ts` proxies `/api/*` (`_routes.json`), stripping spoofed headers and injecting `X-Proxy-Secret` + `X-Real-Client-IP` |
| **Spring Boot Backend** | Render | Render Free Docker runtime (`eclipse-temurin:25-jre`, non-root `spring:spring`, `SPRING_PROFILES_ACTIVE=prod`), health check at `/api/health` |
| **PostgreSQL Database** | Neon | PostgreSQL 17 (`?sslmode=verify-full`), least-privilege `ai_support_app` runtime role, out-of-band `V1`–`V12` migrations |
| **Email Integration** | Resend HTTPS API | `ResendEmailService` over HTTPS port `443` (`MANAGEMENT_HEALTH_MAIL_ENABLED=false`, bypassing Render Free blocked SMTP ports) |

**End-to-End Request Flow:** Browser -> Cloudflare Pages (`https://ai-support-platform-frontend.pages.dev`) -> Cloudflare Pages Function (`/api/*`) injects `X-Proxy-Secret` and validated client IP -> Render Spring Boot verifies proxy secret, authenticates JWT, checks rate limit -> Services persist to Neon PostgreSQL 17 (`ai_support_app`), Render local attachment storage, rule-based classifiers (`APP_AI_PROVIDER=none`), and Resend HTTPS email. See [DEPLOYMENT.md](DEPLOYMENT.md) and [scripts/04_runtime_role_provisioning_runbook.md](scripts/04_runtime_role_provisioning_runbook.md) for full runbooks and Cloudflare R2 safeguards.

---

## Local Installation and Development

### Prerequisites
- **Java 25 OpenJDK** (`Gradle 9.7.1` wrapper included)
- **Node.js `24.15.0`** (matching `.github/workflows/ci.yml` and `jsdom` `30.1.3`) and **npm**
- **Docker** (for local PostgreSQL 17 and optional Docker Compose stack)
- *(Optional)* **Ollama** with `ollama pull qwen3:4b` (falls back to deterministic rule-based matching if omitted)

### 1. Clone Repository & Start PostgreSQL 17 (`5435`)
```bash
git clone https://github.com/debjani0202/ai-support-platform.git
cd ai-support-platform
```
```powershell
docker run -d `
  --name ai-support-postgres `
  -e POSTGRES_DB=ai_support_db `
  -e POSTGRES_USER=postgres `
  -e POSTGRES_PASSWORD=your_postgres_admin_password_here `
  -p 5435:5432 `
  postgres:17
```

### 2. Required Database Roles & Environment Variables
Local development separates `ai_support_migrator` (used by `application-dev.properties` for Flyway startup migrations) and `ai_support_app` (runtime application role provisioned via [`scripts/01_provision_ai_support_app.sql`](scripts/01_provision_ai_support_app.sql)–[`scripts/03_verify_ai_support_app.sql`](scripts/03_verify_ai_support_app.sql)). Local integration tests also expect `ai_support_test_db` and user `ai_support_test` (see `application-test.properties`). Copy [`.env.example`](.env.example) to `.env` (git-ignored) and set placeholder variables in your shell:

```powershell
$env:DB_APP_USER = "ai_support_app"
$env:DB_APP_PASSWORD = "your_app_role_password_here"
$env:DB_MIGRATOR_USER = "ai_support_migrator"
$env:DB_MIGRATOR_PASSWORD = "your_migrator_role_password_here"
$env:TEST_DB_PASSWORD = "your_test_db_password_here"

# Generate a random 256-bit Base64 JWT secret
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
```

### 3. Run Backend (Repository Root)
Run from `ai-support-platform/` (activates `dev` profile on port `8080`):
```powershell
.\gradlew.bat bootRun
```

### 4. Run Frontend (Frontend Directory)
Open a separate terminal in `ai-support-platform/frontend/` (proxies `/api/*` to `localhost:8080` on port `5173`):
```powershell
npm ci
npm run dev
```

### 5. Alternative: Docker Compose (Repository Root)
Run from `ai-support-platform/` to start the containerized backend (`docker` profile validating schema via `Flyway::validate`) and PostgreSQL bound strictly to `127.0.0.1:5435`:
```powershell
docker compose up -d --build
```

### 6. Run Automated Tests
Backend suite (run from `ai-support-platform/`):
```powershell
.\gradlew.bat test
```

Frontend suite and production bundle check (run from `ai-support-platform/frontend/`):
```powershell
npm run test:run
npm run build
```

---

## API Reference

The backend exposes **40** REST API mappings across authentication, tickets, comments, attachments, notifications, audit logs, users, agent requests, AI preview/health, and service health (auto-managed between `AUTO_ENDPOINTS` markers by `./gradlew updateReadme`):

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

## Project Structure

```text
ai-support-platform/
├── .github/workflows/ci.yml        # GitHub Actions CI (Java 25 + Postgres 17, Node 24.15.0)
├── .githooks/pre-commit            # Auto-runs ./gradlew updateReadme before commits
├── src/main/java/com/supportai/    # 139 backend Java files (feature-first modular packages)
├── src/main/resources/
│   ├── application*.properties     # Base (none), dev, docker, and hardened prod profiles
│   └── db/migration/               # Flyway V1–V12 SQL schema migrations
├── src/test/java/com/supportai/    # 68 Java unit, slice, security & concurrency test classes
├── scripts/                        # PostgreSQL least-privilege provisioning & verification SQL
├── frontend/
│   ├── functions/api/[[catchall]].ts # Cloudflare Pages Functions same-origin reverse proxy
│   ├── src/                        # React 18 TypeScript SPA, contexts, Axios interceptors, UI
│   └── src/test/                   # Vitest + React Testing Library test suites
├── Dockerfile                      # Multi-stage Java 25 JRE non-root container
├── docker-compose.yml              # Loopback-isolated Postgres 17 + docker-profile app
├── DEPLOYMENT.md                   # Production deployment & R2 safeguards guide
└── .env.example                    # Placeholder environment template
```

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

## Current Limitations

- **Render Free Cold-Start Latency:** Render Free spins down inactive containers after idle periods, so the first request after inactivity incurs container cold-start latency.
- **Single-Instance In-Memory Rate Limiting:** `RateLimitRegistry` and `AtomicGlobalFallbackLimiter` reside in JVM memory and assume a single backend instance rather than shared distributed limits.
- **Ephemeral Production Attachment Storage:** Render currently runs with `APP_ATTACHMENTS_STORAGE_PROVIDER=local`; Render's local container filesystem is ephemeral and does **not** guarantee attachment persistence across container restarts, sleeps, or redeployments (while database metadata persists in Neon PostgreSQL).
- **Cloudflare R2 Implemented but Inactive:** `R2AttachmentStorageService`, `R2ClientConfig`, and `R2OrphanReconciliationService` are implemented and unit-tested, awaiting production bucket credentials.
- **Local Ollama Only (`APP_AI_PROVIDER=none` in Prod):** Production executes deterministic rule-based matching only (`GET /api/ai/health` returns `503` when `AiHealthService` is disabled); cloud LLM integration is pending.
- **Live Production Email Verification Pending:** `ResendEmailService` (HTTPS port `443`) is wired and unit-tested, awaiting a verified sender domain in `RESEND_FROM_ADDRESS` for live recipient delivery verification.
- **Live Remote CI & Deployment Telemetry Unavailable:** Test figures reflect local execution reports; live remote GitHub Actions run statuses, code-coverage percentages, and live Resend/Render runtime metrics are not automatically verified from repository files alone.

---

## Future Improvements

- **Distributed Rate Limiting:** Externalize `RateLimitRegistry` to Redis atomic Lua sliding-window scripts (`ZSET`) to support multi-replica scaling.
- **Persistent Object Storage Activation:** Activate the implemented Cloudflare R2 provider in production with dedicated bucket credentials and verified orphan reconciliation.
- **Distributed Locking:** Add `ShedLock` (`shedlock-provider-jdbc-template`) around `R2OrphanReconciliationService` for multi-instance safety.
- **Real-Time Notifications:** Upgrade 30-second notification polling (`NotificationBell`) to Server-Sent Events (SSE) or WebSockets.
- **Query & Observability Enhancements:** Add `@EntityGraph` to comment, audit-log, and agent-request queries alongside OpenTelemetry tracing and Prometheus metrics.
- **Optional Cloud AI & Load Testing:** Wire a cloud LLM classifier behind existing SPI interfaces and conduct k6/JMeter load benchmarking.

---

## Project Status

Active development — core backend security, database schema, rate limiting, and full-stack deployment integration are implemented and verified locally, while production Cloudflare R2 storage activation, verified Resend domain delivery, and optional cloud AI inference remain pending.
