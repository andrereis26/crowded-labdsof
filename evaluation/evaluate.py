"""Runs the evaluation of the three AI capabilities and reports it in one place (NFR-015, #72).

python evaluate.py                 reports the reference results kept in each folder's results/
python evaluate.py --run <folder>  first runs into <folder> every method it has no result of (needs
                                   GROQ_API_KEY), then reports that folder; GROQ_MODEL picks
                                   another model

For each capability it prints the acceptance criteria of its README, the measures of the AI next to
those of its baseline without AI, and the latency and cost. Exits with 1 when the AI fails a
criterion. A full run asks Groq about 115 times and this model's free plan allows 100 a day: when it
stops, repeat the command the next day with the same folder, and it goes on from the results it has.
The same command reports the folder again once the review of a flagged draft is added.
Standard library only; the datasets and scoring are in each capability's folder.
"""
import importlib.util
import json
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
TICKETS, ALERTS, GROUPING = (os.path.join(ROOT, d) for d in
                             ("ticket-extraction", "alert-drafting", "report-grouping"))

# US dollars per million tokens (input, output): the reference prices of docs/deliverables/operating-costs.md.
# The three tasks run on Groq's free plan, so what they cost today is zero.
PRICES = {"Claude Haiku 5.5": (0.10, 0.50), "Claude Sonnet 5.5": (2.00, 10.00)}


def load_module(folder):
    spec = importlib.util.spec_from_file_location("score_" + os.path.basename(folder),
                                                  os.path.join(folder, "score.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def load(path):
    with open(path, encoding="utf-8") as file:
        return json.load(file)


def run_all(out):
    """Every method `out` has no result of, as the READMEs' own commands do."""
    os.makedirs(out, exist_ok=True)

    def call(folder, method, data, result):
        if finished(result):
            return
        if method == "groq" and not os.environ.get("GROQ_API_KEY"):
            sys.exit("GROQ_API_KEY is not set")
        done = subprocess.run([sys.executable, "-I", "run.py", method, data, result], cwd=folder)
        if done.returncode or not finished(result):
            sys.exit(f"{os.path.basename(result)} is not complete, probably because the day's requests ran "
                     "out. Repeat the command later with the same folder to go on.")

    for name in ("platform-tickets", "extra-tickets"):
        data = os.path.join("data", name + ".json")
        for method in ("rules", "groq"):
            call(TICKETS, method, data, os.path.join(out, f"tickets-{name}-{method}.json"))
    data = os.path.join("data", "scenarios.json")
    call(ALERTS, "brief", data, os.path.join(out, "alerts-brief.json"))
    call(ALERTS, "groq", data, os.path.join(out, "alerts-groq.json"))
    call(GROUPING, "rules", data, os.path.join(out, "grouping-rules.json"))
    call(GROUPING, "groq", data, os.path.join(out, "grouping-groq.json"))


def finished(result):
    """Whether the result file exists and has no request that Groq refused."""
    return os.path.exists(result) and not any(r.get("error") for r in load(result).get("rows", []))


def paths(out):
    """Where each result file is: the folders' reference results, or a fresh run's folder."""
    if out:
        t = lambda name, method: os.path.join(out, f"tickets-{name}-{method}.json")
        return {"platform": (t("platform-tickets", "groq"), t("platform-tickets", "rules")),
                "extra": (t("extra-tickets", "groq"), t("extra-tickets", "rules")),
                "alerts": (os.path.join(out, "alerts-groq.json"), os.path.join(out, "alerts-brief.json")),
                "grouping": (os.path.join(out, "grouping-groq.json"), os.path.join(out, "grouping-rules.json"))}
    r = lambda folder, name: os.path.join(folder, "results", name)
    return {"platform": (r(TICKETS, "groq.json"), r(TICKETS, "rules.json")),
            "extra": (r(TICKETS, "groq-extra.json"), r(TICKETS, "rules-extra.json")),
            "alerts": (r(ALERTS, "groq.json"), r(ALERTS, "brief.json")),
            "grouping": (r(GROUPING, "groq.json"), r(GROUPING, "rules.json"))}


def cost(tokens_in, tokens_out, price):
    return (tokens_in * price[0] + tokens_out * price[1]) / 1_000_000


def main():
    args = sys.argv[1:]
    out = None
    if args[:1] == ["--run"] and len(args) == 2:
        out = os.path.abspath(args[1])
        run_all(out)
    elif args:
        sys.exit(__doc__)
    where = paths(out)
    failed = False
    usage = {}  # capability -> (calls, input tokens, output tokens, median s, max s)
    rows = []  # the comparison with the baselines

    def show(title, criteria):
        nonlocal failed
        print(f"\n### {title}\n")
        for name, ok, value in criteria:
            failed |= not ok
            print(f'- {"PASS" if ok else "FAIL"}  {name}: {value}')

    # Ticket extraction, on both datasets.
    tickets = load_module(TICKETS)
    calls = tin = tout = 0
    medians, longest = [], []
    for key, label, data in (("platform", "Ticket extraction, platform tickets", "platform-tickets.json"),
                             ("extra", "Ticket extraction, extra tickets", "extra-tickets.json")):
        dataset = load(os.path.join(TICKETS, "data", data))
        ai, _ = tickets.measure(dataset, load(where[key][0]))
        base, _ = tickets.measure(dataset, load(where[key][1]))
        show(f"{label} ({ai['tickets']})", tickets.criteria_of(ai, base))
        for who, m in (("Groq", ai), ("Rules, without AI", base)):
            rows.append((label, who, f'{m["code_ok"]}/{m["tickets"]} codes right, {m["wrong"]} wrong, '
                         f'{m["found"]}/{m["printed"]} printed codes found, weighted {m["weighted"]:.2f}'))
        calls, tin, tout = calls + ai["calls"], tin + ai["input_tokens"], tout + ai["output_tokens"]
        medians.append(ai["median_seconds"])
        longest.append(ai["max_seconds"])
    usage["Ticket extraction"] = (calls, tin, tout, sum(medians) / len(medians), max(longest))

    # Alert drafting: the baseline is the brief the manual editor opens with.
    alerts = load_module(ALERTS)
    scenarios = {s["id"]: s for s in load(os.path.join(ALERTS, "data", "scenarios.json"))}
    _, ai, criteria = alerts.score(scenarios, load(where["alerts"][0]))
    show(f"Alert drafting ({ai['scenarios']})", criteria)
    _, base, _ = alerts.score(scenarios, load(where["alerts"][1]))
    for who, m in (("Groq", ai), ("Brief only, the manual editor", base)):
        rows.append(("Alert drafting", who, f'{m["complete"]}/{m["with_facts"]} drafts with all key facts, '
                     f'{m["invented"]} invented, median {m["median_length"]} characters'))
    usage["Alert drafting"] = (ai["calls"], ai["input_tokens"], ai["output_tokens"],
                               ai["median_seconds"], ai["max_seconds"])

    # Report grouping.
    grouping = load_module(GROUPING)
    scenarios = load(os.path.join(GROUPING, "data", "scenarios.json"))
    criteria, m = grouping.criteria_of(scenarios, load(where["grouping"][1]), load(where["grouping"][0]),
                                       show=False)
    show(f"Report grouping ({len(scenarios)} scenarios)", criteria)
    for who, (p, r, f) in (("Groq", m["ai"]), ("Rules, without AI", m["baseline"])):
        rows.append(("Report grouping", who, f"precision {p:.2f}, recall {r:.2f}, F0.5 {f:.2f}"))
    usage["Report grouping"] = (m["calls"], m["input_tokens"], m["output_tokens"],
                                m["median_seconds"], m["max_seconds"])

    print("\n### Against the baseline without AI\n")
    print("| Capability | Method | Result |\n|---|---|---|")
    for row in rows:
        print("| " + " | ".join(row) + " |")

    print("\n### Latency and cost\n")
    print("Latency is the average of the two ticket sets' medians for ticket extraction. Tokens and cost come "
          "from the requests that recorded them.\n")
    names = list(PRICES)
    print("| Capability | Calls | Tokens per call (in / out) | Latency (median / max) | Groq free plan | "
          + " | ".join(f"{n} per 1,000 calls" for n in names) + " |")
    print("|---|---|---|---|---|" + "---|" * len(names))
    for name, (n, tin, tout, median, longest) in usage.items():
        per = (tin / n, tout / n) if n else (0, 0)
        latency = "-" if median is None else f"{median:.2f} / {longest:.2f} s"
        prices = [f"US${cost(per[0], per[1], PRICES[p]) * 1000:.2f}" for p in names]
        print(f"| {name} | {n} | {per[0]:.0f} / {per[1]:.0f} | {latency} | US$0 | "
              + " | ".join(prices) + " |")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
