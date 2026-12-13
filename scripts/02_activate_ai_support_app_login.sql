-- =============================================================================
-- SCRIPT: 02_activate_ai_support_app_login.sql
-- PURPOSE: Enable LOGIN for ai_support_app after password has been set.
-- PREREQUISITE: Password MUST have been assigned first via interactive psql
--               (\password ai_support_app) while the role was in NOLOGIN state.
-- WARNING: Do NOT execute this script until interactive password setup has
--          completed successfully without errors.
-- EXECUTED BY: ai_support_db_owner
-- DATABASE: ai_support_db
-- COMPATIBILITY: Standard PostgreSQL 17 SQL (Runs in psql or Neon SQL Editor)
-- =============================================================================

ALTER ROLE ai_support_app WITH LOGIN;
