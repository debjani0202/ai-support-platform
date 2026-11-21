-- Migration: V12__add_missing_foreign_key_indexes_and_remove_redundant_indexes.sql
-- Description: Add missing indexes on foreign key columns and drop redundant duplicate indexes.

-- 1. Add missing foreign-key indexes
CREATE INDEX IF NOT EXISTS idx_ticket_comments_author_id
    ON ticket_comments (author_id);

CREATE INDEX IF NOT EXISTS idx_ticket_audit_logs_actor_id
    ON ticket_audit_logs (actor_id);

CREATE INDEX IF NOT EXISTS idx_notifications_ticket_id
    ON notifications (ticket_id);

CREATE INDEX IF NOT EXISTS idx_agent_requests_reviewed_by
    ON agent_requests (reviewed_by);

CREATE INDEX IF NOT EXISTS idx_ticket_attachments_uploaded_by
    ON ticket_attachments (uploaded_by);

-- 2. Remove redundant indexes that duplicate unique constraint backing indexes
DROP INDEX IF EXISTS idx_users_email;

DROP INDEX IF EXISTS idx_password_reset_token_hash;
