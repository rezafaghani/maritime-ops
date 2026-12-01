# Independent services by bounded context

## Status

Accepted

## Context

Maritime operations have distinct owners and workflows.

## Decision

Introduce each service with a working workflow and owned data.

## Alternatives

A modular monolith reduces operational overhead.

## Consequences

Service boundaries can scale independently. Cross-context consistency requires explicit coordination.
