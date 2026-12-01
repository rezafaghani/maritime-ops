# Native handheld client

## Status

Proposed for Phase 7

## Context

Field workflows need scanning and persistent offline work.

## Decision

Use Kotlin/Compose, Room, WorkManager and scanner adapters.

## Alternatives

Flutter or a browser PWA.

## Consequences

Keep pending operations until acknowledged and surface conflicts. Future vendor adapters share the scanner interface.
