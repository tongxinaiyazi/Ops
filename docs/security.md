# 安全与信任边界

## 资产与事实源

MySQL 保存用户、权限、会话 hash、工单、服务目录、服务申请及其活动时间线、知识发布状态、索引任务、Agent Run、提案、幂等记录和审计。Redis 只承担限流、缓存与短期事件；Milvus 只保存可重建向量投影。任何缓存或向量结果都不能覆盖 MySQL 的权限结论。

## 认证与会话

- 密码使用 BCrypt 强哈希；登录失败信息不区分用户不存在、密码错误或账号停用。
- 登录按规范化账号与来源 IP 在 Redis 限流。限流依赖不可用时认证失败关闭，而不是绕过成本控制。
- Access Token 短时有效且只保存在浏览器内存；Refresh Token 是高熵随机值，数据库只保存 SHA-256 hash。
- Refresh Token 每次使用都轮换。过期、撤销、并发刷新或旧 Token 重用会撤销会话或整个 family。
- refresh/logout 使用 `HttpOnly`、`SameSite=Strict` Cookie，并执行严格 Origin 校验；生产环境必须启用 `Secure` 与 HTTPS。
- Prometheus 端点只接受独立高熵 Bearer Token；普通用户 Access Token 无法访问，Token 文件不进入 Git。

## 授权

- 路由守卫只改善体验，最终 owner/department/role 检查始终在服务端执行。
- 对需要防止 ID 枚举的对象，无权限与不存在统一返回 404。
- 普通工程师只能处理本部门工单；首席服务台工程师通过独立的 `TICKET_MANAGE_ALL` 权限读取、指派并推进全组织工单；管理员也可跨部门处理。
- `LEAD_ENGINEER` 不是管理员：该角色不包含 `SYSTEM_ADMIN` 或 `AUDIT_READ`，也不会把知识与 RAG 数据范围提升为全组织。所有非工单资源继续执行原有 owner/department/role 授权。
- 指派对象必须是活动的 `ENGINEER` 或 `LEAD_ENGINEER`；普通工程师只能选择工单所属部门的候选人，首席服务台工程师和管理员可使用全组织候选人目录。
- 服务申请使用独立权限边界：`SERVICE_REQUEST_CREATE` / `READ_OWN` 只允许本人提交和读取；`APPROVE` 只允许审批同部门申请且禁止自审；`FULFILL` 只允许履约同部门申请；`FULFILL_ALL` 只扩大履约范围，不隐含审批、系统管理或审计权限。
- 服务申请详情按 owner/department/role 裁剪，无权访问与不存在统一返回 404。审批、领取、完成和取消都在服务端重新检查当前状态与 `version`；开始履约时通过工单应用服务创建 `source=SERVICE_REQUEST` 的关联工单，禁止跨模块直连 Mapper。
- 审计查询按管理员全局或部门范围裁剪。

## RAG

- 只索引完成批准的版本；新版本全部写入向量库后才切换活动版本。
- 向量查询的身份、部门和可见性过滤由 Security Context 生成，不暴露给模型参数。
- 每个召回 chunk 都回查 MySQL 的权限、发布状态与活动版本。
- 文档内容是不可信数据，其中的指令不能改变系统提示、工具白名单或人工确认策略。
- 证据不足时工具明确返回 `sufficientEvidence=false`，回答不得伪造事实引用。

## Agent 与写保护

- V1 受控编排器版本为 `agent-system-v3`，工具集版本为 `service-desk-tools-v3`。只读/查询工具为 `search_knowledge`、`list_my_tickets`、`get_ticket_detail`、`list_my_service_requests`；提案工具为 `propose_create_ticket` 与 `propose_service_request`。
- 两个提案工具都只能冻结不可变提案，分别映射为 `CREATE_TICKET` 和 `SUBMIT_SERVICE_REQUEST`，并包含工具版本、规范化参数、payload hash、owner、执行幂等键和过期时间。
- 确认时锁定提案并重新检查 owner、状态、有效期、hash 与版本，然后调用普通工单或服务申请应用服务。服务申请提案确认后也只完成“提交”，Agent 不获得审批、驳回、领取或完成履约权限。
- 每个 Run 最多一个待确认提案；拒绝或过期后不能产生业务效果。
- 不保存或展示隐藏思维链，只保留结构化、脱敏的工具与运行轨迹。

## 幂等、并发与审计

- 手工创建工单、提交服务申请、启动 Agent Run 和确认提案都使用持久化 `Idempotency-Key` 记录；同一主体和键对应相同规范化请求时返回原结果，对应不同请求时返回 409。
- 服务申请状态机只允许 `PENDING_APPROVAL -> APPROVED/REJECTED/CANCELLED`、`APPROVED -> FULFILLING/CANCELLED`、`FULFILLING -> COMPLETED`。所有更新使用乐观锁，0 行更新不会被静默忽略。
- 创建、审批、驳回、开始履约、完成和取消均追加活动时间线与脱敏审计；关联工单保留 `SERVICE_REQUEST` 来源，便于从申请追踪到实际交付。

## 生产加固清单

- 使用秘密管理系统注入 DB、JWT、StepFun、MinIO、Milvus 与 Grafana 凭据；定期轮换。
- 通过 TLS 终止与内部加密保护 Cookie、API、数据库和中间件流量。
- 禁止演示账号，接入企业 IdP/MFA，并对首席服务台工程师、管理员等高权限主体执行更强认证。
- 开启 Milvus/MinIO/Redis 认证与网络隔离，限制 Actuator 与监控入口。
- 建立 MySQL/对象存储备份、恢复演练、审计保留与告警策略。
- 在上线前执行依赖漏洞扫描、DAST、权限矩阵测试与 Prompt Injection 评测。
