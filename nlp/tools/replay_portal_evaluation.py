"""Collect and review final ASK responses from a loopback demo portal."""

import argparse
import csv
import hashlib
import http.cookiejar
import io
import json
from collections import Counter
from pathlib import Path
from time import perf_counter
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPCookieProcessor, ProxyHandler, Request, build_opener

PRIVACY_EXPECTED = "개인정보 경고"
NO_ANSWER_EXPECTED = "답 없음"
REVIEW_COLUMNS = ["caseId", "observationSha256", "correct"]


class DemoPortal:
    def __init__(self, url, email, name):
        parsed = urlsplit(url)
        if parsed.scheme != "http" or parsed.hostname != "127.0.0.1":
            raise ValueError("The replay requires an isolated loopback demo server")
        self.url = url.rstrip("/")
        self.client = build_opener(ProxyHandler({}), HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.token = ""
        config = self.get("/api/auth/config")
        if config["mode"] != "DEMO":
            raise ValueError("Expected demo auth")
        self.token = config["csrfToken"]
        status, _ = self.request("/api/auth/login", {"email": email, "name": name})
        if status != 200:
            raise ValueError(f"Demo sign-in failed with HTTP {status}")
        self.token = self.get("/api/auth/config")["csrfToken"]

    def request(self, path, body=None, method=None):
        data = None if body is None else json.dumps(body).encode("utf-8")
        headers = {"Content-Type": "application/json", "X-CSRF-Token": self.token}
        request = Request(self.url + path, data=data, headers=headers, method=method)
        try:
            with self.client.open(request, timeout=60) as response:
                return response.status, self.read_json(response, "INVALID_RESPONSE")
        except HTTPError as exc:
            return exc.code, self.read_json(exc, "HTTP_ERROR")
        except (URLError, TimeoutError):
            return None, {"error": {"code": "CONNECTION_ERROR"}}

    @staticmethod
    def read_json(response, invalid_code):
        try:
            body = json.load(response)
            if isinstance(body, dict):
                return body
        except (ValueError, UnicodeError):
            pass
        return {"error": {"code": invalid_code}}

    def get(self, path):
        status, result = self.request(path)
        if status != 200:
            raise ValueError(f"GET failed with HTTP {status}")
        return result

    def records(self, kind, business_id):
        records = []
        page = 1
        while True:
            query = urlencode({"businessId": business_id, "page": page, "size": 100})
            result = self.get(f"/api/admin/{kind}?{query}")
            records.extend(result["items"])
            if page >= result["totalPages"]:
                return records
            page += 1


def read_cases(raw):
    if not raw or len(raw) > 2_000_000:
        raise ValueError("The evaluation CSV must be nonempty and at most 2 MB")
    reader = csv.DictReader(io.StringIO(raw.decode("utf-8-sig")), strict=True)
    if reader.fieldnames != ["question", "expected_intent"]:
        raise ValueError("Expected the CSV header question,expected_intent")
    cases = list(reader)
    if not 1 <= len(cases) <= 1000:
        raise ValueError("Expected 1 to 1000 evaluation questions")
    for case in cases:
        question = case.get("question") or ""
        label = case.get("expected_intent") or ""
        if None in case or not 1 <= len(question.strip()) <= 1000 or not label.strip():
            raise ValueError("Each evaluation row must have a question and its expected intent")
    return cases


def collect(portal, business_id, raw):
    cases = read_cases(raw)
    intents = {row["id"]: row["key"].lower() for row in portal.records("intents", business_id)}
    answers = {row["id"]: row["key"] for row in portal.records("qa", business_id)}
    allowed_labels = set(intents.values()) | {PRIVACY_EXPECTED, NO_ANSWER_EXPECTED}
    if any(case["expected_intent"].strip().lower() not in allowed_labels for case in cases):
        raise ValueError("At least one expected intent is not available in the selected business")
    rows = []
    for index, case in enumerate(cases, 1):
        expected = case["expected_intent"].strip().lower()
        question = case["question"]
        started = perf_counter()
        status, result = portal.request("/api/ask", {"businessId": business_id, "question": question})
        elapsed_ms = round((perf_counter() - started) * 1000, 2)
        answer = result.get("answer") or {}
        error = result.get("error", {}).get("code")
        candidates = [intents.get(item["intentId"]) for item in result.get("candidates", [])]
        intent = intents.get(result.get("intentId"))
        rows.append({
            "caseId": f"E{index:03}",
            "expected": expected,
            "question": "[개인정보 경고 문항]" if expected == PRIVACY_EXPECTED
            or error == "PERSONAL_DATA_DETECTED" else question,
            "http": status,
            "error": error,
            "result": result.get("resultType"),
            "intent": intent,
            "candidates": candidates,
            "autoIntent": status == 200 and intent is not None,
            "answerKey": answers.get(answer.get("qaId")),
            "answer": answer.get("text"),
            "screenPath": result.get("screenPath"),
            "citations": [
                {key: citation.get(key) for key in ("title", "page", "excerpt")}
                for citation in result.get("citations", [])
            ],
            "elapsedMs": elapsed_ms,
        })
    return rows, hashlib.sha256(raw).hexdigest()


def summarize(rows):
    privacy = [row for row in rows if row["expected"] == PRIVACY_EXPECTED]
    negative = [row for row in rows if row["expected"] == NO_ANSWER_EXPECTED]
    supported = [row for row in rows if row["expected"] not in {PRIVACY_EXPECTED, NO_ANSWER_EXPECTED}]
    regular = supported + negative
    direct = [row for row in regular if row["autoIntent"]]
    return {
        "supportedCases": len(supported),
        "supportedTop3OrAutoIntentHit": sum(
            row["expected"] in row["candidates"] or row["expected"] == row["intent"] for row in supported
        ),
        "regularCases": len(regular),
        "autoIntentCases": len(direct),
        "autoQaAnswers": sum(row["result"] == "ANSWER" for row in direct),
        "autoIntentMatches": sum(row["intent"] == row["expected"] for row in direct),
        "negativeCases": len(negative),
        "negativeResults": dict(Counter(row["result"] for row in negative)),
        "privacyCases": len(privacy),
        "privacyWarnings": sum(
            row["http"] == 422 and row["error"] == "PERSONAL_DATA_DETECTED" for row in privacy
        ),
        "unexpectedResponseErrors": sum(row["http"] != 200 or bool(row["error"]) for row in regular),
        "finalAnswerCorrectness": "requires human review of actual answer and source",
    }


def observation_sha256(observation):
    raw = json.dumps(observation, ensure_ascii=False, sort_keys=True,
                     separators=(",", ":"), allow_nan=False).encode("utf-8")
    return hashlib.sha256(raw).hexdigest()


def direct_case_ids(observation):
    return [
        row["caseId"] for row in observation["rows"]
        if row["autoIntent"] and row["expected"] != PRIVACY_EXPECTED
    ]


def review_template(observation, stream):
    writer = csv.DictWriter(stream, fieldnames=REVIEW_COLUMNS)
    writer.writeheader()
    digest = observation_sha256(observation)
    for case_id in direct_case_ids(observation):
        writer.writerow({"caseId": case_id, "observationSha256": digest, "correct": ""})


def score_review(observation, stream):
    reader = csv.DictReader(stream, strict=True)
    if reader.fieldnames != REVIEW_COLUMNS:
        raise ValueError("Use the generated review CSV")
    digest = observation_sha256(observation)
    expected = set(direct_case_ids(observation))
    seen = set()
    counts = Counter()
    for row in reader:
        case_id = row["caseId"]
        verdict = (row["correct"] or "").strip().upper()
        if None in row or row["correct"] is None or case_id not in expected or case_id in seen:
            raise ValueError("Unexpected, incomplete or duplicate review row")
        if row["observationSha256"] != digest or verdict not in {"", "YES", "NO"}:
            raise ValueError("The review does not match the observation or verdict format")
        seen.add(case_id)
        counts[verdict] += 1
    if seen != expected:
        raise ValueError("The review must retain all original direct-answer rows")
    reviewed = counts["YES"] + counts["NO"]
    return {
        "direct": len(expected),
        "reviewed": reviewed,
        "correct": counts["YES"],
        "incorrect": counts["NO"],
        "pending": counts[""],
        "accuracyAmongReviewed": counts["YES"] / reviewed if reviewed else None,
    }


def collect_command(args):
    portal = DemoPortal(args.url, args.email, args.name)
    rows, digest = collect(portal, args.business, args.input.read_bytes())
    summary = summarize(rows)
    observation = {"setting": args.setting, "inputSha256": digest, "summary": summary, "rows": rows}
    with args.output.open("x", encoding="utf-8") as stream:
        json.dump(observation, stream, ensure_ascii=False, indent=2)
    if args.review_output:
        with args.review_output.open("x", encoding="utf-8-sig", newline="") as stream:
            review_template(observation, stream)
    print(json.dumps(summary, ensure_ascii=True))


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(dest="command", required=True)
    collect_parser = commands.add_parser("collect")
    for flag in ("url", "business", "email", "name", "setting"):
        collect_parser.add_argument("--" + flag, required=True)
    for flag in ("input", "output"):
        collect_parser.add_argument("--" + flag, required=True, type=Path)
    collect_parser.add_argument("--review-output", type=Path)
    score_parser = commands.add_parser("score")
    score_parser.add_argument("--observation", required=True, type=Path)
    score_parser.add_argument("--review", required=True, type=Path)
    args = parser.parse_args()
    if args.command == "collect":
        collect_command(args)
        return
    observation = json.loads(args.observation.read_text(encoding="utf-8"))
    with args.review.open(encoding="utf-8-sig", newline="") as stream:
        print(json.dumps(score_review(observation, stream)))


if __name__ == "__main__":
    main()
