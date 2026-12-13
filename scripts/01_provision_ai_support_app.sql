-- =============================================================================
-- SCRIPT: 01_provision_ai_support_app.sql
-- PURPOSE: Provision ai_support_app role and table grants in NOLOGIN state.
-- EXECUTED BY: ai_support_db_owner
-- DATABASE: ai_support_db
-- COMPATIBILITY: PostgreSQL 17 SQL and PL/pgSQL (Runs in psql or Neon SQL Editor)
-- NOTE: Do not include psql meta-commands (\set, \password) in this SQL file.
-- =============================================================================

BEGIN;

-- -----------------------------------------------------------------------------
-- Step 1: Fail-Closed Pre-Check (Abort immediately if role already exists)
-- -----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN
        RAISE EXCEPTION 'FATAL: Role "ai_support_app" already exists. Provisioning aborted immediately.';
    END IF;
END $$;

-- -----------------------------------------------------------------------------
-- Step 2: Create Role in Non-Connectable State (NOLOGIN, NOINHERIT)
-- -----------------------------------------------------------------------------
CREATE ROLE ai_support_app WITH
    NOLOGIN
    NOSUPERUSER
    NOCREATEDB
    NOCREATEROLE
    NOREPLICATION
    NOBYPASSRLS
    NOINHERIT
    CONNECTION LIMIT -1;

-- -----------------------------------------------------------------------------
-- Step 3: Database CONNECT & Schema USAGE
-- -----------------------------------------------------------------------------
GRANT CONNECT ON DATABASE ai_support_db TO ai_support_app;
GRANT USAGE ON SCHEMA public TO ai_support_app;

-- -----------------------------------------------------------------------------
-- Step 4: Explicit Least-Privilege Table Grants
-- -----------------------------------------------------------------------------

-- 1. tickets: Soft-delete architecture (hard DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.tickets TO ai_support_app;

-- 2. users: Profile & auth management (hard DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.users TO ai_support_app;

-- 3. notifications: Read/unread feed (hard DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.notifications TO ai_support_app;

-- 4. agent_requests: Promotion request workflow (hard DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.agent_requests TO ai_support_app;

-- 5. ticket_comments: Immutable discussion thread (UPDATE/DELETE prohibited)
GRANT SELECT, INSERT ON TABLE public.ticket_comments TO ai_support_app;

-- 6. ticket_audit_logs: Compliance audit trail (Strictly append-only)
GRANT SELECT, INSERT ON TABLE public.ticket_audit_logs TO ai_support_app;

-- 7. ticket_attachments: Metadata upload and deletion (immutable once stored)
GRANT SELECT, INSERT, DELETE ON TABLE public.ticket_attachments TO ai_support_app;

-- 8. password_reset_tokens: Ephemeral reset token lifecycle (invalidation via UPDATE; DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.password_reset_tokens TO ai_support_app;

-- 9. refresh_tokens: Session token lifecycle (revocation/rotation via UPDATE; DELETE prohibited)
GRANT SELECT, INSERT, UPDATE ON TABLE public.refresh_tokens TO ai_support_app;

-- Note: public.flyway_schema_history receives ZERO grants.

COMMIT;
