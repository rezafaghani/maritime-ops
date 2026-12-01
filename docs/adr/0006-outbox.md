# Transactional outbox

## Status

Accepted for Phase 2B

## Context

A database commit and message publication can fail independently.

## Decision

Persist events with aggregate changes and publish asynchronously.

## Alternatives

Direct dual writes or distributed transactions.

## Consequences

Consumers deduplicate delivery. Monitor lag and maintain ordering per aggregate.
