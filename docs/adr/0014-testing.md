# Local infrastructure-dependent tests

## Status

Accepted

## Context

CI must avoid starting infrastructure.

## Decision

Use Surefire on every build and opt-in Failsafe for local Testcontainers.

## Alternatives

Run acceptance suites on GitHub Actions.

## Consequences

Maintainers execute local acceptance checks before completing features.
