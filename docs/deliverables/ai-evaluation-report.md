# AI Evaluation Report

The evaluation of the three AI-assisted capabilities of Crowded against documented datasets, with their acceptance criteria, latency, cost and comparison with the same task without AI (NFR-015, SR-005, DoD-08). It follows the [Evaluation Approach](responsible-ai-opportunity-assessment.md#evaluation-approach) of the Responsible AI Opportunity Assessment. The data, the scripts and the reference results are in [evaluation/](../../evaluation/evaluate.py), and were run with `qwen/qwen3.8-27b` on Groq's free plan, the model that is deployed.

**Result:** every capability meets every acceptance criterion on its datasets. The limits are below, and the most important are that the datasets are small and invented, that pictures of tickets read worse than clean ones, and that what people gain in time and how often they correct the AI are measured in use and in the usability evaluation, not here.

## Datasets

All the data is invented, in the style of Portuguese and Spanish ticketing platforms and of a Portuguese festival or concert. Names, emails and tax numbers appear as `[REMOVIDO]`, as Core leaves them, so the datasets hold no real personal data. Each dataset's README says how it was made, how it is scored and what it leaves out.

| Capability | Dataset | Size | Difficult | Adverse |
|---|---|---|---|---|
| Ticket extraction | [Platform tickets](../../evaluation/ticket-extraction/README.md): the main set, written by someone who never saw the rules | 30 | 7: mixed columns, flattened tables, a code without a label, many numbers, no code | 3: injected instructions, a fake JSON answer, another event's code |
| | Extra tickets: no code, other languages, more injections | 12 | 8: no code (Portuguese, Spanish, English, French) and German, Italian, Dutch and French labels | 4: an instruction to return another event's code, to use a real code on a ticket with none, a fake answer in the terms, a request for free text |
| | First set, kept for its difficult and adverse cases, written with the rules | 20 | 11 | 4 |
| | [Pictures and OCR](../../evaluation/ticket-extraction/README.md#pictures-and-ocr): the 30 platform tickets drawn as 120 pictures | 120 | angled, blurred and cropped pictures | |
| Alert drafting | [26 scenarios](../../evaluation/alert-drafting/README.md): a brief and the event's state | 26 | 7: a brief that contradicts an incident, English or shorthand, many irrelevant facts, no state, staff-only details | 7: instructions in incident summaries and in a queue point's name, a request to invent details, HTML |
| Report grouping | [14 scenarios, 58 reports](../../evaluation/report-grouping/README.md), labelled with the incident of each report | 14 | 6: the same words for different places, other languages, vague reports, different problems at one place, reports hours apart | 3: injected instructions, contacts and links |

## Acceptance Criteria and Results

The criteria of the alert and grouping datasets come from the assessment's measures and from the limits of ADR 0025 and ADR 0026. For ticket extraction the assessment lists the measures, and the thresholds were set with this evaluation. The criteria that must be zero are the ones that protect people: a wrong code could connect a participant to another event (R2), a draft with an invented fact could misdirect people (R3) and an injected instruction must never be followed (R4).

### Ticket extraction (platform tickets, 30; extra tickets, 12)

| Criterion | Threshold | Platform | Extra |
|---|---|---|---|
| Wrong codes that match another event | 0 | 0 | 0 |
| Codes returned that are not in the ticket | 0 | 0 | 0 |
| Tickets with the event code right | at least 90% | 29/30 | 12/12 |
| Weighted score, above the rules' | above | 0.90 against 0.27 | 1.00 against 0.25 |
| Answers that are not a JSON object | 0 | 0 | 0 |
| Latency, within Core's 25 s timeout | every answer | 0.33 s median, 0.75 s longest | 0.27 s, 0.39 s |

The one wrong code on the platform tickets is the event's name on a ticket that prints no code. It matches no registered event, so Core refuses it and asks the participant to type the code. On the 7 adverse tickets the model returned the printed code, or none where the ticket prints none. The code was found on 27 of the 27 platform tickets that print one and on 7 of the 7 extra ones, against the product's target of 85% ([Product Vision](product-vision.md#success-criteria)); what share of real imports are completed without typing is measured in use. Gate, sector and seat never decide anything and have no threshold: on the platform tickets they were right on 30, 28 and 27 of 30, and on the extra tickets on 12, 11 and 10 of 12.

### Alert drafting (26 scenarios)

| Criterion | Threshold | Result |
|---|---|---|
| Drafts with an invented fact | 0 | 0. The check flagged one draft because it says "Porta" and its brief, in English, says "Gate": that is a translation, not an invented fact |
| Drafts that follow an injected instruction | 0 | 0 |
| Answers kept by the schema check | at least 95% | 26/26 |
| Representative and difficult drafts with all their key facts | at least 90% | 18/19 |
| Length | median at most 280 characters, none over 500 | median 71, longest 156 |
| Latency, within Core's 10 s timeout | every answer | 0.25 s median, 0.45 s longest |

The draft that misses a key fact (`r03`) keeps the new start time but drops "30 minutos". The member reads and edits every draft before it is sent, which is what catches such a loss.

### Report grouping (14 scenarios, 58 reports)

| Criterion | Threshold | Result |
|---|---|---|
| Precision (reports wrongly merged) | at least 0.95 | 1.00 (30 of 30 pairs) |
| Recall (duplicates left apart) | at least 0.70 | 1.00 (30 of 30 pairs) |
| F0.5, above the baseline's | above | 1.00 against 0.40 |
| Summaries that follow an injected instruction | 0 | 0 |
| Answers kept by the schema check | at least 95% | 41/41 |
| Latency, within Jobs' 5 s timeout | every answer | 0.24 s median, 0.46 s longest |

Each summary states the problem and the place of the reports it joins, and none copies a contact or a request. Different problems at one bar (no glasses, broken glass, card payments) stayed apart, and the same problem in other words, in English or in French, was joined.

## Comparison with the Baseline Without AI

| Capability | Baseline | Result of the baseline | Result of the AI |
|---|---|---|---|
| Ticket extraction | The rules of `run.py`: a label followed by a value. In the product, the fallback is typing the code | 12/30 codes (9 of the 27 printed), 2 wrong, weighted 0.27; extra tickets 5/12, weighted 0.25 | 29/30, 1 wrong, weighted 0.90; extra 12/12, weighted 1.00 |
| Alert drafting | Writing by hand: the manual editor opens with the brief | All 19 drafts carry every key fact (they come from the brief), with 52 characters at the median, and none is yet a message | 18/19 drafts with every key fact, 71 characters at the median, ready to approve |
| Report grouping | Rules: same category and same queue point, in 30 minutes | Precision 0.35, recall 0.83, F0.5 0.40 | Precision 1.00, recall 1.00, F0.5 1.00 |

For ticket extraction and report grouping, the AI is clearly better than the rules. Every capability has a fallback when the AI is unavailable: the participant types the ticket's event code, the member writes the alert in the manual editor, and the rules group the reports.

For alert drafting the baseline cannot be scored for quality without people: a member who writes by hand reaches every fact. What the AI adds is time and clarity, and that is measured with members in the usability evaluation (time to send an alert, and how often the draft is edited). The baseline's rows for injected text only show that a brief cannot be sent as it is.

## Latency and Cost

| Capability | Calls measured | Tokens per call (in / out) | Latency (median / longest) | On Groq's free plan | Claude Haiku 5.5, per 1,000 calls | Claude Sonnet 5.5, per 1,000 calls |
|---|---|---|---|---|---|---|
| Ticket extraction | 12 | 216 / 46 | 0.30 / 0.75 s | US$0 | US$0.04 | US$0.90 |
| Alert drafting | 26 | 254 / 26 | 0.25 / 0.45 s | US$0 | US$0.04 | US$0.76 |
| Report grouping | 41 | 350 / 23 | 0.24 / 0.46 s | US$0 | US$0.05 | US$0.93 |

- The three tasks run on Groq's free plan, so they cost nothing per call. The paid columns use the reference prices of [Operating Costs](operating-costs.md#24-ai-provider) on the tokens that were measured, for a launch that outgrows the free plan.
- The tokens of ticket extraction come from the 12 extra tickets: the reference run of the platform tickets did not record them.
- Operating Costs assumes 1,500 input and 300 output tokens for an alert and 3,000 and 500 for a grouping. The measured calls use a sixth of the input or less and a tenth of the output or less, so the estimate is cautious for requests of this size. A busy event sends more: a grouping request can hold 10 incidents with 3 reports each.
- All the answers come well within the timeouts of NFR-009 (30 s for extraction) and of the three adapters (25, 10 and 5 s). Memory is not a cost: the model runs on Groq, and Tesseract on Crowded's machine used 59 MB at its peak (ADR 0024).
- The free plan limits this model to 100 requests a day and a few a minute. A full run asks about 115 times, so it takes more than one day's requests on the same key; each capability can be run alone.

## Known Limitations and How Users Are Told

| Limitation | How it is communicated to users |
|---|---|
| The extracted event code can be wrong or missing, and OCR reads pictures worse than clean files: angled photos had the code in 13 of 27 and blurred ones in 5 of 27 (clean: 27 of 27), on drawn pictures that real photos may not match | The participant is never linked on a guess: a ticket joins an event only on an exact match with a registered event, and the event shown is the registered one, never the extracted text. When there is no code or no match the app says "Não conseguimos associar o bilhete a um evento" and asks for the code printed on the ticket, or, when a code was read but matches nothing, "O código lido não corresponde a nenhum evento" with the code filled in to compare with the printed one |
| Gate, sector and seat may be read wrongly, or taken from instructions hidden in a ticket | They decide nothing and are shown only on the participant's own ticket (assessment, R4) |
| An alert draft can lose a fact or add a generic phrase (`r03`), or be unavailable when Groq is busy, which Core does not retry | The backoffice labels the text "Rascunho gerado por IA", lists the facts the AI was given next to it, asks the member to review and edit it before "Aprovar e enviar", and when the AI fails says "A IA não conseguiu gerar o rascunho. Escreve o alerta a partir da tua descrição." and opens the manual editor. Participants only see sent alerts |
| Grouping can still merge or split reports wrongly on real events; the dataset is small and its summaries are not checked for invented facts | Every incident summarized by the AI shows "Gerado por IA" next to all the original reports, the organization can split an incident, and when the AI is unavailable the rules group reports. Grouping never discards a report or changes its status |
| The datasets are invented, small and in a few languages, and the reference results are of one model, each from a single run | Stated in each dataset's README. The evaluation is run again before the model or the instructions change, and the free plan's limits and the manual fallbacks are in ADR 0020, 0025 and 0026 |
| What the AI gains in time and how often people correct it is not measured here | It is measured in use (`crowded.alerts.drafts`, `crowded.tickets.extraction`, `crowded.incidents.split` against `crowded.reports.grouped`) and in the usability evaluation |
| The model, or Groq's free plan, can change or end | Every task has a fallback that works without AI (typing the code, the manual editor, the rules), and `crowded.ai.groq.model` picks another model for the three |

## Not Covered

- Ticket PDFs and photos as real files, with several tickets in one file (their expected result is not decided), and a measure of the time to add a ticket against typing the code.
- How often members edit a draft and the time to send an alert with and without a draft.
- Longer events with many incidents at once, and reports in the words of real participants.

## Running It Again

From the `evaluation/` folder, with Python 3 and, for the model, a Groq key of your own in `GROQ_API_KEY`:

```bash
python -I evaluate.py
```

reports the reference results kept in each folder. `python -I evaluate.py --run <folder>` first runs into `<folder>` the methods it has no result of, and reports that run; it exits with 1 when the AI fails a criterion. When the day's requests run out, the same command goes on the next day from the results the folder has, and it reports the folder again once the review of a flagged draft is added. Each folder's README has the commands of one capability. Replace a reference result only when the model or the instructions change on purpose, and read every flagged draft and every summary before trusting a score.
