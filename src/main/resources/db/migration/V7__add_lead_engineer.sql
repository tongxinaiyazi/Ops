INSERT INTO roles (id, code, name, description, built_in) VALUES (
    '10000000-0000-0000-0000-000000000004',
    'LEAD_ENGINEER',
    '首席服务台工程师',
    '跨部门处理全组织工单，不包含用户、系统或审计管理权限',
    TRUE
);

INSERT INTO permissions (id, code, name, description) VALUES (
    '30000000-0000-0000-0000-000000000010',
    'TICKET_MANAGE_ALL',
    '处理全组织工单',
    '读取、指派并推进全组织范围内的服务工单'
);

INSERT INTO role_permissions (role_id, permission_id)
SELECT '10000000-0000-0000-0000-000000000004', permission_id
FROM role_permissions
WHERE role_id = '10000000-0000-0000-0000-000000000002';

INSERT INTO role_permissions (role_id, permission_id) VALUES
    ('10000000-0000-0000-0000-000000000004', '30000000-0000-0000-0000-000000000010'),
    ('10000000-0000-0000-0000-000000000001', '30000000-0000-0000-0000-000000000010');

INSERT INTO users (
    id, username, display_name, email, password_hash, department_id, status
) VALUES (
    '20000000-0000-0000-0000-000000000010',
    'lead_engineer',
    '首席服务台工程师',
    'lead.engineer@agentops.local',
    '$2a$12$8TPHZWL9W0rJ9smp64xeouZt4SWf7eA7vVLK.DxCNFzQtO4GuvHfK',
    '00000000-0000-0000-0000-000000000001',
    'ACTIVE'
);

INSERT INTO user_roles (user_id, role_id) VALUES (
    '20000000-0000-0000-0000-000000000010',
    '10000000-0000-0000-0000-000000000004'
);
