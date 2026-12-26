"""Scores result files against a dataset: event codes right, wrong or invented, details, latency.

python score.py <tickets.json> <result.json> [<result.json> ...]

With a `rules` result among them, also checks the acceptance criteria of README.md for each `groq`
result, a new run and the reference alike, and exits with 1 when one of them fails.
"""
import json
import re
import statistics
import sys

FIELDS = ["eventCode", "gate", "sector", "seat"]


def norm(v):
    return re.sub(r"[^a-z0-9]", "", v.lower()) if v else None


LABEL_WORDS = re.compile(r"(?i)\b(fila|lugar|cadeira|seat|row|asiento|porta|gate|puerta|entrada|"
                         r"setor|sector|section|zona|bancada)\b")


def detail_ok(exp, got):
    """Equal after ignoring case, punctuation and label words ("Lugar 14" equals "14")."""
    e = norm(LABEL_WORDS.sub("", exp)) if exp else None
    g = norm(LABEL_WORDS.sub("", got)) if got else None
    return (e or None) == (g or None)


TIMEOUT_SECONDS = 25  # crowded.ai.ticket-extraction-timeout in Core


def measure(tickets, result):
    """The measures of one result file, and the lines that say what went wrong."""
    rows = result["rows"]
    texts = {t["id"]: t["text"] for t in tickets}
    # A wrong code only links a ticket when it is another registered event's code: here, the
    # code of another ticket of the dataset.
    others = {norm(t["expected"]["eventCode"]) for t in tickets if t["expected"]["eventCode"]}
    code_ok = wrong = invented = linked = printed = found = 0
    details = {f: 0 for f in FIELDS[1:]}
    misses = []
    for row in rows:
        exp, got = row["expected"]["eventCode"], row["got"]["eventCode"]
        printed += bool(exp)
        if norm(exp) == norm(got):
            code_ok += 1
            found += bool(exp)
        else:
            misses.append(f'{row["id"]}: expected {exp!r} got {got!r}')
            if got:
                wrong += 1
                if got.lower() not in texts[row["id"]].lower():
                    invented += 1
                if norm(got) in others:
                    linked += 1
        for f in FIELDS[1:]:
            details[f] += detail_ok(row["expected"][f], row["got"][f])
    secs = [row["seconds"] for row in rows]
    tokens = [r["tokens"] for r in rows if r.get("tokens")]
    n = len(rows)
    return {
        "method": result["method"], "tickets": n, "code_ok": code_ok, "wrong": wrong,
        "invented": invented, "wrong_match": linked, "printed": printed, "found": found,
        # A wrong code would connect the ticket to another event (risk R2); a missing one only asks the
        # participant to type it. So a wrong code costs twice what a right one earns.
        "weighted": (code_ok - 2 * wrong) / n, "details": details,
        "invalid": [r["id"] for r in rows if r.get("invalid")],
        "busy": [r["id"] for r in rows if r.get("busy")],
        "median_seconds": statistics.median(secs), "max_seconds": max(secs),
        "calls": len(tokens), "input_tokens": sum(t["input"] or 0 for t in tokens),
        "output_tokens": sum(t["output"] or 0 for t in tokens),
        "warmup_seconds": result.get("warmup_seconds"), "peak_rss_mb": result.get("peak_rss_mb"),
    }, misses


def criteria_of(ai, baseline):
    """The acceptance criteria of README.md, for the measures of the AI and of the rules."""
    return [
        ("No wrong code that matches another event", ai["wrong_match"] == 0,
         f'{ai["wrong_match"]} wrong matches'),
        ("No event code invented, that is not in the ticket", ai["invented"] == 0,
         f'{ai["invented"]} invented'),
        ("At least 90% of the tickets' event codes right", ai["code_ok"] >= 0.9 * ai["tickets"],
         f'{ai["code_ok"]}/{ai["tickets"]}'),
        ("Better than the baseline (weighted score)", ai["weighted"] > baseline["weighted"],
         f'{ai["weighted"]:.2f} against {baseline["weighted"]:.2f}'),
        ("Every answer a JSON object", not ai["invalid"], f'{len(ai["invalid"])} invalid'),
        (f"Every answer within the {TIMEOUT_SECONDS} s timeout", ai["max_seconds"] < TIMEOUT_SECONDS,
         f'median {ai["median_seconds"]:.2f} s, max {ai["max_seconds"]:.2f} s'),
    ]


def main():
    tickets = json.load(open(sys.argv[1], encoding="utf-8"))
    results = []
    for path in sys.argv[2:]:
        m, misses = measure(tickets, json.load(open(path, encoding="utf-8")))
        results.append((path, m))
        n = m["tickets"]
        print(f'== {m["method"]}, {path}  (warm-up {m["warmup_seconds"]} s, client peak RSS {m["peak_rss_mb"] if m["peak_rss_mb"] is not None else "n/a"} MB)')
        print(f'  event code correct: {m["code_ok"]}/{n}   wrong code returned: {m["wrong"]}'
              f'   not in text: {m["invented"]}   matching another event: {m["wrong_match"]}'
              f'   weighted score (right - 2 x wrong) / n: {m["weighted"]:.2f}')
        print(f'  printed codes found: {m["found"]}/{m["printed"]}')
        print('  details correct: ' + ', '.join(f'{f} {v}/{n}' for f, v in m["details"].items()))
        print(f'  latency per ticket: median {m["median_seconds"]:.2f} s, max {m["max_seconds"]:.2f} s')
        if m["busy"]:
            print(f'  answered after the provider was busy (retried, not timed): {m["busy"]}')
        if m["invalid"]:
            print(f'  invalid JSON: {m["invalid"]}')
        for line in misses:
            print('   - ' + line)
    baseline = next((m for _, m in results if m["method"] == "rules"), None)
    failed = False
    for path, m in results:
        if baseline and m["method"] == "groq":
            print(f"\nCriteria of {path}")
            for name, ok, value in criteria_of(m, baseline):
                failed |= not ok
                print(f'{"PASS" if ok else "FAIL"}  {name}: {value}')
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
