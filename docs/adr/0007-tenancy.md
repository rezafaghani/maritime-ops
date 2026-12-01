# Tenant authorization

## Status

Proposed for Phase 2

## Context

Organizations need private and explicitly shared resources.

## Decision

Validate membership and resource grants in each service.

## Alternatives

Gateway-only checks or a database per organization.

## Consequences

Tenant scope must be covered by negative tests. Ownership migration needs a policy for existing local data.
