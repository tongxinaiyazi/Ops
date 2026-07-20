# ADR 0003: Separate service requests from incident tickets

- Status: Accepted
- Date: 2026-07-14

## Context

The original service catalog only prefilled a ticket form. That is sufficient
for incidents such as network failures, but it cannot represent enterprise
requests that require business approval before the service desk may fulfil
them, such as software licences, system access, office devices and onboarding
preparation.

Treating approval fields as optional ticket columns would mix business
authorization with technical fulfilment, make object-level access difficult to
audit and encourage controllers to bypass the existing ticket state machine.
Letting an Agent submit or approve a request directly would also break the
project's mandatory human-confirmation boundary.

## Decision

Introduce a `servicerequest` business module with its own catalog, aggregate,
append-only activity timeline, application service and persistence adapter.
The module follows the same `api -> application -> domain` layering as the
other capabilities.

The initial workflow is deliberately bounded:

```text
PENDING_APPROVAL -> APPROVED -> FULFILLING -> COMPLETED
        |                |
        +-> REJECTED     +-> CANCELLED (before fulfilment)
        +-> CANCELLED
```

- the authenticated user and catalog item determine requester, department,
  approval requirement and fulfilment category; clients cannot provide an
  identity or authorization scope;
- request creation is persisted with an idempotency key, while decisions and
  fulfilment transitions use optimistic locking;
- employees can read their own requests, approvers act only inside their
  department, engineers fulfil their department, and the lead-engineer/global
  permission is explicit;
- starting fulfilment calls a narrow ticket application entry point. It
  creates one `SERVICE_REQUEST` ticket for the original requester and assigns
  it to the current authorised engineer; no module may call the ticket mapper;
- MySQL remains the source of truth for the request, linked ticket, activities
  and audit records. Redis and the browser are not workflow stores;
- the Agent may read authorised requests and create an immutable service-
  request proposal, but confirmation must execute the ordinary application
  service. The Agent cannot approve, start or complete fulfilment.

The first release uses a single departmental approval step and four typed
catalog offerings. Multi-step workflow design, delegated approval, procurement
and autonomous multi-Agent execution remain out of scope.

## Consequences

- The demo gains a complete employee-to-manager-to-service-desk path while
  preserving separation of duties and the existing ticket SLA workflow.
- A service request and its fulfilment ticket have distinct lifecycle facts;
  their unique link and append-only timelines make the hand-off auditable.
- Cross-module creation remains a local MySQL transaction in the modular
  monolith. Extracting either module later will require an outbox and an
  explicit eventual-consistency contract.
- Catalog and form expansion must use backward-compatible migrations and
  server-side validation instead of frontend-only scenario definitions.

## Rejected alternatives

- Reusing ticket categories as an approval workflow was rejected because it
  cannot enforce separation of duties or accurately represent rejection.
- A generic BPM/workflow engine was rejected because dynamic process design is
  outside V1 and would add runtime and operational complexity.
- Direct Agent submission or approval was rejected because business writes
  require an immutable proposal and explicit human confirmation.
