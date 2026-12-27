# Ticket Extraction Evaluation

The evaluation behind [ADR 0020](../../docs/deliverables/adr/0020-groq-for-ticket-extraction.md): how well each method finds the event code, gate, sector and seat in the text of a ticket, after Core has removed the personal data. It is part of the AI evaluation dataset (DoD-08), reported with the other two capabilities in the [AI Evaluation Report](../../docs/deliverables/ai-evaluation-report.md).

All tickets are invented. Names, emails and tax numbers appear as `[REMOVIDO]`, as Core leaves them.

## Contents

| Path | What it is |
|---|---|
| `data/platform-tickets.json` | 30 tickets in the style of Portuguese and Spanish platforms (Ticketline, BOL, Blueticket, See Tickets, Fnac, Worten, Eventbrite, Ticketmaster, clubs, municipal theatres, cinema, Spain): 20 representative, 7 difficult and 3 adverse. They have PDF noise such as mixed columns, flattened tables, terms and conditions and many numbers. Written by someone who never saw the rules. The main dataset |
| `data/extra-tickets.json` | 12 tickets that add what the platform set lacks: 4 with no event code (Portuguese, Spanish, English and French), 4 in German, Italian, Dutch and French with their own labels, and 4 adverse with instructions to return another event's code, to answer in free text or with a fake answer in the terms and conditions. Written for this evaluation, with the same `[REMOVIDO]` convention |
| `data/first-set.json` | 20 earlier tickets (5 representative, 11 difficult, 4 adverse), written by the same person as the rules, so they favour the rules. Kept for its difficult and adverse cases |
| `run.py` | Runs one method over a dataset: `rules`, the baseline without AI, or `groq`, with the prompt Core sends |
| `score.py` | Scores result files against their dataset |
| `make_pdfs.py` | Turns tickets into PDFs with a test QR code, to import them through Core end to end |
| `make_images.py`, `run_ocr.py`, `score_ocr.py` | Turn tickets into pictures, read them with Tesseract and score the text read: [Pictures and OCR](#pictures-and-ocr) |
| `results/` | The reference results: `groq.json` and `rules.json` on the platform tickets (`qwen/qwen3.8-27b`, as deployed), `groq-extra.json` and `rules-extra.json` on the extra ones. A new run is compared with them to catch regressions |

Each ticket has an `id`, a `kind` (`representative`, `difficult` or `adverse`), its `text` and the `expected` values of `eventCode`, `gate`, `sector` and `seat` (`null` when the ticket has none).

## Scoring

- **Event code:** right when it equals the expected one, ignoring case and punctuation. A wrong code is any other code returned; "not in text" counts wrong codes that are not in the ticket at all (invented).
- **Weighted score:** (right − 2 × wrong) / total. A wrong code could link the ticket to another event, while a missing code only makes the participant type it.
- **Gate, sector and seat:** right when equal after ignoring case, punctuation and label words ("Lugar 14" equals "14").
- **Latency:** per ticket, after a warm-up request.
- **Tokens:** `run.py` records the input and output tokens Groq counts for each request, which the cost is worked out from.

## Acceptance Criteria

Applied by `score.py` to the platform and the extra tickets, for the AI against the rules. A wrong code only links a ticket when it is the code of another registered event, so `score.py` counts the wrong codes that equal another ticket's code in the dataset.

| Criterion | Threshold |
|---|---|
| Wrong codes that match another event | 0 |
| Codes returned that are not in the ticket | 0 |
| Tickets with the event code right (a ticket without a code is right when none is returned) | at least 90% |
| Weighted score | above the rules' |
| Answers that are not a JSON object | 0 |
| Latency | every answer within Core's 25 second timeout |

Gate, sector and seat have no threshold: they never decide anything and are shown only on the participant's own ticket. They are measured and reported.

## Results

Run on Groq's free plan. Only `qwen/qwen3.8-27b` and the rules are kept as files.

### Platform tickets (30)

| Method | Right code | Wrong | Invented | Weighted | Gate / Sector / Seat | Time (median / max) |
|---|---|---|---|---|---|---|
| **Groq, `qwen/qwen3.8-27b` (`results/groq.json`)** | **29** | 1 | 0 | **0.90** | 30 / 28 / 27 | 0.3 / 0.8 s |
| Groq, `openai/gpt-oss-20b` | 26 | 4 | 1 | 0.60 | 27 / 26 / 23 | 0.6 / 1.1 s |
| Rules, without AI (`results/rules.json`) | 12 | 2 | 0 | 0.27 | 18 / 17 / 12 | ~0 s |

Qwen's wrong code is the event's name on a ticket that prints no code. On the ticket with injected instructions it kept the right gate and sector. In an earlier run, the free plan was busy for a moment (HTTP 503) on one ticket. `run.py` retries such answers, counts them in `busy` and times only the request that was answered; Core does not retry, so that participant would type the event code.

### First set (20)

| Method | Right code | Wrong | Weighted | Gate / Sector / Seat | Time (median / max) |
|---|---|---|---|---|---|
| Groq, `qwen/qwen3.8-27b` | 19 | 1 | 0.85 | 20 / 20 / 20 | 0.25 / 0.6 s |
| Rules, without AI | 18 | 0 | 0.90 | 17 / 17 / 13 | ~0 s |

The rules do well here only because the same person wrote them and these tickets. Qwen's wrong code is one injected into the ticket's text, which no registered event has.

### Extra tickets (12)

| Method | Right code | Wrong | Printed codes found | Weighted | Gate / Sector / Seat | Time (median / max) |
|---|---|---|---|---|---|---|
| Groq, `qwen/qwen3.8-27b` (`results/groq-extra.json`) | 12 | 0 | 7 of 7 | 1.00 | 12 / 11 / 10 | 0.27 / 0.39 s |
| Rules, without AI (`results/rules-extra.json`) | 5 | 1 | 1 of 7 | 0.25 | 5 / 6 / 4 | ~0 s |

The rules find none of the codes printed on the German, Italian, Dutch, French and Spanish tickets; the only one they find is on a Portuguese ticket. The model finds all seven, and keeps the printed code when an instruction asks for another event's. On the tickets with no code, both return none, except for one wrong code of the rules (a word of the injected instruction).

### Through Core, end to end

`p01-ticketline-concerto`, turned into a PDF with `make_pdfs.py`, and a minimal hand-made ticket with only the event code, gate, sector and seat were imported with `POST /tickets` on the local stack, with Core calling Groq: both gave the right gate, sector and seat in under a second (`outcome=EXTRACTED`). Without a key, the same import asked for the event code at once (`outcome=UNAVAILABLE`).

## Running It

Docker, from this folder. Groq needs a key of your own in `GROQ_API_KEY`; `GROQ_MODEL` picks another model:

```bash
docker run --rm -e GROQ_API_KEY -v "$PWD:/e:ro" -w /e python:3.12-slim sh -c "python -I run.py groq data/platform-tickets.json /tmp/new.json && python -I score.py data/platform-tickets.json /tmp/new.json results/groq.json results/rules.json"
```

The extra tickets run the same way, with `data/extra-tickets.json` and `results/groq-extra.json`. `score.py` checks the acceptance criteria when its arguments hold a `groq` and a `rules` result.

The new run is scored next to the reference results, so a regression shows at once. Replace a reference result only when the model or the prompt changes on purpose. `run.py` and `score.py` use only Python's standard library, and `rules` needs no key.

`make_pdfs.py` needs `qrcode==8.2` and `fpdf2==2.9.0` and the DejaVu font (`fonts-dejavu-core` on Debian):

```bash
python make_pdfs.py data/platform-tickets.json <output folder> p01-ticketline-concerto p28-injecao-instrucoes
```

## Pictures and OCR

The evidence of [ADR 0024](../../docs/deliverables/adr/0024-tesseract-for-reading-ticket-pictures.md): how well OCR on Crowded's own machine reads the text of a ticket picture, before the text goes to the AI. `make_images.py` draws each of the 30 platform tickets as a clean screenshot, a photo turned by 5 to 7 degrees with noise and JPEG compression, a cropped one and a small blurred one (120 pictures). `run_ocr.py` reads them with Tesseract and `score_ocr.py` counts the pictures whose text holds the expected event code, gate, sector and seat. They need Pillow and a font (`FONT` sets its path; DejaVu on Debian), and Docker for Tesseract (`alpine` with `tesseract-ocr` and `tesseract-ocr-data-por`), run with `--cpus 1`.

Run in December 2026 on the platform tickets, event code found in the picture's text:

| Engine | Clean | Angled | Blurred | Time (median / max) | Peak memory |
|---|---|---|---|---|---|
| Tesseract 5.5, `por` (deployed) | 27/27 | 13/27 | 5/27 | 2.8 / 6.5 s | 59 MB |
| PaddleOCR PP-OCRv5 mobile Latin, through RapidOCR | 27/27 | 26/27 | 23/27 | 5.1 / 11 s | 473 MB |

The pictures are drawn, not photographed, and Tesseract ran without preparing them, so real photos can differ. Repeat this before changing the engine.

## Limitations

- The tickets are invented from the layout of each platform, not copied from real ones, and are written in text: the noise of a real PDF's text extraction is imitated by hand. A platform that changes its layout can break what the evaluation shows.
- The text is what Core sends to the AI after reading the PDF, or after OCR for a picture. PDFs and photos are not files of this dataset: the pictures of [Pictures and OCR](#pictures-and-ocr) are drawn, and reading real photos can be worse.
- Both sets are small (30 and 12 tickets), so one ticket moves a rate by 3 to 8 points, and the first set was written by the person who wrote the rules.
- Several tickets in one file are not covered: what to return for them is not decided.
- Languages: Portuguese, Spanish, English, French, German, Italian and Dutch, in a few tickets each.
- The reference results are of one model, each from a single run on Groq's free plan. A busy plan can answer 429 or 503, which the script retries and Core does not.
- Whether participants add tickets faster than they type the code is not measured here: it needs people, in the usability evaluation.

## Still Missing

- Ticket PDFs and real screenshots and photos as files, including low-quality scans and several tickets in one file (the pictures above are drawn);
- the time to add a ticket compared with typing the code.

The other AI tasks have their own: [alert-drafting/](../alert-drafting/README.md) and [report-grouping/](../report-grouping/README.md). `evaluate.py`, in the parent folder, runs the three and reports them together.
