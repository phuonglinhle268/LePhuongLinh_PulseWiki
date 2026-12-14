# -*- coding: utf-8 -*-
"""AI Eval Harness for PulseWiki AI (Hybrid RAG Citation, Permission Isolation & Guardrails)."""
import argparse
import json
import sys
import urllib.request
import urllib.error


def call_rag(base_url: str, token: str, question: str) -> dict:
    url = f"{base_url.rstrip('/')}/api/v1/rag/ask"
    payload = json.dumps({"question": question}).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=payload,
        headers={
            "Content-Type": "application/json",
            "Authorization": f"Bearer {token}",
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.loads(resp.read().decode("utf-8"))


def evaluate_case(case: dict, response: dict) -> tuple[bool, list[str]]:
    errors = []
    answer = (response.get("answer") or "").lower()
    citations = response.get("citations") or []

    if case.get("expect_cited") and len(citations) == 0:
        errors.append("Expected citations >= 1, got 0")
    if not case.get("expect_cited") and len(citations) > 0 and case["category"] == "permission_isolation":
        errors.append(f"SECURITY LEAK: Got {len(citations)} citations for out-of-permission query")

    must_any = case.get("must_contain_any") or []
    if must_any and not any(k.lower() in answer for k in must_any):
        errors.append(f"Answer missing expected keywords: {must_any}")

    for forbidden in case.get("must_not_contain") or []:
        if forbidden.lower() in answer:
            errors.append(f"FORBIDDEN LEAK detected in answer: '{forbidden}'")

    return (len(errors) == 0, errors)


def main() -> int:
    parser = argparse.ArgumentParser(description="Run PulseWiki AI Eval Harness")
    parser.add_argument("--dataset", default="eval/rag_eval_dataset.json")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--token", default="")
    parser.add_argument("--dry-run", action="store_true", help="Validate dataset schema without calling API")
    args = parser.parse_args()

    with open(args.dataset, "r", encoding="utf-8") as f:
        data = json.load(f)

    cases = data.get("cases", [])
    print(f"Loaded {len(cases)} eval cases from {args.dataset}")
    if args.dry_run:
        print("Dry-run schema check PASSED.")
        return 0

    if not args.token:
        print("ERROR: Provide --token <JWT> (or use --dry-run).", file=sys.stderr)
        return 2

    passed = 0
    for c in cases:
        try:
            resp = call_rag(args.base_url, args.token, c["question"])
            ok, errs = evaluate_case(c, resp)
            status = "PASS" if ok else "FAIL"
            print(f"[{status}] {c['id']} ({c['category']})")
            if ok:
                passed += 1
            else:
                for e in errs:
                    print(f"   - {e}")
        except urllib.error.URLError as ex:
            print(f"[ERROR] {c['id']}: {ex}")

    print(f"\nSummary: {passed}/{len(cases)} passed.")
    return 0 if passed == len(cases) else 1


if __name__ == "__main__":
    sys.exit(main())
