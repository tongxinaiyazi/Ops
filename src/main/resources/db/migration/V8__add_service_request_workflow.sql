ALTER TABLE tickets DROP CHECK ck_tickets_source;

ALTER TABLE tickets
    ADD CONSTRAINT ck_tickets_source
        CHECK (source IN ('MANUAL', 'AGENT_PROPOSAL', 'SERVICE_REQUEST'));

CREATE TABLE service_catalog_items (
    id CHAR(36) NOT NULL,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(500) NOT NULL,
    category VARCHAR(64) NOT NULL,
    approval_required BOOLEAN NOT NULL DEFAULT TRUE,
    ticket_category_id CHAR(36) NOT NULL,
    target_hours INT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_service_catalog_items_code (code),
    KEY idx_service_catalog_items_enabled_sort (enabled, sort_order),
    CONSTRAINT fk_service_catalog_ticket_category
        FOREIGN KEY (ticket_category_id) REFERENCES ticket_categories (id),
    CONSTRAINT ck_service_catalog_target_hours CHECK (target_hours BETWEEN 1 AND 8760)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE service_requests (
    id CHAR(36) NOT NULL,
    request_no VARCHAR(32) NOT NULL,
    catalog_item_id CHAR(36) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    justification TEXT NOT NULL,
    needed_by DATE NULL,
    target_due_at DATETIME(3) NOT NULL,
    status VARCHAR(30) NOT NULL,
    source VARCHAR(20) NOT NULL DEFAULT 'MANUAL',
    requester_id CHAR(36) NOT NULL,
    requester_department_id CHAR(36) NOT NULL,
    approver_id CHAR(36) NULL,
    decision_comment VARCHAR(2000) NULL,
    decided_at DATETIME(3) NULL,
    fulfillment_assignee_id CHAR(36) NULL,
    linked_ticket_id CHAR(36) NULL,
    fulfillment_comment VARCHAR(2000) NULL,
    completed_at DATETIME(3) NULL,
    cancelled_at DATETIME(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_service_requests_request_no (request_no),
    UNIQUE KEY uk_service_requests_linked_ticket (linked_ticket_id),
    KEY idx_service_requests_requester_created (requester_id, created_at),
    KEY idx_service_requests_department_status (requester_department_id, status, updated_at),
    KEY idx_service_requests_assignee_status (fulfillment_assignee_id, status, updated_at),
    KEY idx_service_requests_target_due (status, target_due_at),
    CONSTRAINT fk_service_requests_catalog
        FOREIGN KEY (catalog_item_id) REFERENCES service_catalog_items (id),
    CONSTRAINT fk_service_requests_requester
        FOREIGN KEY (requester_id) REFERENCES users (id),
    CONSTRAINT fk_service_requests_department
        FOREIGN KEY (requester_department_id) REFERENCES departments (id),
    CONSTRAINT fk_service_requests_approver
        FOREIGN KEY (approver_id) REFERENCES users (id),
    CONSTRAINT fk_service_requests_assignee
        FOREIGN KEY (fulfillment_assignee_id) REFERENCES users (id),
    CONSTRAINT fk_service_requests_ticket
        FOREIGN KEY (linked_ticket_id) REFERENCES tickets (id),
    CONSTRAINT ck_service_requests_status CHECK (
        status IN (
            'PENDING_APPROVAL', 'APPROVED', 'REJECTED',
            'FULFILLING', 'COMPLETED', 'CANCELLED'
        )
    ),
    CONSTRAINT ck_service_requests_source CHECK (source IN ('MANUAL', 'AGENT_PROPOSAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE service_request_activities (
    id CHAR(36) NOT NULL,
    service_request_id CHAR(36) NOT NULL,
    actor_id CHAR(36) NOT NULL,
    activity_type VARCHAR(50) NOT NULL,
    from_status VARCHAR(30) NULL,
    to_status VARCHAR(30) NULL,
    body VARCHAR(2000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_service_request_activities_request_time (service_request_id, created_at),
    CONSTRAINT fk_service_request_activities_request
        FOREIGN KEY (service_request_id) REFERENCES service_requests (id),
    CONSTRAINT fk_service_request_activities_actor
        FOREIGN KEY (actor_id) REFERENCES users (id),
    CONSTRAINT ck_service_request_activities_from_status CHECK (
        from_status IS NULL OR from_status IN (
            'PENDING_APPROVAL', 'APPROVED', 'REJECTED',
            'FULFILLING', 'COMPLETED', 'CANCELLED'
        )
    ),
    CONSTRAINT ck_service_request_activities_to_status CHECK (
        to_status IS NULL OR to_status IN (
            'PENDING_APPROVAL', 'APPROVED', 'REJECTED',
            'FULFILLING', 'COMPLETED', 'CANCELLED'
        )
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO service_catalog_items (
    id, code, name, description, category, approval_required,
    ticket_category_id, target_hours, enabled, sort_order
) VALUES
    (
        '70000000-0000-0000-0000-000000000001', 'SOFTWARE_LICENSE', '软件许可证申请',
        '申请企业批准的软件许可证、席位或续期，由部门审批后交由服务台履约。',
        '软件与账号', TRUE, '40000000-0000-0000-0000-000000000004', 24, TRUE, 10
    ),
    (
        '70000000-0000-0000-0000-000000000002', 'ACCESS_REQUEST', '系统访问权限申请',
        '申请业务系统、共享目录或研发平台访问权限，审批通过后创建履约工单。',
        '权限与合规', TRUE, '40000000-0000-0000-0000-000000000010', 16, TRUE, 20
    ),
    (
        '70000000-0000-0000-0000-000000000003', 'DEVICE_REQUEST', '办公设备申请',
        '申请笔记本、显示器及标准办公外设，审批通过后由服务台准备和交付。',
        '设备与办公', TRUE, '40000000-0000-0000-0000-000000000002', 72, TRUE, 30
    ),
    (
        '70000000-0000-0000-0000-000000000004', 'ONBOARDING_PREPARATION', '新员工入职准备',
        '为新员工准备账号、设备、邮箱和基础权限，提交后直接进入服务台履约队列。',
        '人员生命周期', FALSE, '40000000-0000-0000-0000-000000000008', 48, TRUE, 40
    );

INSERT INTO roles (id, code, name, description, built_in) VALUES (
    '10000000-0000-0000-0000-000000000005',
    'APPROVER',
    '部门审批人',
    '审批本部门服务申请，不具备工单处理或平台管理权限',
    TRUE
);

INSERT INTO permissions (id, code, name, description) VALUES
    (
        '30000000-0000-0000-0000-000000000011',
        'SERVICE_REQUEST_CREATE', '提交服务申请', '从服务目录提交本人的服务申请'
    ),
    (
        '30000000-0000-0000-0000-000000000012',
        'SERVICE_REQUEST_READ_OWN', '读取本人服务申请', '读取本人提交的服务申请及活动时间线'
    ),
    (
        '30000000-0000-0000-0000-000000000013',
        'SERVICE_REQUEST_APPROVE', '审批部门服务申请', '审批同部门待处理的服务申请'
    ),
    (
        '30000000-0000-0000-0000-000000000014',
        'SERVICE_REQUEST_FULFILL', '履约部门服务申请', '领取并完成同部门已批准的服务申请'
    ),
    (
        '30000000-0000-0000-0000-000000000015',
        'SERVICE_REQUEST_FULFILL_ALL', '履约全组织服务申请', '跨部门领取并完成服务申请'
    );

INSERT INTO role_permissions (role_id, permission_id) VALUES
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000011'),
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000012'),
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000013'),
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000014'),
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000015'),
    ('10000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000011'),
    ('10000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000012'),
    ('10000000-0000-0000-0000-000000000002', '30000000-0000-0000-0000-000000000014'),
    ('10000000-0000-0000-0000-000000000003', '30000000-0000-0000-0000-000000000011'),
    ('10000000-0000-0000-0000-000000000003', '30000000-0000-0000-0000-000000000012'),
    ('10000000-0000-0000-0000-000000000004', '30000000-0000-0000-0000-000000000011'),
    ('10000000-0000-0000-0000-000000000004', '30000000-0000-0000-0000-000000000012'),
    ('10000000-0000-0000-0000-000000000004', '30000000-0000-0000-0000-000000000014'),
    ('10000000-0000-0000-0000-000000000004', '30000000-0000-0000-0000-000000000015'),
    ('10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000011'),
    ('10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000012'),
    ('10000000-0000-0000-0000-000000000005', '30000000-0000-0000-0000-000000000013');

INSERT INTO users (
    id, username, display_name, email, password_hash, department_id, status
) VALUES (
    '20000000-0000-0000-0000-000000000011',
    'manager',
    '总部部门审批人',
    'manager@agentops.local',
    '$2a$12$UOB/d7roXQHxlT55kQLbJeEZTDbvFq5JofGkMvG2gdQ1oUFPNrXm6',
    '00000000-0000-0000-0000-000000000001',
    'ACTIVE'
);

INSERT INTO user_roles (user_id, role_id) VALUES
    (
        '20000000-0000-0000-0000-000000000011',
        '10000000-0000-0000-0000-000000000003'
    ),
    (
        '20000000-0000-0000-0000-000000000011',
        '10000000-0000-0000-0000-000000000005'
    );

INSERT INTO service_requests (
    id, request_no, catalog_item_id, subject, justification, needed_by,
    target_due_at, status, source, requester_id, requester_department_id,
    approver_id, decision_comment, decided_at, version, created_at, updated_at
) VALUES
    (
        '74000000-0000-0000-0000-000000000001', 'SR-DEMO-HQ-0001',
        '70000000-0000-0000-0000-000000000001', '数据分析工具专业版授权',
        '季度经营分析需要使用企业批准的数据建模与协作功能。',
        DATE_ADD(UTC_DATE(), INTERVAL 7 DAY), DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 24 HOUR),
        'PENDING_APPROVAL', 'MANUAL',
        '20000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000001',
        NULL, NULL, NULL, 0,
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 2 HOUR), DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 2 HOUR)
    ),
    (
        '74000000-0000-0000-0000-000000000002', 'SR-DEMO-HQ-0002',
        '70000000-0000-0000-0000-000000000002', '项目共享目录只读权限',
        '参与跨部门项目，需要访问已脱敏的项目交付资料，只申请只读权限。',
        DATE_ADD(UTC_DATE(), INTERVAL 5 DAY), DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 16 HOUR),
        'APPROVED', 'MANUAL',
        '20000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000011', '业务范围与最小权限已确认',
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 40 MINUTE), 1,
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 3 HOUR), DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 40 MINUTE)
    ),
    (
        '74000000-0000-0000-0000-000000000003', 'SR-DEMO-HQ-0003',
        '70000000-0000-0000-0000-000000000003', '第二台高配显示器申请',
        '希望增加一台高配显示器用于日常办公，暂未提供无障碍或岗位特殊需求。',
        DATE_ADD(UTC_DATE(), INTERVAL 10 DAY), DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 72 HOUR),
        'REJECTED', 'MANUAL',
        '20000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000011', '当前岗位标准配置已满足，请补充特殊需求后重新提交',
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 HOUR), 1,
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 DAY), DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 HOUR)
    ),
    (
        '74000000-0000-0000-0000-000000000004', 'SR-DEMO-HR-0001',
        '70000000-0000-0000-0000-000000000004', '新员工入职资源准备',
        '下周一新员工入职，需要准备标准笔记本、企业账号、邮箱与基础系统权限。',
        DATE_ADD(UTC_DATE(), INTERVAL 6 DAY), DATE_ADD(UTC_TIMESTAMP(3), INTERVAL 48 HOUR),
        'APPROVED', 'MANUAL',
        '20000000-0000-0000-0000-000000000008', '00000000-0000-0000-0000-000000000004',
        NULL, NULL, NULL, 0,
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 4 HOUR), DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 4 HOUR)
    );

INSERT INTO service_request_activities (
    id, service_request_id, actor_id, activity_type, from_status, to_status, body, created_at
) VALUES
    (
        '75000000-0000-0000-0000-000000000001', '74000000-0000-0000-0000-000000000001',
        '20000000-0000-0000-0000-000000000003', 'CREATED', NULL, 'PENDING_APPROVAL',
        '服务申请已提交，等待部门审批', DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 2 HOUR)
    ),
    (
        '75000000-0000-0000-0000-000000000002', '74000000-0000-0000-0000-000000000002',
        '20000000-0000-0000-0000-000000000003', 'CREATED', NULL, 'PENDING_APPROVAL',
        '服务申请已提交，等待部门审批', DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 3 HOUR)
    ),
    (
        '75000000-0000-0000-0000-000000000003', '74000000-0000-0000-0000-000000000002',
        '20000000-0000-0000-0000-000000000011', 'APPROVED', 'PENDING_APPROVAL', 'APPROVED',
        '业务范围与最小权限已确认', DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 40 MINUTE)
    ),
    (
        '75000000-0000-0000-0000-000000000004', '74000000-0000-0000-0000-000000000003',
        '20000000-0000-0000-0000-000000000003', 'CREATED', NULL, 'PENDING_APPROVAL',
        '服务申请已提交，等待部门审批', DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 DAY)
    ),
    (
        '75000000-0000-0000-0000-000000000005', '74000000-0000-0000-0000-000000000003',
        '20000000-0000-0000-0000-000000000011', 'REJECTED', 'PENDING_APPROVAL', 'REJECTED',
        '当前岗位标准配置已满足，请补充特殊需求后重新提交',
        DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 HOUR)
    ),
    (
        '75000000-0000-0000-0000-000000000006', '74000000-0000-0000-0000-000000000004',
        '20000000-0000-0000-0000-000000000008', 'CREATED', NULL, 'APPROVED',
        '服务申请已提交，进入履约队列', DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 4 HOUR)
    );
