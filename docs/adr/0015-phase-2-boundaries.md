# Phase 2 ownership and delivery boundaries

## Status

Accepted

## Context

Phase 2 introduces security and independently deployable maritime capabilities. Some
contexts have coupled inputs even though their records change on different schedules.

## Decision

| Context | Owns | Dependency and trade-off |
| --- | --- | --- |
| Keycloak | Authentication and immutable subjects | Realm roles carry platform authority only |
| Organization | Organizations, memberships and collaboration grants | Resolve restricted operations authoritatively to make revocation effective on subsequent requests |
| User profile | Preferences keyed by authenticated subject | Organization preferences convey no membership |
| Reference data | Versioned and attributable shared datasets | Services validate using released snapshots where suitable |
| Shipping line | Commercial carrier profile | Organization ownership and explicit legacy adoption |
| Port | Globally identified port master data | Assign an operator without duplicating a port by tenant |
| Terminal | Operator configuration and handling capacity | Verify port before creation, project status for reads |
| Berth | Vessel compatibility and infrastructure availability | Keep reservation orchestration with later voyage workflows |
| Vessel | Vessel registers and legal owners | Keep operational assignment history with fleet |
| Fleet | Shipping-line grouping and time-bounded assignments | Verify authoritative eligibility before assignment |
| Route | Reusable port sequences with published versions | Keep voyage instances and schedules in Phase 3 |
| Audit | Append-only access-controlled event history | Consume Kafka without blocking business transactions |
| Gateway | Authenticated traffic and routing | Services independently enforce resource authorization |

Move Kafka, transactional outbox and audit foundations to Phase 2B, before event-driven
projections. Move basic Kind and Helm installation to Phase 2F. Phase 8 retains the
production-oriented operators and deployment topology.

## Alternatives

Combine port, terminal and berth in a single context until their lifecycle and throughput
diverge. Keep the requested ownership boundaries, introducing each service after its
first working business workflow is ready. Consider consolidation through a separate ADR
if observed operational cost outweighs independent ownership.

## Consequences

Each persistent service needs independent credentials and migrations. Dependency arrows
point from operational services toward organization and authoritative references.
Organization has no synchronous dependency on maritime services. Memberships and grants
can be revoked centrally. Platform administration remains distinct from organization roles.
