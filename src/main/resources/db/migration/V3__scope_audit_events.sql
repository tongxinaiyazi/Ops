ALTER TABLE audit_events
    ADD COLUMN actor_department_id CHAR(36) NULL AFTER actor_username,
    ADD COLUMN actor_type VARCHAR(20) NOT NULL DEFAULT 'SYSTEM' AFTER actor_department_id;

UPDATE audit_events ae
JOIN users u ON u.id = ae.actor_id
SET ae.actor_department_id = u.department_id,
    ae.actor_type = 'USER'
WHERE ae.actor_id IS NOT NULL;

ALTER TABLE audit_events
    ADD KEY idx_audit_events_department_time (actor_department_id, occurred_at),
    ADD KEY idx_audit_events_outcome_time (outcome, occurred_at),
    ADD CONSTRAINT fk_audit_events_department
        FOREIGN KEY (actor_department_id) REFERENCES departments (id),
    ADD CONSTRAINT ck_audit_events_actor_type
        CHECK (actor_type IN ('USER', 'AGENT', 'SYSTEM'));
