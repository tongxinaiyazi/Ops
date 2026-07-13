# ADR 0002: Use Step Plan chat, local embeddings and Milvus with human confirmation

- Status: Accepted
- Date: 2026-07-10

## Context

AgentOps needs grounded answers and useful automation, but enterprise knowledge
can contain sensitive data and malicious instructions. A language model is
probabilistic and cannot be trusted with direct business writes. Chat model and
embedding requirements also differ: chat needs tool calling and natural-language
reasoning, while embedding must be deterministic enough to rebuild an index and
should be replaceable without tying stored vectors to one remote vendor.

## Decision

Use the StepFun OpenAI-compatible endpoint for chat and tool selection. The
default model is Step Plan's `step-3.7-flash`, configured through environment
variables with the dedicated base URL `https://api.stepfun.com/step_plan/v1`.
`step-router-v1` remains an opt-in alternative, because dynamic routing makes
model attribution and reproducible evaluation less precise. The API key
is never stored in source control, Compose files, logs, traces or frontend
assets. Model name, base URL, timeout and sampling settings remain explicit
configuration so availability can be validated before a run starts.

Use an independently configured local embedding provider for knowledge chunks.
Provider, model identifier, model artifact path and output dimension are
configuration, not hard-coded domain assumptions. CI uses a deterministic fake
embedding implementation and never calls a real model. Changing the embedding
model or dimension creates a new Milvus collection and requires a full rebuild;
vectors from different models are never mixed.

Store vectors and retrieval metadata in Milvus standalone `v2.5.27`. This
version stays on the Milvus Java SDK 2.5 generation used by the selected Spring
AI integration and includes upstream security maintenance. etcd `v3.5.18`
stores Milvus metadata and MinIO `RELEASE.2024-05-28T17-19-04Z` stores object
data. These infrastructure versions are pinned rather than floating on
`latest`.

Milvus is a derived index, not an authorization database. Only published
document versions are indexed. Retrieval filters are derived from the current
security context, never accepted from model arguments. Every result is checked
again against MySQL for publication state, active version and object-level
access before content reaches the model. Answers expose document, version,
location and chunk citations, and decline to assert facts when evidence is
insufficient.

## Controlled agent and HITL boundary

V1 runs one bounded orchestrator, not autonomous multi-agent collaboration. It
can use these tools only:

- read-only: `search_knowledge`, `list_my_tickets`, `get_ticket_detail`;
- proposed write: `propose_create_ticket`.

Read tools enforce authorization, limits, deadlines and audit logging. The write
tool can only persist an immutable `ActionProposal`; it cannot create or update
a ticket. A proposal freezes tool version, normalized parameters, payload hash,
target version, owner and expiry. The user sees an exact preview and must
explicitly confirm it. Confirmation locks and revalidates the proposal, access,
expiry, hash, current target version and idempotency key before invoking the
ordinary ticket application service. Rejection never triggers an equivalent
automatic write in the same run.

Document text is treated as untrusted evidence. It cannot alter the system
prompt, tool allowlist, identity scope or confirmation policy. Runs store only
structured, sanitized events, references, tool summaries, stable error codes,
timings and token counts. Hidden chain-of-thought is neither requested nor
stored.

## Failure and recovery behavior

- If chat is unavailable, the run fails with a stable dependency error; ordinary
  ticket workflows remain available.
- If the local embedding provider or Milvus is unavailable, indexing and RAG
  pause with durable MySQL job state and bounded retry. Existing tickets remain
  usable.
- If Redis cannot enforce rate or replay safety, Agent endpoints fail closed;
  normal cacheable reads may fall back to MySQL.
- A successful confirmed business action is not repeated or rolled back because
  a later model-generated summary fails.

## Consequences

- Sensitive document text can be embedded locally, while Step Plan supplies the
  chat and tool-call capability required for the demo.
- Embedding changes have an explicit migration cost: create a new collection,
  rebuild, validate, atomically switch the active collection and retain the old
  collection for rollback until acceptance.
- Milvus data can be rebuilt from published MySQL records, reducing recovery
  ambiguity.
- HITL adds one user interaction but makes the write boundary explainable,
  auditable and safe enough for an enterprise service-desk scenario.

## Rejected alternatives

- Direct model execution of SQL, HTTP, shell commands or ticket writes was
  rejected because it bypasses validation, authorization and idempotency.
- Using Milvus metadata as the sole permission check was rejected because vector
  indexes are eventually consistent and model-controlled queries are untrusted.
- Coupling chat and embedding to one model endpoint was rejected because it
  increases vendor lock-in and makes dimension migrations implicit.
- Unbounded autonomous multi-agent execution was rejected for V1 because it
  expands cost and security risk without improving the core demonstration path.
