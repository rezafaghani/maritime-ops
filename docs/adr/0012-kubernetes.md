# Kubernetes and Helm

## Status

Accepted for Phase 2F local foundation and Phase 8 production-oriented deployment

## Context

Deployment should work across cloud providers.

## Decision

Use Kind, Helm, CloudNativePG and Strimzi.

## Alternatives

VM deployment or provider-managed dependencies.

## Consequences

Operators need storage, backup, security and upgrade runbooks.
