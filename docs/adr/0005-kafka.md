# Kafka integration

## Status

Accepted for Phase 2B

## Context

Later workflows need durable asynchronous delivery.

## Decision

Use Kafka with versioned JSON Schema envelopes and aggregate partition keys.

## Alternatives

HTTP-only coordination or a work queue.

## Consequences

Consumers handle duplicates and replay. Retention and compatibility are decided per topic.
