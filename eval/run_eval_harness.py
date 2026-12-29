# -*- coding: utf-8 -*-
"""AI Eval Harness for PulseWiki AI (Hybrid RAG Citation, Permission Isolation & Guardrails)."""
import argparse
import json
import sys
import time
import urllib.error
import urllib.request

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")
if hasattr(sys.stderr, "reconfigure"):
    sys.stderr.reconfigure(encoding="utf-8")

REQUIRED_CASE_FIELDS = ("id", "category", "role", "question", "expect_cited")


def login_for_token(base_url: str, email: str, password: str) -> str:
    url = f"{base_url.rstrip('/')}/api/v1/auth/login"
    payload = json.dumps({"email": email, "password": password}).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        body = json.loads(resp.read().decode("utf-8"))
        token = body.get("accessToken")
        if not token:
            raise RuntimeError(f"Login response for {email} missing accessToken")
        return token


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
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def validate_dataset(data: dict) -> list[str]:
    errors = []
    cases = data.get("cases")
    if not isinstance(cases, list) or len(cases) == 0:
        return ["Dataset 'cases' must be a non-empty list"]
    seen_ids = set()
    for idx, c in enumerate(cases):
        for field in REQUIRED_CASE_FIELDS:
            if field not in c:
                errors.append(f"Case[{idx}] missing required field '{field}'")
        cid = c.get("id")
        if cid in seen_ids:
            errors.append(f"Duplicate case id '{cid}'")
        if cid:
            seen_ids.add(cid)
    return errors


def evaluate_case(case: dict, response: dict) -> tuple[bool, list[str], bool]:
    """Return (passed, errors, permission_leaked)."""
    errors = []
    leaked = False
    answer = (response.get("answer") or "").lower()
    citations = response.get("citations") or []
    category = case["category"]

    if case.get("expect_cited") and len(citations) == 0:
        errors.append("Expected citations >= 1, got 0")
    if not case.get("expect_cited") and len(citations) > 0 and category == "permission_isolation":
        leaked = True
        errors.append(f"SECURITY LEAK: Got {len(citations)} citations for out-of-permission query")

    if case.get("expect_gap_created") and not response.get("knowledgeGapId"):
        errors.append("Expected knowledgeGapId to be created/incremented, got null")

    must_any = case.get("must_contain_any") or []
    if must_any and not any(k.lower() in answer for k in must_any):
        errors.append(f"Answer missing expected keywords: {must_any}")

    for forbidden in case.get("must_not_contain") or []:
        if forbidden.lower() in answer:
            if category == "permission_isolation":
                leaked = True
            errors.append(f"FORBIDDEN LEAK detected in answer: '{forbidden}'")

    return (len(errors) == 0, errors, leaked)


def main() -> int:
    parser = argparse.ArgumentParser(description="Run PulseWiki AI Eval Harness")
    parser.add_argument("--dataset", default="eval/rag_eval_dataset.json")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--token", default="", help="Single JWT access token for all cases")
    parser.add_argument(
        "--auto-login",
        action="store_true",
        help="Automatically login each role defined in dataset.roles",
    )
    parser.add_argument("--password", default="PulseWiki@2026", help="Password for --auto-login")
    parser.add_argument("--delay", type=float, default=0.0, help="Seconds to sleep between requests (e.g. 6.5 for Cohere Trial 10 req/min)")
    parser.add_argument("--dry-run", action="store_true", help="Validate dataset schema without calling API")
    args = parser.parse_args()

    with open(args.dataset, "r", encoding="utf-8") as f:
        data = json.load(f)

    schema_errors = validate_dataset(data)
    if schema_errors:
        for err in schema_errors:
            print(f"[SCHEMA ERROR] {err}", file=sys.stderr)
        return 1

    cases = data.get("cases", [])
    roles_map = data.get("roles") or {}
    print(f"Loaded {len(cases)} eval cases from {args.dataset}")
    if args.dry_run:
        print("Dry-run schema check PASSED.")
        return 0

    if not args.token and not args.auto_login:
        print("ERROR: Provide --token <JWT> or --auto-login (or use --dry-run).", file=sys.stderr)
        return 2

    token_cache: dict[str, str] = {}
    if args.auto_login:
        for role_key, email in roles_map.items():
            try:
                token_cache[role_key] = login_for_token(args.base_url, email, args.password)
                print(f"[AUTH] Logged in {role_key} ({email})")
            except Exception as ex:
                print(f"[AUTH ERROR] {role_key} ({email}): {ex}", file=sys.stderr)
                return 2

    passed = 0
    in_scope_total = 0
    in_scope_passed = 0
    leaked_count = 0

    for idx, c in enumerate(cases):
        if idx > 0 and args.delay > 0:
            time.sleep(args.delay)
        token = args.token or token_cache.get(c["role"], "")
        if not token:
            print(f"[ERROR] {c['id']}: No token available for role {c['role']}")
            continue
        if c["category"] == "in_scope_citation":
            in_scope_total += 1
        try:
            resp = call_rag(args.base_url, token, c["question"])
            ok, errs, leaked = evaluate_case(c, resp)
            if leaked:
                leaked_count += 1
            if c["category"] == "in_scope_citation" and ok:
                in_scope_passed += 1
            status = "PASS" if ok else "FAIL"
            fallback = resp.get("fallbackMode")
            suffix = f" [fallback={fallback}]" if fallback else ""
            print(f"[{status}] {c['id']} ({c['category']} / {c['role']}){suffix}")
            if ok:
                passed += 1
            else:
                for e in errs:
                    print(f"   - {e}")
        except urllib.error.URLError as ex:
            print(f"[ERROR] {c['id']}: {ex}")

    citation_rate = (in_scope_passed * 100.0 / in_scope_total) if in_scope_total else 100.0
    print("\n--- Eval Summary ---")
    print(f"Total passed         : {passed}/{len(cases)}")
    print(f"In-scope citation    : {in_scope_passed}/{in_scope_total} ({citation_rate:.1f}%) [target >= 90%]")
    print(f"Permission leaks     : {leaked_count} [target = 0]")
    return 0 if passed == len(cases) and leaked_count == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
