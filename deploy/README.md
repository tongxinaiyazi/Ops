# 本地部署拓扑

`compose.yml` 是 Docker Desktop 中的单一 `agentops` 项目。默认启动 Vue/Nginx 前端、Spring
Boot 后端，以及 Milvus standalone 所需的 etcd、MinIO 与 Milvus。后端通过
`host.docker.internal` 使用宿主机现有 MySQL `Ops` 和 Redis，不复制或迁移现有业务数据。

```powershell
# 构建并启动完整应用
docker compose -f deploy/compose.yml up -d --build
docker compose -f deploy/compose.yml ps

# 可选容器 Redis（宿主机 16379）
docker compose -f deploy/compose.yml --profile bundled-redis up -d redis

# 监控
docker compose -f deploy/compose.yml --profile observability up -d
```

先运行 `scripts/configure-stepfun-api-key.cmd` 创建被 Git 忽略的 `.env.local`、`deploy/.env`
和 `deploy/prometheus/metrics-token`，然后可以双击 `scripts/start-agentops-docker.cmd`。
切换到 Docker 模式前需要停止 IntelliJ 后端和 Vite 开发服务器，释放 `8080` 与 `5173`。
Compose 项目创建一次后，会显示在 Docker Desktop 的 **Containers** 页面，可从分组级别启动或
停止。不要执行 `down -v`，除非已经确认要永久删除 Milvus、MinIO、模型、Prometheus、Grafana
或 Redis 数据卷。

所有公开端口只绑定 `127.0.0.1`。前端 Nginx 通过 Compose 内部 DNS 将 API 和 SSE 转发到
`backend:8080`，并关闭代理缓冲。Prometheus 使用只读挂载的专用 Bearer Token 从后端容器抓取
`/actuator/prometheus`，Grafana 预置匿名只读数据源和概览面板。

该 Compose 文件不是生产清单。生产环境必须外置秘密、启用 TLS 与中间件认证、收紧 Actuator、配置备份/恢复、资源限制、网络策略和高可用。
