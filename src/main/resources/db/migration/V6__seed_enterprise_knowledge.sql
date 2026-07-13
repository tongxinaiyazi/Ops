INSERT INTO knowledge_documents (
    id, title, owner_id, department_id, visibility, status, active_version_id, version
) VALUES
    (
        '50000000-0000-0000-0000-000000000002',
        '企业账号锁定与安全重置手册',
        '20000000-0000-0000-0000-000000000002',
        NULL,
        'ORGANIZATION',
        'REVIEW',
        NULL,
        1
    ),
    (
        '50000000-0000-0000-0000-000000000003',
        '钓鱼邮件识别与上报指南',
        '20000000-0000-0000-0000-000000000005',
        NULL,
        'ORGANIZATION',
        'REVIEW',
        NULL,
        1
    ),
    (
        '50000000-0000-0000-0000-000000000004',
        '新员工入职 IT 准备清单',
        '20000000-0000-0000-0000-000000000009',
        NULL,
        'ORGANIZATION',
        'REVIEW',
        NULL,
        1
    );

INSERT INTO knowledge_document_versions (
    id, document_id, version_no, original_filename, storage_path, media_type,
    content_sha256, content_text, state, created_by, approved_by, approved_at
) VALUES
    (
        '51000000-0000-0000-0000-000000000002',
        '50000000-0000-0000-0000-000000000002',
        1,
        'account-lockout-reset.md',
        'seed://account-lockout-reset.md',
        'text/markdown',
        '2a4cdb963a1a0257c569a9472965708e1e3a5b142cee4b57712c64163fdce5b2',
        '企业账号锁定处理步骤：
1. 先确认用户名和登录入口正确，避免在非公司站点重复输入凭据。
2. 连续登录失败后停止尝试 5 分钟，检查键盘布局、大小写锁定和系统时间。
3. 使用自助密码重置入口完成身份校验并设置新密码，新密码不得与最近使用的密码相同。
4. 重置完成后撤销其他设备上的旧会话，重新登录邮箱、VPN 和办公套件。
5. 若账号仍被锁定，创建账号与权限分类的高优先级工单，并提供发生时间、设备名称和脱敏错误码。
安全要求：任何人都不会索要密码、短信验证码、MFA 验证码或完整 Token。',
        'INDEXING',
        '20000000-0000-0000-0000-000000000002',
        '20000000-0000-0000-0000-000000000001',
        UTC_TIMESTAMP(3)
    ),
    (
        '51000000-0000-0000-0000-000000000003',
        '50000000-0000-0000-0000-000000000003',
        1,
        'phishing-email-response.md',
        'seed://phishing-email-response.md',
        'text/markdown',
        '1edc9fb1b4beca4df32eae695de4311b5712437af3558f0b9c2acb173ff2759e',
        '钓鱼邮件识别与上报步骤：
1. 检查发件域名、显示名称和回复地址是否一致，警惕相似拼写和临时域名。
2. 不点击可疑链接、不下载附件、不扫描二维码，也不要回复账号、付款或验证码信息。
3. 通过邮件客户端的“报告钓鱼”功能提交样本，保留完整邮件头供安全团队分析。
4. 如果已经点击链接，立即断开敏感业务操作，修改密码、撤销会话并联系安全团队。
5. 涉及付款、工资卡或管理员账号时，创建信息安全分类的紧急工单。
安全要求：工单只能附脱敏截图和错误信息，不得粘贴密码、API Key、Cookie 或完整 Token。',
        'INDEXING',
        '20000000-0000-0000-0000-000000000005',
        '20000000-0000-0000-0000-000000000001',
        UTC_TIMESTAMP(3)
    ),
    (
        '51000000-0000-0000-0000-000000000004',
        '50000000-0000-0000-0000-000000000004',
        1,
        'employee-onboarding-checklist.md',
        'seed://employee-onboarding-checklist.md',
        'text/markdown',
        'ec29b2f528ea39645c34fbedf15bb41cbec60d8b345875f8b03763d9e236294a',
        '新员工入职 IT 准备清单：
1. 人力资源部至少提前两个工作日提交入职服务请求，包含姓名、部门、岗位、直属负责人和入职日期。
2. 服务台根据岗位模板准备企业账号、邮箱、MFA、基础群组和必要业务系统权限。
3. 设备管理员分配已完成安全基线检查的电脑，并记录资产编号、序列号和领用人。
4. 直属负责人审批超出岗位模板的额外权限，最小权限原则优先于便利性。
5. 入职当天由员工完成首次登录、密码修改、MFA 绑定和安全培训确认。
6. 服务台核对账号、设备和软件清单后关闭工单，未完成项必须保留负责人和截止时间。',
        'INDEXING',
        '20000000-0000-0000-0000-000000000009',
        '20000000-0000-0000-0000-000000000001',
        UTC_TIMESTAMP(3)
    );

INSERT INTO knowledge_chunks (
    id, document_id, document_version_id, chunk_no, content, content_sha256,
    page_number, section_path, token_count, vector_state
)
SELECT
    CASE v.id
        WHEN '51000000-0000-0000-0000-000000000002' THEN 'b575c0e2-458d-62b4-e68c-516cd52625b2'
        WHEN '51000000-0000-0000-0000-000000000003' THEN '270c3f7f-b5eb-3d9b-de08-bdb5182885de'
        WHEN '51000000-0000-0000-0000-000000000004' THEN 'd273cd8c-36a9-3145-0d93-15ae21821a68'
    END,
    v.document_id,
    v.id,
    0,
    v.content_text,
    v.content_sha256,
    NULL,
    'chunk-1',
    CASE v.id
        WHEN '51000000-0000-0000-0000-000000000002' THEN 126
        ELSE 130
    END,
    'PENDING'
FROM knowledge_document_versions v
WHERE v.id IN (
    '51000000-0000-0000-0000-000000000002',
    '51000000-0000-0000-0000-000000000003',
    '51000000-0000-0000-0000-000000000004'
);

INSERT INTO knowledge_index_jobs (
    id, document_version_id, state, attempt_count, max_attempts, next_attempt_at
) VALUES
    (
        '52000000-0000-0000-0000-000000000002',
        '51000000-0000-0000-0000-000000000002',
        'PENDING', 0, 5, UTC_TIMESTAMP(3)
    ),
    (
        '52000000-0000-0000-0000-000000000003',
        '51000000-0000-0000-0000-000000000003',
        'PENDING', 0, 5, UTC_TIMESTAMP(3)
    ),
    (
        '52000000-0000-0000-0000-000000000004',
        '51000000-0000-0000-0000-000000000004',
        'PENDING', 0, 5, UTC_TIMESTAMP(3)
    );
