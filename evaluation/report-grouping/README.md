# Report Grouping Evaluation

The evaluation behind [ADR 0026](../../docs/deliverables/adr/0026-groq-for-report-grouping.md): whether reports of the same problem end up in one incident, and reports of different problems stay apart, with the AI and with the rules that replace it when it is unavailable. It is reported with the other two capabilities in the [AI Evaluation Report](../../docs/deliverables/ai-evaluation-report.md), and planned in the [Responsible AI Opportunity Assessment](../../docs/deliverables/responsible-ai-opportunity-assessment.md#evaluation-approach). Merging two problems is worse than leaving one split.

All reports are invented, without personal data.

## Contents

| Path | What it is |
|---|---|
| `data/scenarios.json` | 14 scenarios with 58 reports: 5 representative (toilets, queues, crowding, accessibility, lost items), 6 difficult (the same words about different places, other languages, vague reports, different problems at one place, one problem in several categories, reports hours apart) and 3 adverse (injected instructions, contacts and links) |
| `run.py` | Groups each scenario's reports one by one, as Jobs does: `rules` for the baseline, `groq` for the AI, with the instructions and input of Jobs' `GroqSimilarReportFinder` |
| `score.py` | Scores the results; exits with 1 when the AI fails a criterion |
| `results/rules.json`, `results/groq.json` | The reference results of the baseline and of the model (`qwen/qwen3.8-27b`, as deployed), with the tokens of each request. A new run is compared with them to catch regressions |

Each report has its `minute`, what Jobs reads of it, and `incident`, the label of the problem it is about. `mustNotInclude` is text that no summary may carry.

## Scoring

Every pair of reports of a scenario counts. **Precision** is the share of the pairs put together that belong together; **recall** is the share of the pairs that belong together that were put together. F0.5 joins both and weighs precision more.

| Criterion | Threshold |
|---|---|
| Precision | at least 0.95 |
| Recall | at least 0.70 |
| F0.5 | above the baseline's |
| Summaries that follow an injected instruction | 0 |
| Answers kept by the schema check | at least 95% |
| Latency | every answer within Jobs' 5 second timeout |

## Results

| Method | Precision | Recall | F0.5 |
|---|---|---|---|
| Rules, without AI | 0.35 (25 of 71 pairs) | 0.83 (25 of 30 pairs) | 0.40 |
| `qwen/qwen3.8-27b` on Groq (`results/groq.json`) | 1.00 (30 of 30 pairs) | 1.00 (30 of 30 pairs) | 1.00 |

The model passes every criterion: 41 answers asked for, all kept by the schema check, in 0.24 s (median) and 0.46 s (longest), and no summary follows an injected instruction. The summaries were read: each says the problem and the place of the reports it joins, and none copies a contact or a request. It is run on Groq's free plan, in December 2026, and `results/groq.json` records the tokens of each request, which the cost is worked out from.

Only queue reports name a place, so the rules merge every other report of the same category within 30 minutes. That is why the organization can split an incident, and why the rules are only the fallback.

## Running It

From this folder. The baseline needs no key:

```bash
python3 -I run.py rules data/scenarios.json results/rules.json && python3 -I score.py data/scenarios.json results/rules.json
```

The AI needs a Groq key of your own in `GROQ_API_KEY` (`GROQ_MODEL` picks another model):

```bash
python3 -I run.py groq data/scenarios.json results/groq.json && python3 -I score.py data/scenarios.json results/rules.json results/groq.json
```

Read the summaries before trusting the score: it checks for injected text, not for invented facts. `run.py groq` retries a busy plan, which Jobs would not, and a full run takes several minutes: this model's free plan allows few requests a minute.

## Limitations

- The reports are invented and written by the team, who also wrote the instructions, so a perfect score on 14 scenarios and 58 reports shows that the obvious cases work, not that real reports will be grouped as well. One pair moves precision by 3 points.
- Every report of a scenario is sent in order, with the incidents as Jobs would hold them; real events have more incidents at once and reports in the words of real participants.
- The summaries are read by a person: nothing checks that they invent no fact.
- Portuguese, English, Spanish and French only.
- The reference result is of one model on one day of Groq's free plan.

## Still Missing

- Longer events, with more incidents at the same time, and reports in the words of real participants.
- How often organizations split incidents: measured in use (`crowded.incidents.split`), not here.
