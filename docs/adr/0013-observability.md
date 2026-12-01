# Observability stack

## Status

Accepted

## Context

The first service needs actionable runtime signals.

## Decision

Scrape Micrometer with Prometheus and use OTLP with Collector, Tempo, Loki and Grafana.

## Alternatives

Use a Java agent or scrape stdout with a container runtime integration.

## Consequences

Use bounded metric labels and correlate via trace IDs. Alloy enters with Kubernetes.
