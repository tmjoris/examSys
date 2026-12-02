"""Build 20-question, 30-minute KCB mock exams from the past-paper question bank.

Usage: python3 seed/build_mocks.py seed/kcb-aptitude.json

Adds (or replaces) these exams in the same JSON file:
  - KCB Mock 1, 2, 3: fixed papers, no question repeated across them, each with
    a mix of sections like the real paper (series, opposites, maths, logic...).
  - KCB Mock (random): all questions in the bank; every attempt draws 20 at random.
"""
import json
import random
import re
import sys

MOCKS = 3
PER_MOCK = 20
MINUTES = 30

# Section of each past-paper question, by its number.
SECTIONS = {
    "must be true": ["A3", "A4", "A5", "B1"],
    "money and percentages": ["A6", "A7", "A8", "A9", "A10", "A11", "B2", "B3", "B4", "B5"],
    "true/false/uncertain": ["A12", "A13", "B6", "B7"],
    "conclusions and assumptions": ["A14", "A15", "A52", "A53", "A54", "A55"],
    "letter series": ["A16", "A17", "A18", "B8"],
    "word problems": ["A19", "A21", "A22", "A23", "A24", "B9", "B10", "B11", "B12", "B13"],
    "number facts": ["A25", "A26", "A27", "A56", "A57", "A58", "A59", "A60"],
    "word order": ["A28", "A29", "A30"],
    "opposites": ["A31", "A32", "A33", "A34", "A35", "A36", "A37", "B14", "B15", "B16"],
    "number series": ["A38", "A39", "A40", "A41", "A42", "A43", "A44", "A45"],
    "complete the statement": ["A46", "A47", "A48", "A49", "A50", "A51"],
}

LABEL = re.compile(r"^([AB]\d+)\.\s*")


def main():
    path = sys.argv[1]
    exams = json.load(open(path))
    sources = [e for e in exams if not e["examName"].startswith("KCB Mock")]
    bank = {}
    for exam in sources:
        for q in exam["questions"]:
            bank[LABEL.match(q["q"]).group(1)] = q

    listed = {label for labels in SECTIONS.values() for label in labels}
    assert listed == set(bank), f"unsectioned: {set(bank) - listed}, unknown: {listed - set(bank)}"

    # Deal each section's questions round-robin across the mocks (fixed seed, so
    # re-running gives the same papers), then fill each mock to 20 by taking
    # sections in turn, so every paper gets a spread of question types.
    rng = random.Random(2026)
    dealt = [{s: [] for s in SECTIONS} for _ in range(MOCKS)]
    turn = 0
    for section, labels in SECTIONS.items():
        labels = labels[:]
        rng.shuffle(labels)
        for label in labels:
            dealt[turn % MOCKS][section].append(label)
            turn += 1

    mocks = []
    for i in range(MOCKS):
        chosen = []
        pools = {s: list(v) for s, v in dealt[i].items()}
        while len(chosen) < PER_MOCK and any(pools.values()):
            for section in SECTIONS:
                if pools[section] and len(chosen) < PER_MOCK:
                    chosen.append(pools[section].pop(0))
        rng.shuffle(chosen)
        mocks.append({
            "course": "KCB-PREP",
            "examName": f"KCB Mock {i + 1} (20 questions, 30 min)",
            "durationMinutes": MINUTES,
            "questions": [bank[label] for label in chosen],
        })

    mocks.append({
        "course": "KCB-PREP",
        "examName": "KCB Mock (random 20 each attempt, 30 min)",
        "durationMinutes": MINUTES,
        "questionsPerAttempt": PER_MOCK,
        "questions": list(bank.values()),
    })

    json.dump(sources + mocks, open(path, "w"), indent=1, ensure_ascii=False)
    used = [q["q"] for m in mocks[:MOCKS] for q in m["questions"]]
    assert len(used) == len(set(used)), "a question appears in two fixed mocks"
    for m in mocks:
        print(f"{m['examName']}: {len(m['questions'])} questions in the exam")


if __name__ == "__main__":
    main()
