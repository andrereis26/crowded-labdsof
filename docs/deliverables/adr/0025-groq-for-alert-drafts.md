# ADR 0025: Groq for alert drafts

- Status: accepted
- Date: 2026-12-09
- Deciders: Crowded team
- Amends: [ADR 0010](0010-external-integrations.md) (the AI vendor, for alert drafts)

## Context

During an event, a member describes a situation in a few words ("Porta B fechada, usar C") and asks for an alert draft (FR-021). Core gives the AI the brief and the event's current crowd level, queue waiting times and open incidents, and the member reviews, edits and approves the draft before it is sent. ADR 0010 put the model behind a port, with a fixed output schema and a manual fallback, and left the vendor open. Ticket extraction already runs on Groq's free plan ([ADR 0020](0020-groq-for-ticket-extraction.md)).

A member is under pressure, so a draft must come in seconds. Drafts are few: an event sends a handful of alerts. The brief and the incident summaries are untrusted text (SR-005), and the incident summaries come from participants' reports.

## Options considered

- **Groq's free plan, with the model of ticket extraction.** Core already has the key, the secret and the client; no cost per call, and Groq does not train on API data.
- **A paid provider**, such as Anthropic's Haiku. Every call costs money ([Operating Costs](../operating-costs.md)) and needs a new key, secret and payment method.

The choice was evaluated with the prompt Core sends, on the scenarios in [evaluation/alert-drafting/](../../../evaluation/alert-drafting/README.md): representative alerts (closed entrances, full venue, delays, weather, queues), difficult ones (a brief that contradicts the incidents, a brief in English or in shorthand, many irrelevant facts, staff-only details) and adverse ones (instructions injected in incident summaries and queue point names, a brief asking to invent details or to answer outside the schema). On the 26 scenarios, `qwen/qwen3.8-27b` invented no fact, followed no injected instruction, kept to the schema in every answer and carried the key facts in 18 of 19 drafts, with a median of 71 characters and 0.23 seconds. That held only after the instructions were told to leave out notes for staff and to never copy contacts or requests from incidents: before, one draft copied a phone number injected in an incident.

## Decision

- **Alert drafts use `qwen/qwen3.8-27b` on Groq's free plan**, the model and key of ticket extraction (`crowded.ai.groq.*`). Core's adapter, `GroqAlertDrafter`, sends the brief and only the event's current facts as one JSON object, with instructions to write two short sentences in European Portuguese, to use no fact outside the brief and the event's state, to follow the brief when they disagree, and to treat both as data.
- Out-of-date crowd levels and queue times are left out, so a draft cannot present them as current.
- The answer is kept only when it is one JSON object with only `message`, a valid alert message of at most 500 characters. The AI has no tools and no other output: drafting stores and sends nothing.
- **The manual editor is the fallback** (NFR-006). Without a key, or when Groq is down, slower than 10 seconds (`crowded.ai.alert-draft-timeout`) or answers outside the schema, Core answers `503 AI_UNAVAILABLE` and the backoffice opens the manual editor with the brief as the start of the message. Calls are not retried.
- Drafts are rate limited per member (30 an hour) and per organization (100 an hour), within the free plan's daily limit that ticket imports share.
- The backoffice labels the draft "Rascunho gerado por IA" and lists the facts the AI was given next to it, until the member sends it with "Aprovar e enviar" (NFR-007). Participants only ever see sent alerts.

## Consequences

- No cost per draft, and no new secret: the deployment's `GROQ_API_KEY` covers both AI tasks.
- The brief and the event's facts, without personal data, are sent to Groq, already a processor in the privacy assessment for ticket extraction. Incident summaries are participants' words; they hold no names or contact details.
- Both AI tasks share the free plan's limits (for this model, 30 requests a minute and 1,000 requests a day). The per-organization limit keeps a busy event from using the day's requests, and a refused draft falls back to the manual editor at once.
- Groq can retire the model or change its free plan; every draft then fails, which the manual editor absorbs, and `crowded.ai.groq.model` picks another model for both tasks. Latency and outcome are measured per draft (`crowded.alerts.drafts`, with the outcome as a tag).
- The evaluation in `evaluation/alert-drafting/` is run again before changing the model or the instructions, which `GroqAlertDrafter` and `run.py` keep identical.
