CREATE TABLE departments (
    id CHAR(36) NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_departments_code (code),
    CONSTRAINT ck_departments_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE users (
    id CHAR(36) NOT NULL,
    username VARCHAR(64) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    email VARCHAR(190) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    department_id CHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    token_version INT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    last_login_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    UNIQUE KEY uk_users_email (email),
    KEY idx_users_department_status (department_id, status),
    CONSTRAINT fk_users_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE roles (
    id CHAR(36) NOT NULL,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) NULL,
    built_in BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_roles_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE permissions (
    id CHAR(36) NOT NULL,
    code VARCHAR(100) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_permissions_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_roles (
    user_id CHAR(36) NOT NULL,
    role_id CHAR(36) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE role_permissions (
    role_id CHAR(36) NOT NULL,
    permission_id CHAR(36) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles (id),
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE refresh_sessions (
    id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    family_id CHAR(36) NOT NULL,
    token_hash CHAR(64) NOT NULL,
    replaced_by_id CHAR(36) NULL,
    issued_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    revoked_at DATETIME(3) NULL,
    revoke_reason VARCHAR(50) NULL,
    created_ip_hash CHAR(64) NULL,
    user_agent_hash CHAR(64) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_sessions_token_hash (token_hash),
    KEY idx_refresh_sessions_user_expiry (user_id, expires_at),
    KEY idx_refresh_sessions_family (family_id),
    CONSTRAINT fk_refresh_sessions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_refresh_sessions_replaced FOREIGN KEY (replaced_by_id) REFERENCES refresh_sessions (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE login_attempts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    subject_hash CHAR(64) NOT NULL,
    ip_hash CHAR(64) NOT NULL,
    success BOOLEAN NOT NULL,
    attempted_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_login_attempts_subject_time (subject_hash, attempted_at),
    KEY idx_login_attempts_ip_time (ip_hash, attempted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE idempotency_records (
    id CHAR(36) NOT NULL,
    principal_id CHAR(36) NOT NULL,
    operation VARCHAR(100) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    state VARCHAR(20) NOT NULL,
    response_status INT NULL,
    response_body JSON NULL,
    resource_id CHAR(36) NULL,
    expires_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_idempotency_scope (principal_id, operation, idempotency_key),
    KEY idx_idempotency_expiry (expires_at),
    CONSTRAINT fk_idempotency_principal FOREIGN KEY (principal_id) REFERENCES users (id),
    CONSTRAINT ck_idempotency_state CHECK (state IN ('PROCESSING', 'COMPLETED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ticket_categories (
    id CHAR(36) NOT NULL,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(100) NOT NULL,
    default_priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    target_minutes INT NOT NULL DEFAULT 480,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ticket_categories_code (code),
    CONSTRAINT ck_ticket_categories_priority CHECK (default_priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_ticket_categories_target CHECK (target_minutes BETWEEN 1 AND 525600)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE tickets (
    id CHAR(36) NOT NULL,
    ticket_no VARCHAR(32) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    category_id CHAR(36) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    requester_id CHAR(36) NOT NULL,
    requester_department_id CHAR(36) NOT NULL,
    assignee_id CHAR(36) NULL,
    sla_due_at DATETIME(3) NOT NULL,
    first_response_at DATETIME(3) NULL,
    resolved_at DATETIME(3) NULL,
    closed_at DATETIME(3) NULL,
    source VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_tickets_ticket_no (ticket_no),
    KEY idx_tickets_requester_created (requester_id, created_at),
    KEY idx_tickets_department_status (requester_department_id, status, created_at),
    KEY idx_tickets_assignee_status (assignee_id, status, updated_at),
    KEY idx_tickets_sla (status, sla_due_at),
    CONSTRAINT fk_tickets_category FOREIGN KEY (category_id) REFERENCES ticket_categories (id),
    CONSTRAINT fk_tickets_requester FOREIGN KEY (requester_id) REFERENCES users (id),
    CONSTRAINT fk_tickets_department FOREIGN KEY (requester_department_id) REFERENCES departments (id),
    CONSTRAINT fk_tickets_assignee FOREIGN KEY (assignee_id) REFERENCES users (id),
    CONSTRAINT ck_tickets_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_tickets_status CHECK (status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_REQUESTER', 'RESOLVED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_tickets_source CHECK (source IN ('MANUAL', 'AGENT_PROPOSAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ticket_activities (
    id CHAR(36) NOT NULL,
    ticket_id CHAR(36) NOT NULL,
    actor_id CHAR(36) NOT NULL,
    activity_type VARCHAR(50) NOT NULL,
    from_status VARCHAR(30) NULL,
    to_status VARCHAR(30) NULL,
    body TEXT NULL,
    metadata_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_ticket_activities_ticket_time (ticket_id, created_at),
    CONSTRAINT fk_ticket_activities_ticket FOREIGN KEY (ticket_id) REFERENCES tickets (id),
    CONSTRAINT fk_ticket_activities_actor FOREIGN KEY (actor_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE knowledge_documents (
    id CHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    department_id CHAR(36) NULL,
    visibility VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    active_version_id CHAR(36) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_documents_visibility (status, visibility, department_id),
    KEY idx_documents_owner (owner_id, status),
    CONSTRAINT fk_documents_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_documents_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT ck_documents_visibility CHECK (visibility IN ('PRIVATE', 'DEPARTMENT', 'ORGANIZATION')),
    CONSTRAINT ck_documents_status CHECK (status IN ('DRAFT', 'REVIEW', 'PUBLISHED', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE knowledge_document_versions (
    id CHAR(36) NOT NULL,
    document_id CHAR(36) NOT NULL,
    version_no INT NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(500) NOT NULL,
    media_type VARCHAR(100) NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    content_text LONGTEXT NOT NULL,
    state VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    created_by CHAR(36) NOT NULL,
    approved_by CHAR(36) NULL,
    approved_at DATETIME(3) NULL,
    published_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_document_versions_number (document_id, version_no),
    UNIQUE KEY uk_document_versions_hash (document_id, content_sha256),
    CONSTRAINT fk_document_versions_document FOREIGN KEY (document_id) REFERENCES knowledge_documents (id),
    CONSTRAINT fk_document_versions_creator FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_document_versions_approver FOREIGN KEY (approved_by) REFERENCES users (id),
    CONSTRAINT ck_document_versions_state CHECK (state IN ('DRAFT', 'APPROVED', 'INDEXING', 'PUBLISHED', 'FAILED', 'SUPERSEDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE knowledge_documents
    ADD CONSTRAINT fk_documents_active_version
        FOREIGN KEY (active_version_id) REFERENCES knowledge_document_versions (id);

CREATE TABLE knowledge_chunks (
    id CHAR(64) NOT NULL,
    document_id CHAR(36) NOT NULL,
    document_version_id CHAR(36) NOT NULL,
    chunk_no INT NOT NULL,
    content TEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    page_number INT NULL,
    section_path VARCHAR(500) NULL,
    token_count INT NOT NULL,
    vector_state VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_knowledge_chunks_position (document_version_id, chunk_no),
    KEY idx_knowledge_chunks_document (document_id, document_version_id),
    CONSTRAINT fk_knowledge_chunks_document FOREIGN KEY (document_id) REFERENCES knowledge_documents (id),
    CONSTRAINT fk_knowledge_chunks_version FOREIGN KEY (document_version_id) REFERENCES knowledge_document_versions (id),
    CONSTRAINT ck_knowledge_chunks_vector_state CHECK (vector_state IN ('PENDING', 'INDEXED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE knowledge_index_jobs (
    id CHAR(36) NOT NULL,
    document_version_id CHAR(36) NOT NULL,
    state VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    lease_owner VARCHAR(100) NULL,
    lease_expires_at DATETIME(3) NULL,
    next_attempt_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    error_code VARCHAR(100) NULL,
    error_message VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_index_jobs_version (document_version_id),
    KEY idx_index_jobs_claim (state, next_attempt_at, lease_expires_at),
    CONSTRAINT fk_index_jobs_version FOREIGN KEY (document_version_id) REFERENCES knowledge_document_versions (id),
    CONSTRAINT ck_index_jobs_state CHECK (state IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'RETRY', 'FAILED')),
    CONSTRAINT ck_index_jobs_attempts CHECK (attempt_count >= 0 AND max_attempts BETWEEN 1 AND 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE agent_conversations (
    id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    department_id CHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_conversations_owner_updated (owner_id, updated_at),
    CONSTRAINT fk_conversations_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT fk_conversations_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT ck_conversations_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE agent_messages (
    id CHAR(36) NOT NULL,
    conversation_id CHAR(36) NOT NULL,
    run_id CHAR(36) NULL,
    role VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    citations_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_agent_messages_conversation_time (conversation_id, created_at),
    CONSTRAINT fk_agent_messages_conversation FOREIGN KEY (conversation_id) REFERENCES agent_conversations (id),
    CONSTRAINT ck_agent_messages_role CHECK (role IN ('USER', 'ASSISTANT', 'TOOL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE agent_runs (
    id CHAR(36) NOT NULL,
    conversation_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    state VARCHAR(30) NOT NULL,
    model VARCHAR(100) NOT NULL,
    prompt_version VARCHAR(50) NOT NULL,
    toolset_version VARCHAR(50) NOT NULL,
    tool_iterations INT NOT NULL DEFAULT 0,
    input_tokens INT NULL,
    output_tokens INT NULL,
    citations_json JSON NULL,
    error_code VARCHAR(100) NULL,
    started_at DATETIME(3) NOT NULL,
    completed_at DATETIME(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_agent_runs_conversation_time (conversation_id, created_at),
    KEY idx_agent_runs_owner_state (owner_id, state, created_at),
    CONSTRAINT fk_agent_runs_conversation FOREIGN KEY (conversation_id) REFERENCES agent_conversations (id),
    CONSTRAINT fk_agent_runs_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT ck_agent_runs_state CHECK (state IN ('QUEUED', 'RUNNING', 'WAITING_CONFIRMATION', 'COMPLETED', 'FAILED', 'CANCELLED', 'TIMED_OUT')),
    CONSTRAINT ck_agent_runs_iterations CHECK (tool_iterations BETWEEN 0 AND 6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE agent_messages
    ADD CONSTRAINT fk_agent_messages_run FOREIGN KEY (run_id) REFERENCES agent_runs (id);

CREATE TABLE action_proposals (
    id CHAR(36) NOT NULL,
    run_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    tool_name VARCHAR(64) NOT NULL,
    tool_version VARCHAR(50) NOT NULL,
    state VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    normalized_arguments JSON NOT NULL,
    preview_json JSON NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    target_resource_id CHAR(36) NULL,
    target_version BIGINT NULL,
    execution_idempotency_key VARCHAR(100) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    decided_at DATETIME(3) NULL,
    executed_resource_id CHAR(36) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_action_proposals_run (run_id),
    UNIQUE KEY uk_action_proposals_execution_key (execution_idempotency_key),
    KEY idx_action_proposals_owner_state (owner_id, state, expires_at),
    CONSTRAINT fk_action_proposals_run FOREIGN KEY (run_id) REFERENCES agent_runs (id),
    CONSTRAINT fk_action_proposals_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT ck_action_proposals_state CHECK (state IN ('PENDING', 'CONFIRMED', 'REJECTED', 'EXPIRED', 'EXECUTED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE agent_run_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    run_id CHAR(36) NOT NULL,
    sequence_no INT NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    payload_json JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_agent_run_events_sequence (run_id, sequence_no),
    KEY idx_agent_run_events_resume (run_id, id),
    CONSTRAINT fk_agent_run_events_run FOREIGN KEY (run_id) REFERENCES agent_runs (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_id CHAR(36) NULL,
    actor_username VARCHAR(64) NULL,
    category VARCHAR(50) NOT NULL,
    action VARCHAR(100) NOT NULL,
    resource_type VARCHAR(50) NULL,
    resource_id VARCHAR(64) NULL,
    outcome VARCHAR(20) NOT NULL,
    error_code VARCHAR(100) NULL,
    trace_id VARCHAR(64) NOT NULL,
    ip_hash CHAR(64) NULL,
    details_json JSON NULL,
    occurred_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_audit_events_time (occurred_at),
    KEY idx_audit_events_actor_time (actor_id, occurred_at),
    KEY idx_audit_events_resource (resource_type, resource_id, occurred_at),
    KEY idx_audit_events_trace (trace_id),
    CONSTRAINT fk_audit_events_actor FOREIGN KEY (actor_id) REFERENCES users (id),
    CONSTRAINT ck_audit_events_outcome CHECK (outcome IN ('SUCCESS', 'DENIED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
