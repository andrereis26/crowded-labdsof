# ADR 0022: Service credentials for the broker and the metrics

- Status: accepted
- Date: 2026-12-08
- Deciders: Crowded team

## Context

The backend services never call each other over HTTP: everything between them goes through RabbitMQ ([ADR 0003](0003-rabbitmq-for-asynchronous-messaging.md), [API Outline](../api-outline.md)). Their only internal endpoints are the actuator's health and metrics, which the router does not expose. SR-012 asks that communication between backend components be authenticated, and SR-008 that the credentials stay outside the repository.

Before this decision, Core, Jobs and Notifications shared one RabbitMQ user with administrator rights. A leaked password, or a flaw in one service, let anyone on the `backend` network act as every service: publish any message, read any queue, delete the topology. `/actuator/prometheus` answered anyone on that network.

## Options considered

- **Broker:** keep the shared user and rely on the network; one user per service with permissions limited to its own exchange and queues; mutual TLS with client certificates.
- **How the users are created:** RabbitMQ's `default_users` settings; definitions imported at every boot; a one-shot job that runs `rabbitmqctl`.
- **Metrics:** keep them network-only; HTTP Basic for Prometheus; tokens from Core.

## Decision

### One RabbitMQ user per service

| User | Configure | Write | Read |
|---|---|---|---|
| `crowded_core` | `crowded.events`, `core`, `core.reports` and their `.dlq` | `crowded.events`, `core`, `core.reports`, the default exchange | `crowded.events`, `core`, `core.reports` |
| `crowded_jobs` | `crowded.events`, `jobs`, `jobs.dlq` | `crowded.events`, `jobs`, the default exchange | `crowded.events`, `jobs` |
| `crowded_notifications` | `crowded.events`, `notifications`, `notifications.dlq` | `notifications`, the default exchange | `crowded.events`, `notifications` |
| `RABBITMQ_USERNAME` (administrator) | Everything | Everything | Everything |
| `prometheus` (tag `monitoring`) | Nothing | Nothing | Nothing; only the metrics on port 15692 |

Declaring a queue needs configure on it; binding it, write on the queue and read on the exchange; dead-lettering through the default exchange, write on that exchange. So Jobs can only publish, Notifications can only consume its queue, and neither can read or delete another service's queue. The administrator is for operators; no service uses it.

[`deployment/rabbitmq/start.sh`](../../../deployment/rabbitmq/start.sh) is RabbitMQ's entrypoint. It writes the users and permissions as definitions from the password files in `/run/secrets`, then starts the broker, which imports them at every boot: a changed password takes effect at the next deployment, and an existing data volume gets the new users. The same script runs in the Swarm, in `scripts/local/infra-up.sh` and in each service's integration tests, which connect as that service's user, so a missing permission fails a test. `default_users` was rejected because RabbitMQ applies it only to an empty node; a `rabbitmqctl` job adds a service and an ordering step to every deployment.

Mutual TLS was rejected for now: it adds a certificate authority and certificate rotation, while the traffic never leaves the VM's internal overlay network.

### Prometheus with HTTP Basic

`/actuator/prometheus` on each service needs HTTP Basic as `prometheus` with `METRICS_PASSWORD`, compared in constant time; a JWT does not open it. The health endpoints stay open, because the container health check and Docker Swarm call them without credentials and they show only `UP` or `DOWN`. RabbitMQ's metrics endpoint asks for the same user (`prometheus.authentication.enabled`). Prometheus reads the password from a Swarm secret file.

### Credentials outside the repository

Every password is a Doppler secret (`RABBITMQ_PASSWORD`, `CORE_RABBITMQ_PASSWORD`, `JOBS_RABBITMQ_PASSWORD`, `NOTIFICATIONS_RABBITMQ_PASSWORD`, `METRICS_PASSWORD`), stored as a Swarm secret and mounted as a file only in the containers that need it ([`deployment/`](../../../deployment/README.md)). Locally they are generated into the git-ignored `.env` by `scripts/local/setup.sh`, and the tests generate random ones.

## Consequences

- A service, or a stolen service password, can do only what that service does on the broker; the administrator password stays with RabbitMQ and the operators.
- A new exchange or queue needs its permission in `start.sh` in the same pull request, or the service fails at startup. The integration tests catch it first.
- Redis still has one password for every service. Separate Redis users are left for later.
- Four more secrets in Doppler; a deployment without them stops before it changes anything.
- The broker definitions hold plain passwords inside the RabbitMQ container, like the Redis config file; they are written only inside the container and readable only by the `rabbitmq` user.
