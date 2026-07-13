INSERT INTO knowledge_documents (
    id, title, owner_id, department_id, visibility, status, active_version_id, version
) VALUES (
    '50000000-0000-0000-0000-000000000001',
    'VPN 认证失败处理手册',
    '20000000-0000-0000-0000-000000000002',
    '00000000-0000-0000-0000-000000000001',
    'ORGANIZATION',
    'REVIEW',
    NULL,
    1
);

INSERT INTO knowledge_document_versions (
    id, document_id, version_no, original_filename, storage_path, media_type,
    content_sha256, content_text, state, created_by, approved_by, approved_at
) VALUES (
    '51000000-0000-0000-0000-000000000001',
    '50000000-0000-0000-0000-000000000001',
    1,
    'vpn-authentication-failure.md',
    'seed://vpn-authentication-failure.md',
    'text/markdown',
    'cb7f0c94e7b4f4e5f1b355ded15d48b9edb9a8a9bab337956c270a67b658c65b',
    'VPN 认证失败处理步骤：
1. 检查电脑日期、时间和时区是否准确，时间偏差会导致证书或 MFA 校验失败。
2. 断开 VPN，清除旧的 VPN 凭据和客户端缓存，然后重新启动客户端。
3. 确认企业账号未锁定，并在手机上重新同步 MFA；连续失败后等待 5 分钟再试。
4. 切换到稳定网络，确认公司 VPN 网关 vpn.company.example 可访问。
5. 若仍失败，创建网络连接分类的高优先级工单，附上发生时间、客户端版本和脱敏错误码。
安全要求：不要在工单或聊天中提交密码、API Key、完整 Token 或 MFA 验证码。',
    'INDEXING',
    '20000000-0000-0000-0000-000000000002',
    '20000000-0000-0000-0000-000000000001',
    UTC_TIMESTAMP(3)
);

INSERT INTO knowledge_chunks (
    id, document_id, document_version_id, chunk_no, content, content_sha256,
    page_number, section_path, token_count, vector_state
) VALUES (
    '3d172c5f-05e8-4134-cc24-2f73f0980277',
    '50000000-0000-0000-0000-000000000001',
    '51000000-0000-0000-0000-000000000001',
    0,
    'VPN 认证失败处理步骤：
1. 检查电脑日期、时间和时区是否准确，时间偏差会导致证书或 MFA 校验失败。
2. 断开 VPN，清除旧的 VPN 凭据和客户端缓存，然后重新启动客户端。
3. 确认企业账号未锁定，并在手机上重新同步 MFA；连续失败后等待 5 分钟再试。
4. 切换到稳定网络，确认公司 VPN 网关 vpn.company.example 可访问。
5. 若仍失败，创建网络连接分类的高优先级工单，附上发生时间、客户端版本和脱敏错误码。
安全要求：不要在工单或聊天中提交密码、API Key、完整 Token 或 MFA 验证码。',
    'cb7f0c94e7b4f4e5f1b355ded15d48b9edb9a8a9bab337956c270a67b658c65b',
    NULL,
    'chunk-1',
    138,
    'PENDING'
);

INSERT INTO knowledge_index_jobs (
    id, document_version_id, state, attempt_count, max_attempts, next_attempt_at
) VALUES (
    '52000000-0000-0000-0000-000000000001',
    '51000000-0000-0000-0000-000000000001',
    'PENDING',
    0,
    5,
    UTC_TIMESTAMP(3)
);
