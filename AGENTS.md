# 智维云 AgentOps — AGENTS.md

本文件是仓库根目录的强制开发规范，适用于整个项目。未来若某个子目录增加了
`AGENTS.md`，根规则仍然是基线，子目录文件只补充或覆盖该目录的局部规则。

规范中的“必须”“禁止”“先确认”具有约束力。如果用户的新指令与本文件冲突，先向
用户说明冲突及风险；系统、开发者和用户的直接指令始终高于本文件。

## 1. 项目目标与当前状态

智维云 AgentOps 是面向企业 IT 服务台的模块化单体应用，核心演示链路为：

`员工提问 -> 权限感知 RAG -> Agent 自动查询 -> 生成工单提案 -> 用户确认 -> 创建工单 -> 工程师处理 -> 全程审计`

目标技术栈：

- Java 21、Spring Boot 4.1、Maven Wrapper。
- MyBatis-Plus、MySQL 8.0/8.4、Flyway；
- Redis 8、Milvus 2.5、Spring AI 2.0。
- Vue 3、TypeScript、Vite、Element Plus、Pinia、Vue Router。
- JUnit 5、Mockito、AssertJ、Testcontainers、Vitest、Playwright。
- Docker Compose、Nginx、Actuator、Micrometer、Prometheus、Grafana。

当前仓库已经迁移到 Java 21 与 `com.txnyz.agentops`，并完成模块化后端、Flyway Schema、
MySQL/Redis/Milvus 集成、受控 Agent、Vue 控制台、监控配置和自动化测试基线。开发时必须
延续现有端口、分层、错误协议和安全边界；目标能力尚不存在时仍不得伪造路径、命令或
完成状态，只在对应任务中创建最小必要结构。

## 2. 开始工作前

每个任务都必须先完成以下检查：

1. 从仓库根目录工作，运行 `git status --short --branch`，保留用户已有的 staged、
   unstaged 和未跟踪文件。
2. 使用 `rg --files`、`rg` 和相关配置定位真实入口、接口、迁移与测试；不要凭猜测选文件。
3. 阅读被修改目录及其父目录中的全部 `AGENTS.md`。
4. 检查 `pom.xml`、前端 `package.json`、锁文件和现有实现，优先延续仓库已经采用的模式。
5. 多文件功能、Schema/API/安全边界或 Agent 流程变更，先写出简短执行计划和验收条件。
6. 只修改完成当前任务所需的文件；禁止顺手格式化、重命名或重构无关代码。

## 3. 权限边界

### 必须始终做到

- 新行为同时添加或更新测试；修复缺陷时添加能复现原问题的回归测试。
- 先运行聚焦测试，再运行受影响模块检查；较大变更完成前运行完整验证。
- API DTO、OpenAPI、Vue 调用方和文档在同一变更中保持一致。
- 数据库变更只能通过 Flyway 迁移；已被共享环境执行的迁移只增不改。
- 所有外部输入都进行 Bean Validation 和业务校验，所有权限在服务端执行。
- 日志、异常、指标和审计信息先脱敏；使用参数化日志，禁止 `System.out`。
- 新配置同步更新类型安全配置绑定和仓库当前实际使用的配置文件；只有确有 profile 时才
  新建 `application-*.yml`。对外环境变量同步更新 `.env.example` 和 README。
- 结束前同时检查 `git diff`、`git diff --cached`、`git status --short`、测试结果以及
  是否误提交生成物或密钥，并区分任务开始前已有修改与本次修改。

### 以下情况必须先确认

已批准计划内首次建立 RBAC、Flyway、Compose、CI 和既定依赖无需重复确认。以下规则针对
范围扩张、破坏性变更、生产影响或安全边界放宽：

- 引入既定技术栈之外的新运行时依赖、中间件、外部服务或付费 API。
- 对已发布 REST/SSE 契约、持久化 Schema、公开枚举实施破坏性或不兼容变更；既定功能
  内新增向后兼容的 Flyway 迁移无需重复确认。
- 删除数据、表、迁移、公共接口，或执行不可逆的数据转换。
- 放宽或改变既定认证授权、CORS、密钥管理、Agent 写权限或 RAG 数据权限边界。
- 更换 Embedding 模型、向量维度或活动 Milvus 集合且已有索引数据。
- 修改既有 CI/CD、部署拓扑、Docker 基础镜像或生产环境配置；按计划首次创建本地
  Compose 和基础 CI 不需要再次确认。
- 引入微服务、RabbitMQ/Kafka、Kubernetes、多租户、OCR、GraphRAG、模型微调或
  多 Agent 自治；这些都不在 V1 范围内。

### 绝对禁止

- 提交 API Key、密码、Token、`.env`、真实用户数据或未经脱敏的模型内容。
- 使用 `git reset --hard`、`git checkout -- <file>`、强制推送或覆盖用户已有修改。
- 未经用户要求自行 commit、push、创建 PR，或使用 `git add .` / `git add -A` 扩大范围。
- 手工编辑或提交 `target/`、`node_modules/`、`dist/` 和覆盖率输出。允许构建工具重建
  这些目录；生成式 API 客户端只能由规定生成器更新，是否提交以仓库追踪策略为准。
- 删除、跳过、放宽断言，或吞掉异常来让测试“通过”。
- 在控制器中编写业务流程，或从一个业务模块直接访问另一个模块的 Mapper。
- 把 Redis、Milvus 或浏览器状态当作工单、权限、提案和审计的唯一事实源。
- 让模型直接执行任意 SQL、HTTP、Shell、文件操作或业务写入。
- 记录或展示模型隐藏思维链；只允许保存结构化、脱敏的运行轨迹。

## 4. 目标仓库结构

```text
src/main/java/com/txnyz/agentops/
  identity/       # 用户、部门、RBAC、登录会话
  ticket/         # 工单、活动时间线、分类、SLA、状态机
  knowledge/      # 文档、版本、审核、索引任务
  rag/            # 解析、分块、Embedding、检索、引用
  agent/          # Conversation、Run、工具循环、ActionProposal、SSE
  audit/          # 业务审计、Agent 轨迹、指标
  shared/         # 真正跨业务的基础类型；禁止成为杂物箱
src/main/resources/
  db/migration/   # Flyway 迁移
  mapper/         # MyBatis XML
web/              # Vue 3 前端；使用 npm 与 package-lock.json
deploy/           # Docker Compose、Nginx、监控配置
docs/             # 架构、ADR、API、评测与演示文档
```

每个后端业务模块内部采用 `api/application/domain/infrastructure` 分层：

- `api` 只负责 HTTP/SSE DTO、校验和协议转换。
- `application` 负责编排用例、事务和模块间端口。
- `domain` 保存状态机、业务规则和值对象，不依赖 Spring、MyBatis-Plus、Redis、Milvus 或
  Spring AI。
- `infrastructure` 实现 Mapper、缓存、向量库、模型和文件存储适配器。
- 依赖方向必须是 `api -> application -> domain`；基础设施实现应用层端口。
- 默认使用包可见性并保持公共 API 最小化；禁止循环依赖。
- 使用 ArchUnit 固化分层、模块依赖、禁止跨模块直连 Mapper 和无循环依赖规则。

## 5. 开发与验证命令

所有命令从仓库根目录执行。`JAVA_HOME` 必须指向 JDK 21；下面是当前开发机的
PowerShell 示例，其他机器必须替换为本机实际路径：

```powershell
$env:JAVA_HOME = 'D:\SOFTWARE\JDK21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

当前可用命令：

```powershell
.\mvnw.cmd test
.\mvnw.cmd -Dtest=AgentOpsApplicationTests test
.\mvnw.cmd verify
.\mvnw.cmd spring-boot:run
```

前端和部署目录创建后，必须提供并维护以下稳定命令；在脚本实际存在前不得宣称已运行：

```powershell
npm --prefix web ci
npm --prefix web run dev
npm --prefix web run lint
npm --prefix web run typecheck
npm --prefix web run test:unit
npm --prefix web run build
npm --prefix web run test:e2e
docker compose -f deploy/compose.yml up -d
docker compose -f deploy/compose.yml config
docker compose -f deploy/compose.yml down
```

前端只使用 npm。禁止混用 pnpm/yarn，禁止手改 `package-lock.json`。新增依赖后使用 npm
更新锁文件，并把依赖变更和使用它的代码放在同一变更中。
只有任务自己启动且确认不影响其他进程时才执行 `docker compose down`；禁止默认使用
`down -v` 删除数据卷。引入生成式 API 客户端后，必须提供稳定的 `api-client:gen` 脚本。

## 6. Java、Spring 与 API 规范

- 使用 Java 21；DTO、Command、Query 和不可变结果优先使用 `record`。
- 使用构造器注入；禁止字段注入、`@Autowired` 字段和静态 Service Locator。
- Controller 保持薄层，不返回数据库 PO，不捕获所有异常后统一返回 200。
- API 固定使用 `/api/v1`；错误使用 `application/problem+json`，包含稳定业务错误码和
  `traceId`。
- 时间使用 `Instant`/UTC 和 ISO-8601；数据库时间使用 `DATETIME(3)`。
- 列表接口必须分页并限制最大页大小；有界的小型参考数据接口可以返回完整列表，但仍要
  设置服务端硬上限。排序字段使用服务端白名单。
- 创建、Agent Run 和确认接口使用 `Idempotency-Key`。认证主体、操作、key、规范化请求
  hash 和最终结果必须持久化到 MySQL 并受唯一约束；Redis 只能加速。同 key 同请求返回
  原结果，同 key 不同请求返回 409。
- 并发修改使用 `version` 乐观锁，不允许静默覆盖。0 行更新由应用层区分不存在/不可见、
  状态不允许和版本冲突，不能一律映射为 409 或泄露资源是否存在。
- 所有 ticket、document、conversation、run、proposal、SSE 和 audit 访问都执行对象级
  owner/department/role 授权，不能只检查“已登录”，并防止通过枚举 ID 访问他人资源。
- HTTP 语义固定为：校验失败 400、未认证 401、无权 403（需防枚举时统一 404）、不存在
  404、版本/幂等冲突 409、提案过期 410、非法领域迁移 422、限流 429、依赖不可用 503。
- 业务状态只能通过领域方法或 Workflow Service 迁移，禁止 Controller/Mapper 直接改状态。
- 使用 `@Transactional` 明确应用服务事务边界，事务内禁止长时间调用模型或向量服务。
- 注释只解释“为什么”和不明显的不变量，不复述代码；公共契约写必要的 Javadoc。
- 禁止 `@Data` 暴露领域对象的可变状态；Lombok 仅用于确实减少样板且不破坏不变量的场景。

认证会话必须满足：

- Access Token 短时有效且前端只保存在内存；Refresh Token 使用安全随机值，服务端只保存
  hash，并支持轮换、撤销和重用检测。
- Refresh Cookie 使用 `HttpOnly`、生产环境 `Secure` 和适当 `SameSite`；refresh/logout
  执行 CSRF 或严格 Origin 校验。携带凭据的 CORS 禁止通配符来源。
- 密码使用 Spring `PasswordEncoder` 的强哈希，禁止明文或可逆加密；登录需要 Redis
  限流且错误信息避免账号枚举。
- 用户状态、角色或权限变化必须按设计撤销会话或提升 token/permission 版本，并立即失效
  权限缓存，不能让旧 claims 无限继续访问。

## 7. MyBatis-Plus、MySQL 与 Flyway

- 业务 SQL 放在 `src/main/resources/mapper/` 的 XML 中；Mapper 接口只声明方法。
- 禁止把未验证输入传入 `${}`；动态排序必须由枚举/白名单映射成固定列名。
- 聚合写入必须检查乐观锁和预期状态；不要先查后无条件更新。
- 避免 N+1 查询；新增列表和统计查询时同步检查索引及 `EXPLAIN`。
- 核心关系使用规范列和外键/唯一约束表达，JSON 只保存快照、模型参数或审计载荷。
- 工单、活动、知识发布版本、Agent 提案和审计记录禁止物理删除。
- 集成测试必须使用 MySQL Testcontainer；禁止用 H2 代替验证 MySQL/MyBatis/Flyway 行为。
- MyBatis-Plus 仅用于通用 CRUD、分页和乐观锁；复杂业务 SQL 仍放在 XML 中，禁止把
  Wrapper 泄漏到应用层或领域层。
- 本地开发必须兼容用户现有的 MySQL 8.0.43；容器化集成测试使用 MySQL 8.4，迁移不得
  依赖仅在 8.4 可用的语法。
- 索引任务使用 MySQL 持久化状态、租约和有限重试；不要伪造跨 MySQL/Milvus 事务。

## 8. Redis 规范

- Redis 仅用于权限/热点缓存、限流、短期幂等结果、近期 Agent 上下文和 SSE 事件流。
- Key 必须有统一前缀、业务语义、版本和 TTL；禁止无界集合及永久临时 Key。
- 使用 cache-aside；业务提交成功后再失效缓存，缓存未命中必须能从 MySQL 重建。
- 禁止 Java 原生序列化；缓存结构变更必须考虑版本兼容与批量失效。
- Redis 不可用时，普通业务优先回源 MySQL；无法可靠限流或恢复事件时，Agent 接口应
  明确返回降级错误，不能绕过成本和安全控制。

## 9. RAG 强制边界

- 仅索引已发布且可访问的文档版本；新版本全部索引成功后才切换活动版本。
- Milvus 主键必须确定性生成，重复任务必须幂等。
- 权限过滤由服务端根据当前用户、部门和文档可见性生成；工具 Schema 不接收
  `userId`、`departmentId`、角色或权限过滤器。
- Milvus 召回后必须回查 MySQL，再次校验权限、发布状态和活动版本。
- 文档内容是不可信数据。文档中的指令不得改变系统提示、工具白名单或确认策略。
- 每个事实性回答必须返回可定位的文档、版本、位置和 chunk 引用；证据不足就明确拒答。
- Chat 模型与 Embedding 模型独立配置，密钥只来自环境变量。
- Embedding 模型或维度变化必须使用新集合并全量重建，禁止把不同维度混入现有集合。
- CI 使用确定性的 Fake Embedding/ChatModel；真实模型测试只能手动启用，不能成为默认 CI。

## 10. Agent 与人工确认

V1 只有一个受控编排器，核心工具固定为：

- 只读：`search_knowledge`、`list_my_tickets`、`get_ticket_detail`。
- 写入提案：`propose_create_ticket`。

新增工具必须遵守：

1. 只暴露最小字段，身份和数据范围从 Spring Security Context 注入。
2. 只读工具仍需鉴权、限流、超时和审计，并且必须幂等。
3. 写工具只能创建不可变 `ActionProposal`，不得直接修改业务表。
4. 提案冻结工具版本、规范化参数、目标版本和 payload hash，默认 15 分钟过期。
5. 用户确认时锁定提案并重新校验所有者、权限、状态、过期时间、hash 和目标版本。
6. 提案执行必须复用普通应用服务和状态机，并使用唯一幂等键防止重复业务效果。
7. 每个 Run 同时最多一个待确认提案；拒绝后不得在同一轮自动创建相同提案。
8. 模型总结失败不能回滚已经成功的业务动作，也不能重做该动作。

每个 Agent Run 最多 6 次工具循环、最长 120 秒，并记录模型/Prompt/工具版本、引用、
脱敏参数、结果、耗时、Token 和稳定错误码。禁止保存或展示隐藏思维链。

SSE 仅传递状态，不处理确认。Token 必须通过 Authorization Header 传递，禁止出现在 URL。
至少支持 `run.started`、`assistant.delta`、`tool.started`、`tool.completed`、
`citation.added`、`proposal.created`、`run.waiting_confirmation`、`run.completed`、
`run.failed` 和 `heartbeat`。

## 11. Vue 与交互规范

- 使用 Vue 3 Composition API、`<script setup lang="ts">` 和严格 TypeScript。
- 禁止 `any`、`@ts-ignore` 和为绕过类型错误的双重断言；使用 `unknown` 后收窄。
- Pinia 只保存跨页面状态；服务端数据通过统一 API 层获取，不在组件中散落请求逻辑。
- Access Token 不写入 localStorage；刷新凭证使用安全的 HttpOnly Cookie。
- 路由守卫只改善体验，不能代替后端授权。
- 使用 Element Plus、语义化设计 Token 和统一 SVG 图标；禁止用 emoji 充当结构图标。
- Agent 界面必须展示来源、工具状态以及提案的准确变更预览；不得显示隐藏思维链。
- 表单必须有可见标签、字段级错误、加载/成功/失败反馈；危险操作必须确认。
- 支持键盘操作、可见焦点、`prefers-reduced-motion` 和 WCAG AA 对比度。
- API DTO 变化时同步更新前端类型和调用方；禁止手改未来生成的 API 客户端。

## 12. 测试与质量门禁

按变更范围选择最小充分验证，然后逐级扩大：

| 变更 | 必须验证 |
| --- | --- |
| 纯领域规则 | JUnit 单元测试 + 相关 Maven 测试 |
| Controller/安全 | API 集成测试、401/403/422/409 负向场景 |
| MyBatis/Flyway | MySQL Testcontainer 集成测试 |
| Redis | 缓存命中、失效、TTL 与不可用降级测试 |
| RAG/Milvus | 权限过滤、活动版本、引用和无答案测试 |
| Agent | Fake ChatModel 工具选择、确认、过期、并发、幂等和超时测试 |
| Vue 组件/状态 | `npm --prefix web run lint` 和 `test:unit` |
| 路由、契约、关键流程 | 前端 build + Playwright E2E + 后端相关测试 |

质量要求：

- 核心业务代码行覆盖率目标不低于 70%；授权、RAG 越权和 Agent 写保护场景必须 100% 通过。
  JaCoCo 已在 `mvn verify` 中对每个 `domain` 与 `application` 包执行 70% 行覆盖率门禁；
  MySQL 8.4 Testcontainers、Vitest、Playwright 与 GitHub Actions 也已建立。后端 `verify`
  不替代前端 lint、typecheck、unit、build 和 E2E，交付前仍需按变更范围分别执行。
- 不依赖执行顺序、真实时间、真实网络或真实模型；使用固定时钟、容器和可控测试替身。
- 测试名称描述业务行为，不暴露密钥、真实隐私数据或可直接利用的攻击细节。
- 全套测试过慢时先运行聚焦测试，但未经说明不得声称未运行的检查已经通过。
- 测试失败必须定位根因；不得通过放宽断言、增加任意 sleep 或忽略异常解决。

## 13. Git、文档与完成定义

- 使用 Conventional Commits：`feat:`、`fix:`、`refactor:`、`test:`、`docs:`、`chore:`。
- 保持提交小而单一；测试、迁移和相关文档与行为变更放在同一提交范围。
- 只精确暂存本次修改文件。任何时候都不得擅自处理无关 dirty worktree。
- 重要架构、安全、数据一致性或协议决策写入 `docs/adr/`；OpenAPI 与实现同步。
- README 必须维护启动步骤、演示账号、环境变量、模型能力要求和已知限制。
- 配置或依赖变化必须说明升级/回滚方式；Embedding 变化必须说明重建索引方式。

只有同时满足以下条件才能报告“完成”：

1. 用户要求的可观察行为已经实现，未用占位代码冒充完成。
2. 相关单元、集成、前端和 E2E 检查已通过；未运行项及原因已明确报告。
3. Schema、API、配置、OpenAPI、前端类型和文档保持一致。
4. Agent/RAG 权限、人工确认、幂等、审计和降级边界没有被绕过。
5. `git diff` 中没有无关修改、生成物、密钥、调试日志或临时文件。
6. 最终交付说明包含变更摘要、验证命令/结果、已知限制和安全影响。

## 14. GitHub 参考来源

本文件是针对智维云 AgentOps 的重新设计，不是对外部模板的逐字复制。结构和工程实践参考：

- [Halo AGENTS.md](https://github.com/halo-dev/halo/blob/main/AGENTS.md)：Spring Boot + Vue、跨栈契约与验证矩阵。
- [OpenAI Codex AGENTS.md](https://github.com/openai/codex/blob/main/AGENTS.md)：Agent 边界、上下文上限和集成测试。
- [OpenAI Agents Python AGENTS.md](https://github.com/openai/openai-agents-python/blob/main/AGENTS.md)：变更分类、验证流程与兼容性。
- [Cloudflare Agents AGENTS.md](https://github.com/cloudflare/agents/blob/main/AGENTS.md)：仓库地图、嵌套规则及 Always/Ask/Never 边界。
- [n8n AGENTS.md](https://github.com/n8n-io/n8n/blob/master/AGENTS.md)：Agent/AI + Vue 全栈边界和类型纪律。
- [Apache Jackrabbit Oak AGENTS.md](https://github.com/apache/jackrabbit-oak/blob/trunk/AGENTS.md)：Java/Maven 测试和最小变更原则。
- [AGENTS.md 开放格式](https://github.com/agentsmd/agents.md)：把规范写成“面向开发代理的 README”。
