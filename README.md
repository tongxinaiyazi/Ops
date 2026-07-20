# 智维云 AgentOps

智维云 AgentOps 是一个面向企业 IT 服务台的模块化单体项目，用来完整演示传统业务系统、权限感知 RAG 与受控 Agent 如何协同，而不是把大模型包装成一个普通聊天框。

核心链路：

```text
员工提问 -> 权限感知 RAG -> Agent 调用只读工具 -> 生成工单提案
         -> 用户确认 -> 幂等创建工单 -> 工程师处理 -> 全程审计与监控

员工选择服务目录或向 Agent 描述需求 -> 生成服务申请提案 -> 用户确认提交
         -> 部门审批 -> 工程师领取履约 -> 创建关联工单 -> 完成并审计
```

模型不能直接写业务表。工单和服务申请写操作都只能冻结为 15 分钟有效的 `ActionProposal`，由用户查看准确变更预览并确认后，才复用对应的普通应用服务执行。审批、驳回、领取和完成履约始终由具备服务端权限的人工角色操作，Agent 不具备这些权限。

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 4.1、Spring Security、Spring AI 2.0 |
| 持久化 | MyBatis-Plus、MyBatis XML、MySQL 8、Flyway |
| 缓存与限流 | Redis 8、cache-aside、登录限流、SSE 短期事件流 |
| AI 与检索 | 阶跃星辰 Step Plan、ONNX `multilingual-e5-small`、Milvus 2.5 |
| 前端 | Vue 3、TypeScript、Vite、Element Plus、Pinia、Vue Router |
| 测试 | JUnit 5、Mockito、AssertJ、ArchUnit、Testcontainers、Vitest、Playwright |
| 可观测性 | Actuator、Micrometer、Prometheus、Grafana |
| 工程化 | Maven Wrapper、npm lockfile、Docker Compose、Nginx、GitHub Actions |

后端按 `identity`、`ticket`、`servicerequest`、`knowledge`、`rag`、`agent`、`audit` 七个业务能力拆分，每个模块内部遵守 `api -> application -> domain`，基础设施实现应用层端口。MySQL 是权限、工单、服务申请、提案、幂等、索引任务和审计的唯一事实源；Redis 与 Milvus 都是可重建的加速层。

## 本地环境

- JDK 21；使用 `<JDK21_HOME>` 表示本机 JDK 21 安装目录。
- Node.js 20.19+，推荐 Node 24；前端只使用 npm。
- 已存在的 MySQL 8 数据库 `Ops`。
- Redis 8 监听 `localhost:6379`。
- Docker Desktop，用于启动 Milvus、etcd 与 MinIO。

仓库不会提交数据库密码、JWT Secret 或 StepFun API Key。本机专用值只保存在已被 Git 忽略的 `.env.local` 与 `deploy/.env`。

## 首次启动

### 1. 配置 Step Plan 与本地 AI 栈

双击：

```text
scripts/configure-stepfun-api-key.cmd
```

脚本通过安全输入读取 API Key。输入或粘贴过程中不会显示字符，这不是卡死；粘贴完成后直接按
Enter。脚本会：

- 创建或更新 `.env.local`；
- 生成随机 JWT Secret 与 Prometheus 专用 Bearer Token；
- 配置 Step Plan `https://api.stepfun.com/step_plan/v1` 与 `step-3.7-flash`；
- 启用本地 ONNX Embedding、Milvus Vector Store 与 RAG；
- 创建 `deploy/.env` 并生成 MinIO 的本地随机凭据。

本工作区的 MySQL、Redis、Milvus 与模型参数已经配置好，脚本只需要你提供 StepFun API Key。新克隆环境还需要在 `.env.local` 中填写自己的 `DB_PASSWORD`。

### 2. 推荐：通过 Docker Desktop 一体化启动

如果之前在 IntelliJ 或终端中启动了后端、Vite，请先停止它们，释放 `8080` 与 `5173` 端口。

首次运行双击：

```text
scripts/start-agentops-docker.cmd
```

脚本会构建并启动同一个 `agentops` Compose 项目，默认包含：

- `frontend`：Vue 生产构建与 Nginx；
- `backend`：Java 21 与 Spring Boot；
- `milvus`、`etcd`、`minio`：向量检索基础设施。

后端容器继续连接宿主机现有的 MySQL `Ops` 和 Redis，因此不会创建另一份数据库或丢失现有数据。
首次构建需要下载 Java、Node、Maven 和 npm 镜像层，之后会直接复用缓存。

创建成功后，打开 Docker Desktop 的 **Containers** 页面，会看到一个 `agentops` 分组。以后可以直接
点击整个分组右侧的启动或停止按钮，无需再次输入命令。等 `backend` 和 `frontend` 显示
`healthy` 后访问：

- Web 控制台：<http://localhost:5173>
- OpenAPI：<http://localhost:8080/swagger-ui.html>
- 健康检查：<http://localhost:8080/actuator/health>

等价的 PowerShell 命令是：

```powershell
docker compose -f deploy/compose.yml up -d --build
docker compose -f deploy/compose.yml ps
```

停止时可以使用 Docker Desktop，也可以执行：

```powershell
docker compose -f deploy/compose.yml stop
```

不要使用 `down -v`，它会删除 Milvus 和模型缓存卷。

### 3. 可选：源码开发模式

如果需要热更新和断点调试，只启动 Milvus 依赖：

```powershell
docker compose -f deploy/compose.yml up -d etcd minio milvus
```

如果本机没有 Redis，可使用可选容器（宿主机端口为 `16379`），并把 `.env.local` 的
`REDIS_PORT` 改为 `16379`：

```powershell
docker compose -f deploy/compose.yml --profile bundled-redis up -d redis
```

然后在第一个 PowerShell 启动后端：

```powershell
$env:JAVA_HOME = '<JDK21_HOME>'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd spring-boot:run
```

首次启动会由 Flyway 在 `Ops` 中创建 Schema、RBAC、四个演示部门、12 个工单分类、四个服务目录项、服务申请样例与跨部门工单。数据迁移还会创建 VPN、账号锁定、钓鱼邮件和入职清单等待索引知识；索引 Worker 会将已批准版本写入 Milvus，全部成功后再切换为活动版本。

在第二个 PowerShell 启动前端：

```powershell
npm --prefix web ci
npm --prefix web run dev
```

开发模式使用的访问地址与 Docker 模式相同。Prometheus 指标端点
<http://localhost:8080/actuator/prometheus> 仅接受脚本生成的监控 Token，浏览器直接访问返回
401。

## 身份与数据范围

权限差异由服务端强制执行，不依赖前端菜单隐藏。同一个工单查询会根据登录身份自动使用不同数据范围：

| 身份 | 工单/服务申请范围 | 主要能力 | 明确不可见/不可做 |
| --- | --- | --- | --- |
| 企业员工 | 本人工单与本人申请 | 授权知识、RAG、Agent 两类提案、提交/取消服务申请、跟踪本人资源 | 不能枚举同事资源、审批、履约、指派工程师或查看审计 |
| 部门审批人 | 本部门待审批申请 | 审批或驳回本部门服务申请并查看审批时间线 | 不能审批自己的申请、履约工单、处理普通工单或查看审计 |
| 服务台工程师 | 本部门 | 部门工单队列、服务申请履约、指派、状态流转、SLA 风险、知识维护与 Agent | 不能跨部门处理工单/申请，不能审批申请，默认无全局审计权限 |
| 首席服务台工程师 | 全组织工单与履约申请 | 跨部门队列、全局指派、服务申请履约、SLA 风险统筹，以及普通工程师的知识与 Agent 能力 | 不能审批申请、进入用户与权限、系统管理或审计；知识与 RAG 不扩大为全组织范围 |
| 平台管理员 | 全局 | 跨部门运营、审批与履约、全局指派、知识治理、用户目录与脱敏审计 | 仍不能让模型越过人工确认直接写业务表 |

Dashboard 会返回 `workspaceMode` 与 `scopeLabel`；四种工单工作区依次为 `EMPLOYEE`、`ENGINEER`、`LEAD_ENGINEER` 与 `ADMIN`。首席服务台工程师的 `scopeLabel` 固定为“全组织工单”，表示 `TICKET_MANAGE_ALL` 只扩大工单读取与处理范围，不授予管理员治理能力。工作台会分开待分配、分配给我、等待申请人和近 7 天已解决指标。工单列表支持 `ALL`、`REQUESTED_BY_ME`、`ASSIGNED_TO_ME`、`UNASSIGNED` 与 `SLA_RISK` 服务端队列，但队列筛选永远不会扩大当前身份的数据范围。

服务申请中心使用独立权限：员工进入 `MY`，审批人进入同部门 `APPROVAL`，工程师进入同部门 `FULFILLMENT`；首席工程师通过 `SERVICE_REQUEST_FULFILL_ALL` 处理全组织履约队列。员工无法自审，工程师开始履约时系统才复用普通工单应用服务创建 `source=SERVICE_REQUEST` 的关联工单，所有状态变更都检查 `version` 乐观锁并写入活动时间线与审计。

## 演示账号

这些账号只用于本地演示，生产环境禁止保留。各部门工程师共用工程师演示密码，各部门员工共用员工演示密码：

| 部门 | 角色 | 用户名 | 密码 | 用途 |
| --- | --- | --- | --- | --- |
| 总部信息技术部 | 管理员 | `admin` | `Admin@12345` | 全局运营与审计 |
| 总部信息技术部 | 首席服务台工程师 | `lead_engineer` | `Engineer@12345` | 处理全组织工单，不含用户、系统与审计管理 |
| 总部信息技术部 | 工程师 | `engineer` | `Engineer@12345` | 总部队列与知识维护 |
| 总部信息技术部 | 部门审批人 | `manager` | `Employee@12345` | 审批总部服务申请，不具备工单处理权限 |
| 总部信息技术部 | 员工 | `employee` | `Employee@12345` | 本人工单、RAG 与 Agent |
| 财务部 | 工程师 | `finance_engineer` | `Engineer@12345` | 财务部队列 |
| 财务部 | 员工 | `finance_employee` | `Employee@12345` | 费控、安全与权限场景 |
| 研发中心 | 工程师 | `rnd_engineer` | `Engineer@12345` | 研发平台队列 |
| 研发中心 | 员工 | `rnd_employee` | `Employee@12345` | CI 与软件授权场景 |
| 人力资源部 | 工程师 | `hr_engineer` | `Engineer@12345` | 入离职队列 |
| 人力资源部 | 员工 | `hr_employee` | `Employee@12345` | 入离职服务场景 |

推荐演示过程见 [docs/demo.md](docs/demo.md)。可先用 `employee` 提交服务申请，切换 `manager` 审批，再由 `engineer` 履约；随后在 `employee`、`lead_engineer` 与 `admin` 之间切换，对比本人、部门、全组织工单与完整治理范围。财务、研发和人力资源账号可继续验证跨部门隔离。

## 可演示业务场景

- 员工询问 VPN 认证问题，查看可定位引用，再由 Agent 生成待确认工单提案。
- 员工从四项服务目录提交软件许可、访问权限、设备或入职准备申请，经部门审批、工程师履约后查看关联工单。
- Agent 通过 `list_my_service_requests` 查询本人进度，或用 `propose_service_request` 生成待人工确认的服务申请提案；Agent 不能审批或履约。
- 账号锁定时先执行自助安全重置，仍失败时转为高优先级账号工单。
- 财务员工上报钓鱼邮件，财务 IT 工程师处理紧急安全队列。
- 财务月末费控系统故障进入 `SLA_RISK` 队列，总部工程师不能越权处理。
- 研发中心处理 CI 制品权限故障，并在授权申请缺少成本中心时进入“等待申请人”。
- 人力资源部使用入职清单准备账号和设备，并演示完整离职关闭时间线。
- 工程师分别查看 `UNASSIGNED`、`ASSIGNED_TO_ME` 和 `SLA_RISK` 队列，展示指派、乐观锁与状态机。
- 首席服务台工程师处理任意部门工单，同时验证其不能进入用户目录、系统管理和审计日志。
- 管理员查看全局工单、用户目录和审计轨迹，对比普通角色的对象级授权。

## 可选监控

在默认 Docker 栈上增加 Prometheus 与 Grafana：

```powershell
docker compose -f deploy/compose.yml --profile observability up -d
```

- Prometheus：<http://localhost:9090>
- Grafana：<http://localhost:13000>

Grafana 在本地 profile 中只开放匿名只读访问，并且所有端口只绑定回环地址。该拓扑是开发与面试演示环境，不是生产部署模板，详见 [deploy/README.md](deploy/README.md)。

## 验证命令

```powershell
# 后端：单元、架构、MySQL 8.4 Testcontainer、Flyway、JaCoCo 质量门禁
.\mvnw.cmd clean verify

# 前端
npm --prefix web run lint
npm --prefix web run typecheck
npm --prefix web run test:unit
npm --prefix web run build
npm --prefix web run test:e2e

# 配置与依赖
docker compose -f deploy/compose.yml config
npm --prefix web audit --omit=dev --audit-level=high
```

JaCoCo 在 `verify` 阶段要求每个 `domain` 与 `application` 包的行覆盖率不低于 70%。真实模型与公网请求不会进入默认 CI；Agent 测试使用可控替身，MySQL 行为使用 Testcontainers 验证。

## 关键配置

所有可配置项及安全默认值见 [.env.example](.env.example)。常用变量：

| 变量 | 作用 | 默认/建议 |
| --- | --- | --- |
| `DB_URL` | MySQL JDBC URL | `jdbc:mysql://localhost:3306/Ops...` |
| `REDIS_HOST` / `REDIS_PORT` | Redis | `localhost:6379` |
| `STEPFUN_API_KEY` | Step Plan 密钥 | 必填，仅写入 `.env.local` |
| `AI_CHAT_MODEL` | Chat 模型 | `step-3.7-flash` |
| `AI_MAX_TOOL_ITERATIONS` | 单次 Run 工具循环上限 | `6` |
| `AI_RUN_TIMEOUT` | 单次 Run 总超时 | `120s` |
| `AI_EMBEDDING_MODEL` | Embedding 标识 | `multilingual-e5-small` |
| `AI_EMBEDDING_DIMENSIONS` | 向量维度 | `384` |
| `MILVUS_COLLECTION` | 活动集合 | `agentops_knowledge_multilingual_e5_small_v1` |
| `JWT_SECRET` | JWT HMAC Secret | 无仓库默认值，由脚本随机生成 |
| `METRICS_BEARER_TOKEN` | Prometheus 抓取凭据 | 无仓库默认值，由脚本随机生成 |

更换 Embedding 模型或维度时必须创建新集合并全量重建，不能把不同维度写入已有集合。操作步骤见 [docs/runbook/index-rebuild.md](docs/runbook/index-rebuild.md)。

## 安全设计摘要

- Access Token 只保存在前端内存；Refresh Token 使用 `HttpOnly`、`SameSite=Strict` Cookie，服务端只保存 hash，并支持轮换、撤销和重用检测。
- 所有工单、服务申请、知识、会话、Run、提案、SSE 和审计查询均执行服务端对象级授权。
- 创建工单、提交服务申请与 Agent Run 使用 MySQL 持久化幂等键；状态修改使用乐观锁。
- Milvus 召回结果必须回查 MySQL 的发布状态、活动版本与当前用户权限。
- Agent 使用 `agent-system-v3` 与 `service-desk-tools-v3`，固定开放四个只读/查询工具和两个提案工具；两种写意图都只能创建待确认提案，模型不能审批、履约，也不能执行 SQL、HTTP、Shell 或文件操作。
- 日志、审计与 SSE 只保存结构化脱敏轨迹，不记录隐藏思维链、API Key、密码或完整 Token。

完整威胁边界见 [docs/security.md](docs/security.md)，架构决策见 [docs/adr](docs/adr)。

## 已知限制

V1 是面试与本地演示级的企业工程样板：单租户、单受控 Agent 编排器、纯文本知识，不包含 OCR、GraphRAG、模型微调、自治多 Agent、Kafka、Kubernetes 或生产级高可用。模型答案仍具有概率性，引用和人工确认用于控制风险，不代表自动事实保证。详见 [docs/known-limitations.md](docs/known-limitations.md)。
