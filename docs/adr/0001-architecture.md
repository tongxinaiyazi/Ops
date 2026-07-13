# ADR 0001: Adopt a modular monolith for AgentOps

- Status: Accepted
- Date: 2026-07-10

## Context

智维云 AgentOps must demonstrate an enterprise IT service-desk workflow without
turning a student project into an operationally expensive distributed system.
The core path crosses identity, tickets, knowledge, retrieval, an AI agent and
auditing, so accidental coupling is the main architectural risk. At the same
time, the project needs one deployable application that can be developed and
demonstrated on a laptop.

## Decision

Build a Java 21 and Spring Boot modular monolith with a separate Vue 3 web
application. The backend is divided by business capability:

- `identity`: users, departments, RBAC and sessions;
- `ticket`: tickets, status transitions, activities and SLA data;
- `knowledge`: source documents, versions, publication and indexing jobs;
- `rag`: parsing, chunking, embeddings, retrieval and citations;
- `agent`: conversations, bounded runs, tools and action proposals;
- `audit`: business audits, sanitized agent traces and operational evidence;
- `shared`: only stable cross-cutting primitives and infrastructure contracts.

Each capability follows `api -> application -> domain`; infrastructure
implements ports owned by the application layer. A module must not call another
module's mapper. Cross-module work goes through a narrow application port and is
orchestrated in an explicit transaction boundary.

MySQL is the system of record for permissions, tickets, document publication,
index-job state, action proposals, idempotency records and audits. Redis is an
expiring accelerator for caches, rate limits, recent context and SSE replay; it
must never be the only copy of business state. Milvus contains a rebuildable
vector projection of published knowledge.

The application exposes versioned `/api/v1` REST endpoints and SSE run events.
All object access is authorized on the server using owner, department and role
scope. Writes use Bean Validation, idempotency records and optimistic locking.
Domain methods own state transitions. Long-running model or vector calls stay
outside database transactions.

## Runtime topology

The V1 developer topology contains:

1. one Spring Boot process;
2. one statically built Vue application, served by Vite during development and
   Nginx in a packaged environment;
3. the existing local MySQL and Redis services;
4. a Docker Compose Milvus standalone stack backed by etcd and MinIO.

`deploy/compose.yml` deliberately keeps the bundled Redis behind the
`bundled-redis` profile and maps it to host port `16379`. This avoids colliding
with the Redis 8 instance already available on `6379`. Milvus gRPC is bound only
to loopback on `19530`; its `9091` health port remains inside the Compose
network.

The Compose file is a local-development topology, not production hardening.
Production deployment must supply secrets externally, enable appropriate
authentication and TLS, restrict network policy, define backups and size
resource limits from measured load.

## Consequences

- Business boundaries remain visible and testable while local startup stays
  manageable.
- MySQL-backed workflows can recover after Redis or Milvus interruption.
- A future service extraction remains possible at application ports, but V1
  accepts a shared process and release cadence.
- Architectural tests are required to prevent package cycles and mapper access
  across capabilities.
- The system cannot claim distributed transactions across MySQL and Milvus;
  durable index jobs, deterministic chunk identities and retries provide
  eventual consistency instead.

## Rejected alternatives

- Microservices were rejected for V1 because deployment, tracing, consistency
  and contract overhead would obscure the business and AI safety work.
- Browser, Redis or Milvus state as the source of truth was rejected because it
  cannot provide the required authorization, audit and recovery guarantees.
- Direct controller-to-mapper flows were rejected because they bypass domain
  state rules and make cross-cutting security inconsistent.
