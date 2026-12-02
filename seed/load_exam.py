"""Load exams from a JSON file into a running examSys backend.

Usage:
    python3 seed/load_exam.py seed/kcb-aptitude.json            # load
    python3 seed/load_exam.py seed/kcb-aptitude.json --check    # validate only

Each question gives its correct answer as text; the loader turns it into the
letter (A, B, C...) that the student exam screen grades against. Exams whose
name already exists on the server are updated in place (options, answer and
explanation), so re-running is safe.
"""
import json
import os
import sys
import urllib.request

BASE = os.environ.get("EXAMSYS_URL", "http://localhost:8080")


def call(method, path, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = urllib.request.Request(BASE + path, data=data, method=method,
                                 headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=10) as resp:
        return json.loads(resp.read() or "null")


def validate(exams):
    problems = []
    for exam in exams:
        for q in exam["questions"]:
            opts = q["options"]
            if q["answer"] not in opts:
                problems.append(f"{q['q'][:40]}: answer not among options")
            if len(set(opts)) != len(opts):
                problems.append(f"{q['q'][:40]}: duplicate options")
            if len(opts) > 26:
                problems.append(f"{q['q'][:40]}: too many options")
    return problems


def main():
    path = sys.argv[1]
    with open(path) as f:
        exams = json.load(f)

    problems = validate(exams)
    if problems:
        print("\n".join(problems))
        sys.exit(1)
    total = sum(len(e["questions"]) for e in exams)
    print(f"{len(exams)} exams, {total} questions: all valid")
    if "--check" in sys.argv:
        return

    existing = {e["examName"]: e["id"] for e in call("GET", "/api/exams/")}
    for exam in exams:
        if exam["examName"] in existing:
            sync(existing[exam["examName"]], exam)
            continue
        created = call("POST", "/api/exams/create",
                       {"course": exam["course"], "examName": exam["examName"],
                        "durationMinutes": exam.get("durationMinutes"),
                        "questionsPerAttempt": exam.get("questionsPerAttempt")})
        for q in exam["questions"]:
            call("POST", "/api/questions/add", payload(created["id"], q))
        print(f"loaded exam {created['id']}: {exam['examName']} "
              f"({len(exam['questions'])} questions)")


def payload(exam_id, q):
    return {
        "examId": exam_id,
        "questionText": q["q"],
        "options": q["options"],
        "correctAnswer": chr(ord("A") + q["options"].index(q["answer"])),
        "explanation": q.get("why"),
    }


def sync(exam_id, exam):
    """Exam already on the server: update its questions (matched by text) in place."""
    by_text = {q["q"]: q for q in exam["questions"]}
    updated = 0
    for server_q in call("GET", f"/api/exams/{exam_id}/questions"):
        q = by_text.get(server_q["questionText"])
        if q is None:
            continue
        call("PUT", f"/api/exams/{exam_id}/questions/{server_q['id']}/update", payload(exam_id, q))
        updated += 1
    print(f"updated exam {exam_id}: {exam['examName']} ({updated} questions)")

if __name__ == "__main__":
    main()
