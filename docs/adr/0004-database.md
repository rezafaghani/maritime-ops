# Database ownership

## Status

Accepted

## Context

Concurrent registration requires durable uniqueness.

## Decision

Each service owns a PostgreSQL database and credentials, with Flyway migrations.

## Alternatives

Sharing one schema simplifies joins.

## Consequences

Cross-context joins move to APIs or projections. One local server can host separate databases.
