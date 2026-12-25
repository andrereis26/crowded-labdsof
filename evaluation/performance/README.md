# Load Test of the Principal Journeys

Shows that one node answers 95% of requests within 2 seconds, and imports a ticket within 30 seconds, while 100 participants use Crowded at the same time (NFR-009).

## What It Does

[`journeys.js`](journeys.js) runs with [k6](https://k6.io) against the local stack, whose services have the processor and memory limits of production. For 75 seconds:

- **100 participants** sign in and join an event during the first 15 seconds, then keep coming back to it as people do: their events, the event page, notifications, the change behind one. Each sends one report.
- **200 live streams** stay open, the two of each participant's open app.
- **The organization** updates the crowd level and the queues, sends alerts and changes the time, each of which notifies the 100 participants.
- **10 tickets a minute** are imported, half as a PDF and half as a picture ([`data/`](data/), an invented ticket).

It fails when any kind of request misses its target, which is stricter than the requirement: that one counts all of them together.

The API limits requests by address, and one machine plays every participant. So [`gateway.nginx.conf`](gateway.nginx.conf) serves the router's own routes and gives each participant an address: the limits stay on, one participant at a time.

## Running It

With the local stack running (`scripts/local/stack-up.sh`, and `--with-observability` to follow it in Grafana), from the repository root:

```bash
docker compose -f evaluation/performance/compose.yaml run --rm k6
```

It takes about two minutes and prints the table below. `USERS` (100) and `HOLD` (60, in seconds) change the load, e.g. `USERS=20 HOLD=20 docker compose ...`. Remove the gateway afterwards:

```bash
docker compose -f evaluation/performance/compose.yaml down
```

- The *Performance* dashboard (`http://localhost:8080/grafana/`) shows the run as the services measure it.
- The "request timeout" warnings at the end are the live streams being cut.
- It leaves the accounts `load-0001@crowded.test` and following, and one cancelled event "Teste de carga", in the local database. Never run it against an environment with real participants.
- An account signs in twice per run and Core accepts 10 sign-ins per account in 15 minutes, so wait after the fifth run in a row.

## Results

25 December 2026, 100 participants, k6 2.4.0 on the same machine as the stack (Apple M5, Docker with 10 processors and 8 GB). No request failed in any run. Each cell is p95 / slowest; bold is over the target.

| Journey | Request | Run 1 | Run 2: just restarted | Run 3: warm |
|---|---|---|---|---|
| **All** | `all but ticket imports` | 0.63 s / 2.45 s | 1.30 s / 6.12 s | 0.01 s / 0.36 s |
| Sign in | `POST /auth/login` | 1.61 s / 2.11 s | **3.25 s** / 3.89 s | 0.17 s / 0.36 s |
| Sign in | `GET /me` | 1.00 s / 1.89 s | **2.50 s** / 3.50 s | 0.00 s / 0.08 s |
| Connect to an event | `POST /connections` | 0.82 s / 1.60 s | **2.21 s** / 3.90 s | 0.00 s / 0.08 s |
| Connect to an event | `GET /me/connections` | 0.49 s / 1.49 s | 1.00 s / 3.70 s | 0.01 s / 0.07 s |
| Get notified of changes | `GET /notifications` | 0.03 s / 0.20 s | 0.07 s / 0.27 s | 0.01 s / 0.09 s |
| Get notified of changes | `POST /notifications/{id}/read` | 0.10 s / 0.30 s | 0.10 s / 0.30 s | 0.00 s / 0.10 s |
| Get notified of changes | `GET /events/{id}/changes` | 0.05 s / 1.09 s | 0.78 s / 3.29 s | 0.01 s / 0.09 s |
| Check conditions and decide | `GET /events/{id}` | 0.70 s / 2.45 s | 0.84 s / 4.52 s | 0.01 s / 0.09 s |
| Check conditions and decide | `GET /events/{id}/surveys` | 0.39 s / 2.00 s | 0.70 s / 5.20 s | 0.00 s / 0.01 s |
| Check conditions and decide | `POST /events/{id}/reports` | 1.00 s / 1.64 s | **2.58 s** / 6.12 s | 0.06 s / 0.08 s |
| Manage the event on the day | `PUT /events/{id}/crowd` | 0.30 s / 0.40 s | 1.04 s / 1.29 s | 0.01 s / 0.01 s |
| Manage the event on the day | `PUT /events/{id}/queues` | 0.48 s / 0.60 s | 0.84 s / 1.00 s | 0.11 s / 0.19 s |
| Manage the event on the day | `POST /events/{id}/alerts` | 0.56 s / 0.59 s | 0.57 s / 0.60 s | 0.01 s / 0.01 s |
| Manage the event on the day | `POST /events/{id}/changes` | 0.07 s / 0.07 s | 0.02 s / 0.02 s | 0.01 s / 0.01 s |
| Manage the event on the day | `GET /events/{id}/incidents` | 0.20 s / 0.20 s | 0.98 s / 1.49 s | 0.01 s / 0.01 s |
| Connect to an event | `POST /tickets (PDF)` | 1.71 s / 2.15 s | 8.44 s / 10.75 s | 0.31 s / 0.40 s |
| Connect to an event | `POST /tickets (picture)` | 0.86 s / 0.87 s | 11.17 s / 13.45 s | 1.79 s / 2.09 s |

**The target is met in all three runs**: 95% of requests within 0.63, 1.30 and 0.01 seconds, and ticket imports well within 30.

Run 2 was the first load after Core restarted, with 100 people signing in at once. Four kinds of request then missed 2 seconds on their own. Core used its whole processor in that first half minute, and up to 67 requests waited for a database connection: Java had not compiled the code yet, and checking a password is slow on purpose and keeps a connection while it runs. Run 3, twelve minutes later on the same containers, had none of it. Two more runs after another restart gave the same: the first, four minutes after the start, missed the same four (p95 of all requests: 1.21 s) and the second missed none (0.04 s). What counts is the first load, not the minutes since the start. So release when few people are using Crowded; if that is ever not possible, check the password outside the database transaction in `AuthService` first.

## Limits

- **Not production.** The production VM is smaller and has slower processors, and the network of a phone is not included. Repeat it there before a large event, on an environment without real participants.
- **Without the AI provider.** The local stack had no Groq key, so imports read the file and its QR code and end asking for the event code. Groq took 0.3 s, 0.8 s at most, in [its own evaluation](../ticket-extraction/README.md), and Core stops waiting after 25 seconds.
- **Few imports and few organizer requests**: a p95 of 2 to 13 requests is close to the slowest one.
- **Pages are not measured**, only the API: how long the apps take to load and draw is not here.
