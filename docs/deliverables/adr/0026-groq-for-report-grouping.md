# ADR 0026: Groq for report grouping

- Status: accepted
- Date: 2026-12-23
- Deciders: Crowded team
- Amends: [ADR 0010](0010-external-integrations.md) (the AI vendor, for report grouping)

## Context

During an event, many participants report the same problem in different words. Jobs groups those reports so that the organization sees one incident with a summary (FR-053). ADR 0010 left the AI vendor for this open. Ticket extraction ([ADR 0020](0020-groq-for-ticket-extraction.md)) and alert drafts ([ADR 0025](0025-groq-for-alert-drafts.md)) already run on Groq's free plan.

Merging two different problems can hide one of them, which is worse than leaving duplicates apart (risk R6). Descriptions are untrusted text (SR-005, risk R4), and reports arrive in bursts.

## Options considered

- **Groq's free plan, with the model of the other AI tasks.** The key, the secret and the experience exist; no cost per call, and Groq does not train on API data.
- **A paid provider.** Every call costs money ([Operating Costs](../operating-costs.md)) and needs a new key, secret and payment method.
- **Rules only**, by category, place and time window. Most reports name no place, so different problems of the same category are merged: on the evaluation's scenarios, precision is 0.35 and recall 0.83.

## Decision

- **Report grouping uses `qwen/qwen3.8-27b` on Groq's free plan**, with the same key, which Jobs now receives too.
- Jobs compares each new report with the event's 10 most recent unresolved incidents, from reports at most 30 minutes apart. The model answers with the number of one of them and a summary, or with none. It has no tools and no other output, and an answer outside that schema is discarded.
- **When the model is not sure, the report stays alone**, as an incident with one report that similar ones can join later. Every incident therefore reaches the organization.
- **Rules are the fallback** (NFR-006): same category and same queue point, or neither naming one, in the same 30 minutes. They decide at once, without retrying the AI, when there is no key, Groq fails or takes over 5 seconds, the answer is invalid, or the event used its 60 AI requests of the hour. After a failure, the AI is left alone for a minute.
- Personal categories, such as lost and found, are never grouped or sent to the AI.
- Grouping only adds reports that are in no incident to one that is not resolved. It never moves a report out of an incident, nor acknowledges, resolves or dismisses one. Only a member splits an incident, which is audited.
- Incidents summarized by the AI show "Gerado por IA" (NFR-007), next to all the original reports. The summary changes as reports join, until the organization acknowledges the incident.

## Consequences

- No cost per report and no new secret. The three AI tasks share the plan's limits (for this model, 10 requests a minute and 100 a day in December 2026); past them, reports are grouped by rules. One busy event, at 60 requests an hour, can use up the day's requests of all three tasks.
- What participants wrote is sent to Groq, without who wrote it and with emails and phone numbers masked. A name typed in a description is not detected.
- While the AI is unavailable, different problems of one category that name no queue point end up in one incident. The organization sees every report and can split it.
- `crowded.incidents.split` against `crowded.reports.grouped` shows how often the grouping is wrong.
- **The model passes the evaluation.** On the 14 scenarios of [evaluation/report-grouping/](../../../evaluation/report-grouping/README.md), `qwen/qwen3.8-27b` reached precision 1.00 and recall 1.00 (F0.5 1.00 against the rules' 0.40), kept every answer by the schema check, followed no injected instruction and answered in 0.46 seconds at most. The criteria (precision at least 0.95, recall at least 0.70, better than the rules, no injected instruction followed) are met, as the [AI Evaluation Report](../ai-evaluation-report.md) shows with the other two tasks. The evaluation is run again before the model or the instructions change (NFR-015).
