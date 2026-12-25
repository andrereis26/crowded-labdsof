# Observability

The observability stack ([ADR 0009](../../docs/deliverables/adr/0009-observability-stack.md)): Prometheus, Loki, Alloy and Grafana. [`docker-compose.observability.yml`](docker-compose.observability.yml) adds them to [`docker-compose.swarm.yml`](../docker-compose.swarm.yml): `remote-deploy.sh` deploys both on every release, and `scripts/local/stack-up.sh --with-observability` adds it to the local stack. Each file below is mounted read-only as a Swarm config, named after a hash of this folder.

| Path | Contents |
|---|---|
| `prometheus/prometheus.yml` | Scrape targets: every replica's `/actuator/prometheus` (Core, Jobs, Notifications) and RabbitMQ's per-queue counts, as the user `prometheus` with the `METRICS_PASSWORD` secret ([ADR 0022](../../docs/deliverables/adr/0022-service-credentials-for-the-broker-and-metrics.md)) |
| `loki/loki.yml` | One Loki process on the local disk; logs are kept 14 days |
| `alloy/config.alloy` | Every container of the stack to Loki, labelled `service` and `stream`, and `level` for the services' JSON lines |
| `grafana/datasources.yml` | Prometheus and Loki; a `traceId` in a log line links to every line of that trace |
| `grafana/dashboards.yml` and `grafana/*-dashboard.json` | The dashboards below |

Grafana is served by the router at `/grafana/`, with its own sign-in: `admin` and `GRAFANA_ADMIN_PASSWORD` (from Doppler, or `.env` locally). Prometheus keeps 15 days of metrics, at most 4 GB. Dashboards are JSON provisioned from `grafana/` and read-only in Grafana:

- *Service levels*, the operational dashboard: the current value of each service-level indicator against its target, then each over time.

  | Indicator | From | Target |
  |---|---|---|
  | Notification latency (p95) | `crowded_notification_latency_seconds` | 1 minute |
  | Weather-warning detection lag | `crowded_weather_warnings_age_seconds`, the least of the Jobs replicas | 10 minutes |
  | Failed jobs | `rabbitmq_detailed_queue_messages` of the `*.dlq` queues | 0 |
  | AI latency (p95) and error rate | `crowded_ai_requests_seconds`, by `use` | |

  Below them, the push attempts by outcome and whether Prometheus reaches each service and RabbitMQ (`up`).
- *Performance* shows how long requests take (p95) against the 2-second target, and ticket imports against 30 seconds, then the failed requests, the slowest ones, the traffic, and the two resources that run out first: database connections and processor. Live streams are left out, as they stay open. [The load test](../../evaluation/performance/README.md) fills it.
- *Notifications* shows the notification latency next to the push attempts by outcome.
- *Audit log* shows the audited actions over time and each entry with who did it, for one event or one user when its id is filled in. It reads Core's log (`audit.*`), kept 14 days and without the entries' details; the audit log itself is in the database, and an administrator reads it with `GET /admin/events/{eventId}/audit-log`.

A stopped dependency shows on *Service levels*:

| Stopped | What changes |
|---|---|
| FCM, or push off | Push attempts `retrying`, then `abandoned` |
| IPMA | The detection lag climbs past 5 minutes, then past 10 |
| Groq | The AI error rate, on the next alert draft or ticket import |
| RabbitMQ | It shows `down`; nothing reaches Notifications, and the notification latency jumps once it is back |
| A service | It shows `down` |

## What the services give

- **Health:** `/actuator/health` reports the service and each dependency (`db`, `rabbit`, `redis`) as `UP` or `DOWN`, without details. Liveness and readiness are what the container health check calls (ADR 0011).
- **Logs:** one JSON object per line (Elastic Common Schema), with the `traceId` and `spanId` of the request or message. The trace starts at the first service a request reaches, or continues the `traceparent` header the request carries, and travels with every RabbitMQ message: Core's outbox stores it with the message, and Notifications continues it. Searching `{service=~".+"} |= "<traceId>"` in Loki shows one request across services. Unhandled errors are logged at `ERROR` with it: a request's, by the last-resort handler, and a message's, when it is moved to the dead-letter queue.
- **Metrics:**

  | Metric | Meaning |
  |---|---|
  | `http_server_requests_seconds` | Request latency (histogram), by `uri`, `method`, `status`, `outcome` and `exception`: the error counts are its `outcome="SERVER_ERROR"` and `status="4xx"` series |
  | `logback_events_total{level="error"}` | Errors logged |
  | `crowded_notification_latency_seconds` | Notifications: from the change's commit in Core until its notifications are stored |
  | `crowded_push_attempts_total` | Notifications: push attempts by `outcome` (`sent`, `retrying`, `abandoned`, `device_removed`); `retrying` and `abandoned` rise while FCM is down or push is off |
  | `crowded_outbox_lag_seconds` | Core: from the change's commit until RabbitMQ confirmed its message |
  | `crowded_outbox_waiting_seconds` | Core: how long the oldest unconfirmed message has waited, such as while RabbitMQ is down |
  | `crowded_grouping_decisions_total` | Jobs: reports compared with an event's recent ones, `by` who decided (`ai`, `rules`, or `none` when there was nothing to compare with) and `outcome` (`grouped`, `alone`); `rules` rises while the AI is unavailable |
  | `crowded_reports_grouped_total`, `crowded_incidents_split_total` | Core: reports put into an incident, and incidents an organization split because the grouping was wrong, both by `method` |
  | `crowded_ai_requests_seconds` | Core and Jobs: requests to the AI provider (histogram), by `use` (`alert_draft`, `ticket_extraction`, `report_grouping`) and `outcome` (`success`, `error`); none while no provider is configured |
  | `crowded_weather_warnings_age_seconds` | Jobs: how long ago IPMA's warnings were last checked, or a run found no district to watch; a warning published since then is not detected yet |
  | `rabbitmq_detailed_queue_messages` | RabbitMQ: messages per queue, `notifications.dlq` included |

## Trying it locally

```bash
scripts/local/stack-up.sh --with-observability
```

Then open `http://localhost:8080/grafana/`: *Dashboards* lists *Service levels*, *Performance*, *Notifications* and *Audit log*. In *Explore*, pick Loki (`{service="core"}`) or Prometheus (`crowded_notification_latency_seconds_count`). `scripts/local/stack-down.sh` removes it with its data.
