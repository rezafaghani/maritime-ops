# Transactional outbox

## Status

Proposed for Phase 3

## Context

A database commit and message publication can fail independently.

## Decision

Persist events with aggregate changes and publish asynchronously.

## Alternatives

Direct dual writes or distributed transactions.

## Consequences

Consumers deduplicate delivery. Monitor lag and maintain ordering per aggregate.
