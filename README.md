
# AI Support Ticket Management Platform

A backend-focused support ticket management platform built with Java 25 and Spring Boot 4.1.1.

The project focuses on secure authentication, ticket management, database persistence, validation, and automated testing.

## Technology Stack

<!-- AUTO:START -->

### Project Structure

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

### Gradle Dependencies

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
- `implementation(platform("software.amazon.awssdk:bom:2.29.52"))`
- `implementation("software.amazon.awssdk:s3")`

### Discovered API Endpoints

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

### Test Results

**Available test report totals:** 729 tests, 0 failures, 0 errors, 1 skipped. These counts do not establish whether the latest test run passed.
<!-- AUTO:END -->

## Project Overview

AI Support Ticket Management Platform is a backend application built with Java and Spring Boot. It provides REST APIs for managing support tickets, authenticating users, enforcing access permissions, and tracking ticket activity.

### Core Features

- User registration and login with JWT-based authentication.
- Role-based authorization for customers, agents, and administrators.
- Ticket creation, retrieval, updates, deletion, and assignment.
- Ticket classification using a locally configured Ollama model.
- Ticket comments and notifications.
- Audit logs for supported ticket events.
- PostgreSQL persistence with Flyway database migrations.
- Request validation and centralized exception handling.
- Automated tests using JUnit and Spring Boot testing support.
- Application health monitoring with Spring Boot Actuator.
- JaCoCo test coverage reports.

## Architecture

The application uses a layered backend architecture:

- **Controller layer:** Exposes REST endpoints and handles HTTP requests.
- **Service layer:** Implements business rules, ticket workflows, and authorization checks.
- **Repository layer:** Uses Spring Data JPA to access persisted data.
- **Entity layer:** Represents database-backed domain objects.
- **DTO layer:** Defines request and response structures.
- **Security layer:** Handles authentication, JWT processing, and access control.
- **Database migration layer:** Uses Flyway to version and apply schema changes.

## Technology Stack

- **Language:** Java 25
- **Framework:** Spring Boot 4.1.1
- **Build tool:** Gradle Kotlin DSL, using the included Gradle wrapper
- **Database:** PostgreSQL 17
- **Persistence:** Spring Data JPA and Hibernate
- **Migrations:** Flyway
- **Authentication:** JWT and Spring Security
- **Local AI:** Ollama with the configured `qwen3:4b` model
- **Testing and coverage:** JUnit, Spring Boot testing support, and JaCoCo
- **Containerization:** Docker

## Prerequisites

Install or configure the following before running the application:

- Java 25.
- Git.
- Docker Desktop with Docker Engine running.
- PowerShell on Windows.
- Ollama and the `qwen3:4b` model if you want to use local AI classification.

Verify the Java installation and Docker availability:

```powershell
java -version
.\gradlew.bat --version
docker --version
docker info
```

Run Gradle commands from the project root. The included Gradle wrapper selects the project's configured Gradle version.

## Run Locally

### 1. Configure the database

The current application configuration expects PostgreSQL at:

- Host: `localhost`
- Port: `5434`
- Database: `ai_support_db`
- Username: `postgres`

If you already have the project's PostgreSQL container running, keep using it. Check its status:

```powershell
docker ps --filter "name=ai-support-postgres"
```

For a new local database, choose a password and start PostgreSQL 17:

```powershell
$env:DB_PASSWORD = Read-Host "Enter a PostgreSQL password"

docker run -d `
    --name ai-support-postgres `
    -e POSTGRES_DB=ai_support_db `
    -e POSTGRES_USER=postgres `
    -e "POSTGRES_PASSWORD=$env:DB_PASSWORD" `
    -p 5434:5432 `
    postgres:17
```

If Docker reports that the container name is already in use, inspect the existing container instead of creating another one.

### 2. Configure application secrets

The application reads the database password from `DB_PASSWORD` and the JWT signing secret from `JWT_SECRET`. Never commit real credentials or signing secrets to Git.

On the original development machine, the local secret loader is located at:

```powershell
"$env:LOCALAPPDATA\AiSupportPlatform\Load-Secrets.ps1"
```

Load your existing local secrets into the current PowerShell session:

```powershell
. "$env:LOCALAPPDATA\AiSupportPlatform\Load-Secrets.ps1"
```

For a fresh clone or another computer, configure your own `DB_PASSWORD` and a strong, private `JWT_SECRET` in the environment before starting the application. The database password must match the password configured for PostgreSQL.

### 3. Start the application

From the project root, with the database running and secrets loaded:

```powershell
.\gradlew.bat bootRun
```

Keep this terminal open while the application is running.

### 4. Check application health

In a second PowerShell terminal, check the health endpoints:

```powershell
Invoke-RestMethod http://localhost:8080/api/health
Invoke-RestMethod http://localhost:8080/actuator/health
```

The application should report a healthy status when it has started successfully and its required dependencies are available.

### 5. Run automated tests

From the project root:

```powershell
.\gradlew.bat test
```

Generate a build and coverage reports with:

```powershell
.\gradlew.bat build
```

The JaCoCo HTML report is normally available at:

```text
build/reports/jacoco/test/html/index.html
```

Test results are available under:

```text
build/reports/tests/test/index.html
```

## Run with Docker Compose

To run the entire application stack (PostgreSQL 17 and Spring Boot) using Docker Compose:

### 1. Configure required environment variables

In PowerShell, ensure your database password and JWT secret are configured in the current session:

```powershell

# Enter the database password
$securePassword = Read-Host "Database password" -AsSecureString
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new("", $securePassword).Password

# Generate a secure JWT secret
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 32
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
Remove-Variable bytes, rng, securePassword
```

> **Security & Network Isolation Note:** The Compose PostgreSQL service is published exclusively on the host loopback interface at `127.0.0.1:${POSTGRES_PORT:-5435}:5432` (defaulting to host port `5435`) to prevent database exposure across external network interfaces (LAN/WAN) while avoiding port collisions with any standalone container on port `5434`. Local tools and host tests connect through `127.0.0.1:5435` or `localhost:5435`. The containerized backend application continues to connect through internal Docker DNS at `postgres:5432` on the private `ai-support-network` bridge. You can customize the published host port by setting `$env:POSTGRES_PORT`.

### 2. Build and start the services

```powershell
docker compose up -d --build
```

Docker Compose builds the multi-stage Spring Boot image using Java 25, starts the PostgreSQL database, waits for the database health check (`pg_isready`) to succeed, and then starts the Spring Boot backend with Flyway applying all pending migrations.

### 3. Verify health and inspect logs

```powershell
# Check application health
Invoke-RestMethod http://localhost:8080/api/health
Invoke-RestMethod http://localhost:8080/actuator/health

# View live container logs
docker compose logs -f app
```

### 4. Stop the services

```powershell
docker compose down
```

> **Caution:** Do not use `docker compose down -v` unless you explicitly intend to delete the persistent PostgreSQL volume (`postgres_data`).

## Update Generated Documentation

Regenerate the automatically maintained README section with:

```powershell
.\gradlew.bat updateReadme
```

The Gradle task generates project structure, dependency information, discovered API endpoints, and test-result summaries between the `AUTO:START` and `AUTO:END` markers.

Edit the manual sections outside those markers. The generated test totals describe the available test reports and should not, by themselves, be treated as proof that the latest test run passed.

## Project Status

Under active development.