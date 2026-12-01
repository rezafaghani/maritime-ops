# Local stack runbook

## Verify telemetry

Run `make up` and then `make observability-check`. The latter creates and retrieves a
synthetic record, checks the Prometheus target and HTTP metrics, matches a request's
trace ID between Loki and Tempo, and verifies Grafana provisioning and alert evaluation.

Open the shipping-line dashboard to see HTTP rates, mean latency, JVM memory, JDBC
connection usage and logs. Expand an operation log to follow its Trace link into Tempo.
Prometheus evaluates a one-minute availability alarm and five-minute thresholds of
2% server errors and 500 ms mean latency. These are local baseline thresholds. A
production SLO and Alertmanager delivery policy require measured workload and operators.

The local versions are PostgreSQL 18.1, Prometheus 3.8.0, Grafana 12.3.0, Loki 3.6.1,
Tempo 2.9.0, and OpenTelemetry Collector Contrib 0.141.0. Traces sample every HTTP
request in development. Kafka, Alloy and Kubernetes alerts enter with later infrastructure.

## PostgreSQL backup and restore

Run from the root with a running database. The commands use the local PostgreSQL
bootstrap account, which also owns the development database. Protect off-machine backups as sensitive data.

```bash
umask 077
docker compose exec -T postgres pg_dump -U shipping_line -Fc shipping_line > shipping-line.dump
docker compose exec -T postgres createdb -U shipping_line shipping_line_restore
docker compose exec -T postgres pg_restore --exit-on-error -U shipping_line \
  -d shipping_line_restore < shipping-line.dump
docker compose exec -T postgres psql -U shipping_line -d shipping_line_restore \
  -c 'SELECT count(*) FROM shipping_line'
```

Restore into a separate database and compare expected records before switching any
connection settings. Keep the original data volume during verification. Compose shutdown
preserves the database volume, while telemetry storage is disposable.
