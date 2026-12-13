-- =============================================================================
-- SCRIPT: 03_verify_ai_support_app.sql
-- PURPOSE: Exhaustive read-only verification of ai_support_app configuration.
-- EXECUTED BY: ai_support_db_owner
-- DATABASE: ai_support_db
-- COMPATIBILITY: Standard PostgreSQL 17 SQL (Runs in psql or Neon SQL Editor)
-- NOTE: Do not include psql meta-commands in this SQL file.
-- =============================================================================

-- =============================================================================
-- CHECK 1: Role Existence, Attributes & Security Flags
-- =============================================================================
SELECT
    COALESCE(rolname, 'MISSING') AS rolname,
    rolcanlogin, rolsuper, rolinherit, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls, rolconnlimit,
    CASE
        WHEN rolname IS NULL THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN rolcanlogin = true AND rolsuper = false AND rolinherit = false
         AND rolcreatedb = false AND rolcreaterole = false AND rolreplication = false
         AND rolbypassrls = false AND rolconnlimit = -1
        THEN 'PASS'
        ELSE 'FAIL: ATTRIBUTE_MISMATCH'
    END AS result
FROM (SELECT 1) dummy
LEFT JOIN pg_roles ON rolname = 'ai_support_app';

-- =============================================================================
-- CHECK 2: Role Memberships & Inheritance Traversal (Recursive CTE)
-- Upward traversal: ai_support_app -> parent roles -> ancestor roles
-- =============================================================================
WITH RECURSIVE member_tree AS (
    SELECT
        m.roleid,
        m.member,
        m.admin_option,
        m.inherit_option,
        m.set_option,
        1 AS depth
    FROM pg_auth_members m
    JOIN pg_roles r ON r.oid = m.member
    WHERE r.rolname = 'ai_support_app'

    UNION ALL

    SELECT
        m.roleid,
        m.member,
        m.admin_option,
        m.inherit_option,
        m.set_option,
        mt.depth + 1
    FROM pg_auth_members m
    JOIN member_tree mt ON mt.roleid = m.member
)
SELECT
    COALESCE(parent.rolname, 'NONE') AS granted_role,
    mt.depth,
    mt.admin_option,
    mt.inherit_option,
    mt.set_option,
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN parent.rolname IS NULL THEN 'PASS'
        ELSE 'FAIL: UNEXPECTED_ROLE_MEMBERSHIP'
    END AS result
FROM (SELECT 1) dummy
LEFT JOIN member_tree mt ON true
LEFT JOIN pg_roles parent ON parent.oid = mt.roleid;

-- =============================================================================
-- CHECK 3: Database CONNECT and Public Schema USAGE
-- =============================================================================
SELECT
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN has_database_privilege('ai_support_app', 'ai_support_db', 'CONNECT') = true
         AND has_schema_privilege('ai_support_app', 'public', 'USAGE') = true
        THEN 'PASS'
        ELSE 'FAIL: DB_OR_SCHEMA_USAGE_DENIED'
    END AS result,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN has_database_privilege('ai_support_app', 'ai_support_db', 'CONNECT') ELSE NULL END AS can_connect_db,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN has_schema_privilege('ai_support_app', 'public', 'USAGE') ELSE NULL END AS can_use_public_schema;

-- =============================================================================
-- CHECK 4A: Table Completeness Audit (Exact 10 Expected Public Tables)
-- =============================================================================
WITH expected_tables(tablename) AS (
    VALUES
        ('agent_requests'), ('flyway_schema_history'), ('notifications'),
        ('password_reset_tokens'), ('refresh_tokens'), ('ticket_attachments'),
        ('ticket_audit_logs'), ('ticket_comments'), ('tickets'), ('users')
),
actual_tables AS (
    SELECT tablename FROM pg_tables WHERE schemaname = 'public'
),
missing_tables AS (
    SELECT tablename FROM expected_tables EXCEPT SELECT tablename FROM actual_tables
),
extra_tables AS (
    SELECT tablename FROM actual_tables EXCEPT SELECT tablename FROM expected_tables
)
SELECT
    (SELECT COUNT(*) FROM actual_tables) AS actual_count,
    (SELECT COUNT(*) FROM missing_tables) AS missing_count,
    (SELECT COUNT(*) FROM extra_tables) AS extra_count,
    CASE
        WHEN (SELECT COUNT(*) FROM missing_tables) = 0 AND (SELECT COUNT(*) FROM extra_tables) = 0 AND (SELECT COUNT(*) FROM actual_tables) = 10
        THEN 'PASS'
        ELSE 'FAIL: TABLE_SET_MISMATCH'
    END AS result;

-- =============================================================================
-- CHECK 4B: Exhaustive Table Privilege Audit (All 7 Actions Across All Tables)
-- Returns FAIL: ROLE_DOES_NOT_EXIST if role is absent.
-- Returns FAIL: TABLE_SET_MISMATCH if no public tables exist.
-- Otherwise evaluates all 7 actions per table against least-privilege baseline.
-- =============================================================================
WITH role_guard AS (
    SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') AS role_exists
),
table_list AS (
    SELECT tablename FROM pg_tables WHERE schemaname = 'public'
),
table_count AS (
    SELECT COUNT(*) AS total_tables FROM table_list
),
raw_eval AS (
    SELECT
        t.tablename,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'SELECT') ELSE false END AS sel,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'INSERT') ELSE false END AS ins,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'UPDATE') ELSE false END AS upd,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'DELETE') ELSE false END AS del,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'TRUNCATE') ELSE false END AS trunc,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'REFERENCES') ELSE false END AS ref,
        CASE WHEN rg.role_exists THEN has_table_privilege('ai_support_app', 'public.' || quote_ident(t.tablename), 'TRIGGER') ELSE false END AS trig
    FROM table_list t
    CROSS JOIN role_guard rg
)
SELECT
    COALESCE(re.tablename, 'NONE') AS tablename,
    re.sel, re.ins, re.upd, re.del, re.trunc, re.ref, re.trig,
    CASE
        WHEN NOT rg.role_exists THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN tc.total_tables = 0 THEN 'FAIL: TABLE_SET_MISMATCH'
        WHEN re.tablename = 'flyway_schema_history' THEN
            CASE WHEN NOT (re.sel OR re.ins OR re.upd OR re.del OR re.trunc OR re.ref OR re.trig) THEN 'PASS' ELSE 'FAIL: HISTORY_EXPOSED' END
        WHEN re.tablename IN ('ticket_audit_logs', 'ticket_comments') THEN
            CASE WHEN re.sel AND re.ins AND NOT (re.upd OR re.del OR re.trunc OR re.ref OR re.trig) THEN 'PASS' ELSE 'FAIL: AUDIT_OR_COMMENT_OVERPRIVILEGED' END
        WHEN re.tablename = 'ticket_attachments' THEN
            CASE WHEN re.sel AND re.ins AND re.del AND NOT (re.upd OR re.trunc OR re.ref OR re.trig) THEN 'PASS' ELSE 'FAIL: ATTACHMENT_PRIVILEGE_MISMATCH' END
        WHEN re.tablename IN ('password_reset_tokens', 'refresh_tokens') THEN
            CASE WHEN re.sel AND re.ins AND re.upd AND NOT (re.del OR re.trunc OR re.ref OR re.trig) THEN 'PASS' ELSE 'FAIL: TOKEN_PRIVILEGE_MISMATCH' END
        WHEN re.tablename IN ('tickets', 'users', 'notifications', 'agent_requests') THEN
            CASE WHEN re.sel AND re.ins AND re.upd AND NOT (re.del OR re.trunc OR re.ref OR re.trig) THEN 'PASS' ELSE 'FAIL: DOMAIN_PRIVILEGE_MISMATCH' END
        ELSE 'FAIL: UNRECOGNIZED_TABLE'
    END AS result
FROM (SELECT 1) dummy
CROSS JOIN role_guard rg
CROSS JOIN table_count tc
LEFT JOIN raw_eval re ON tc.total_tables > 0
ORDER BY tablename;

-- =============================================================================
-- CHECK 5A: Direct Sequence Grants (Native Catalog ACL Audit)
-- =============================================================================
WITH role_guard AS (
    SELECT oid AS role_oid FROM pg_roles WHERE rolname = 'ai_support_app'
),
direct_sequence_grants AS (
    SELECT
        c.relname AS sequence_name,
        CASE
            WHEN a.grantee = 0 THEN 'PUBLIC'
            ELSE grantee_role.rolname
        END AS grantee,
        a.privilege_type
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    CROSS JOIN LATERAL aclexplode(COALESCE(c.relacl, acldefault('s', c.relowner))) a
    LEFT JOIN pg_roles grantee_role ON grantee_role.oid = a.grantee
    CROSS JOIN role_guard rg
    WHERE n.nspname = 'public'
      AND c.relkind = 'S'
      AND (a.grantee = rg.role_oid OR a.grantee = 0)
)
SELECT
    COALESCE(dsg.sequence_name, 'NONE') AS sequence_name,
    COALESCE(dsg.grantee, 'NONE') AS grantee,
    COALESCE(dsg.privilege_type, 'NONE') AS privilege_type,
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM role_guard) THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN dsg.sequence_name IS NULL THEN 'PASS'
        ELSE 'FAIL: DIRECT_SEQUENCE_GRANT_FOUND'
    END AS result
FROM (SELECT 1) dummy
LEFT JOIN direct_sequence_grants dsg ON true
ORDER BY sequence_name, grantee, privilege_type;

-- =============================================================================
-- CHECK 5B: Sequence Completeness & Effective Access Audit
-- Returns FAIL: ROLE_DOES_NOT_EXIST if role is absent.
-- Returns FAIL: SEQUENCE_SET_MISMATCH if sequences missing/added/empty.
-- Otherwise verifies that effective USAGE, SELECT, and UPDATE are false.
-- =============================================================================
WITH expected_sequences(seqname) AS (
    VALUES
        ('agent_requests_id_seq'),
        ('notifications_id_seq'),
        ('password_reset_tokens_id_seq'),
        ('refresh_tokens_id_seq'),
        ('ticket_attachments_id_seq'),
        ('ticket_audit_logs_id_seq'),
        ('ticket_comments_id_seq'),
        ('tickets_id_seq'),
        ('users_id_seq')
),
actual_sequences AS (
    SELECT c.relname AS seqname
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = 'public' AND c.relkind = 'S'
),
sequence_set_check AS (
    SELECT
        (SELECT COUNT(*) FROM actual_sequences) AS actual_count,
        (SELECT COUNT(*) FROM (SELECT seqname FROM expected_sequences EXCEPT SELECT seqname FROM actual_sequences) m) AS missing_count,
        (SELECT COUNT(*) FROM (SELECT seqname FROM actual_sequences EXCEPT SELECT seqname FROM expected_sequences) e) AS extra_count
),
role_guard AS (
    SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') AS role_exists
),
raw_seq_eval AS (
    SELECT
        a.seqname,
        CASE WHEN rg.role_exists THEN has_sequence_privilege('ai_support_app', 'public.' || quote_ident(a.seqname), 'USAGE') ELSE false END AS can_usage,
        CASE WHEN rg.role_exists THEN has_sequence_privilege('ai_support_app', 'public.' || quote_ident(a.seqname), 'SELECT') ELSE false END AS can_select,
        CASE WHEN rg.role_exists THEN has_sequence_privilege('ai_support_app', 'public.' || quote_ident(a.seqname), 'UPDATE') ELSE false END AS can_update
    FROM actual_sequences a
    CROSS JOIN role_guard rg
)
SELECT
    COALESCE(rse.seqname, 'NONE') AS sequence_name,
    rse.can_usage,
    rse.can_select,
    rse.can_update,
    CASE
        WHEN NOT rg.role_exists THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN ssc.actual_count = 0 OR ssc.missing_count > 0 OR ssc.extra_count > 0 OR ssc.actual_count != 9
            THEN 'FAIL: SEQUENCE_SET_MISMATCH'
        WHEN rse.can_usage = false AND rse.can_select = false AND rse.can_update = false
            THEN 'PASS'
        ELSE 'FAIL: EFFECTIVE_SEQUENCE_ACCESS_EXISTS'
    END AS result
FROM (SELECT 1) dummy
CROSS JOIN role_guard rg
CROSS JOIN sequence_set_check ssc
LEFT JOIN raw_seq_eval rse ON ssc.actual_count > 0
ORDER BY sequence_name;

-- =============================================================================
-- CHECK 6: Native Catalog Schema ACL & Privilege Audit
-- Evaluates PUBLIC CREATE, PUBLIC USAGE, ai_support_app CREATE, ai_support_app USAGE.
-- =============================================================================
WITH public_schema_acl AS (
    SELECT a.grantee, a.privilege_type
    FROM pg_namespace n
    CROSS JOIN LATERAL aclexplode(COALESCE(n.nspacl, acldefault('n', n.nspowner))) a
    WHERE n.nspname = 'public'
),
acl_summary AS (
    SELECT
        EXISTS (SELECT 1 FROM public_schema_acl WHERE grantee = 0 AND privilege_type = 'CREATE') AS public_has_create,
        EXISTS (SELECT 1 FROM public_schema_acl WHERE grantee = 0 AND privilege_type = 'USAGE') AS public_has_usage
)
SELECT
    s.public_has_create,
    s.public_has_usage,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN has_schema_privilege('ai_support_app', 'public', 'CREATE') ELSE NULL END AS app_has_create,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN has_schema_privilege('ai_support_app', 'public', 'USAGE') ELSE NULL END AS app_has_usage,
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN s.public_has_create = false
         AND s.public_has_usage = true
         AND has_schema_privilege('ai_support_app', 'public', 'CREATE') = false
         AND has_schema_privilege('ai_support_app', 'public', 'USAGE') = true
        THEN 'PASS'
        ELSE 'FAIL: SCHEMA_PRIVILEGE_VIOLATION'
    END AS result
FROM acl_summary s;

-- =============================================================================
-- CHECK 7: Advisory Lock Execution Verification
-- Verifies that UserService.java can execute pg_advisory_xact_lock(bigint).
-- Fully guarded against missing-role catalog exceptions.
-- =============================================================================
WITH role_guard AS (
    SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') AS role_exists
)
SELECT
    'pg_advisory_xact_lock(bigint)' AS routine_name,
    CASE
        WHEN rg.role_exists THEN has_function_privilege('ai_support_app', 'pg_advisory_xact_lock(bigint)', 'EXECUTE')
        ELSE NULL
    END AS can_execute,
    CASE
        WHEN NOT rg.role_exists THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN has_function_privilege('ai_support_app', 'pg_advisory_xact_lock(bigint)', 'EXECUTE') = true
        THEN 'PASS'
        ELSE 'FAIL: ADVISORY_LOCK_EXECUTE_DENIED'
    END AS result
FROM role_guard rg;

-- =============================================================================
-- CHECK 8: Default Privileges Inspection (pg_default_acl)
-- =============================================================================
WITH target_default_acls AS (
    SELECT
        d.defaclobjtype,
        r.rolname AS target_owner,
        COALESCE(grantee.rolname, 'PUBLIC') AS grantee_name,
        a.privilege_type
    FROM pg_default_acl d
    JOIN pg_roles r ON r.oid = d.defaclrole
    CROSS JOIN LATERAL aclexplode(d.defaclacl) a
    LEFT JOIN pg_roles grantee ON grantee.oid = a.grantee
    WHERE (d.defaclnamespace = 'public'::regnamespace OR d.defaclnamespace = 0)
      AND (
          grantee.rolname = 'ai_support_app'
          OR (a.grantee = 0 AND d.defaclobjtype IN ('r', 'S'))
      )
)
SELECT
    COALESCE(grantee_name, 'NONE') AS grantee,
    COALESCE(privilege_type, 'NONE') AS privilege_type,
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN grantee_name IS NULL THEN 'PASS'
        ELSE 'FAIL: UNEXPECTED_DEFAULT_ACL_ENTRY'
    END AS result
FROM (SELECT 1) dummy
LEFT JOIN target_default_acls ON true;

-- =============================================================================
-- CHECK 9: Comprehensive Object Ownership Audit
-- =============================================================================
WITH owned_objects AS (
    SELECT 'relation' AS object_type, c.relname AS object_name
    FROM pg_class c JOIN pg_roles r ON r.oid = c.relowner WHERE r.rolname = 'ai_support_app'
    UNION ALL
    SELECT 'schema' AS object_type, n.nspname AS object_name
    FROM pg_namespace n JOIN pg_roles r ON r.oid = n.nspowner WHERE r.rolname = 'ai_support_app'
    UNION ALL
    SELECT 'routine' AS object_type, p.proname AS object_name
    FROM pg_proc p JOIN pg_roles r ON r.oid = p.proowner WHERE r.rolname = 'ai_support_app'
    UNION ALL
    SELECT 'type' AS object_type, t.typname AS object_name
    FROM pg_type t JOIN pg_roles r ON r.oid = t.typowner WHERE r.rolname = 'ai_support_app'
    UNION ALL
    SELECT 'largeobject' AS object_type, lo.lomowner::text AS object_name
    FROM pg_largeobject_metadata lo JOIN pg_roles r ON r.oid = lo.lomowner WHERE r.rolname = 'ai_support_app'
)
SELECT
    COALESCE(object_type, 'NONE') AS object_type,
    COALESCE(object_name, 'NONE') AS object_name,
    CASE
        WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ai_support_app') THEN 'FAIL: ROLE_DOES_NOT_EXIST'
        WHEN object_type IS NULL THEN 'PASS'
        ELSE 'FAIL: AI_SUPPORT_APP_OWNS_OBJECTS'
    END AS result
FROM (SELECT 1) dummy
LEFT JOIN owned_objects ON true;
