"""Read a source-matched Codacy branch snapshot without publishing sensitive findings."""

import json
from http.client import HTTPSConnection, HTTPException
import os
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlencode

API_HOST = "api.codacy.com"
BASE = "/api/v3/analysis/organizations/gh/CHS-Haple/repositories/Guiyuan"
SAFE_RULES = {
    "LongParameterList", "TooManyFunctions", "LongMethod", "LargeClass",
    "LabeledExpression", "StringLiteralDuplication",
    "Lizard_parameter-count-medium", "Lizard_file-nloc-medium",
}
SAFE_REFERENCE_RULE = "Agentlinter_consistency_referenced-files-exist"
PAGE_LIMIT = 100
MAX_PAGES = 100
SCAN_ATTEMPTS = 18  # Codacy can finish after the former 5.5-minute polling window.


class AuditError(Exception):
    """A deliberately sanitized failure."""


def api_client(token):
    def request(endpoint, params, body=None):
        if endpoint not in {"/commits", "/issues/search"}:
            raise AuditError("Unexpected Codacy endpoint")
        path = BASE + endpoint + "?" + urlencode(params)
        data = None if body is None else json.dumps(body).encode("utf-8")
        headers = {"Accept": "application/json", "project-token": token}
        if data is not None:
            headers["Content-Type"] = "application/json"
        # A fixed HTTPS origin, default certificate verification and no redirects.
        connection = HTTPSConnection(API_HOST, timeout=30)
        try:
            connection.request("GET" if data is None else "POST", path, body=data, headers=headers)
            response = connection.getresponse()
            if response.status != 200:
                raise AuditError(f"Codacy API HTTP {response.status}")
            payload = response.read(16 * 1024 * 1024 + 1)
            if len(payload) > 16 * 1024 * 1024:
                raise AuditError("Codacy response exceeds safety limit")
            return json.loads(payload)
        except (OSError, HTTPException, ValueError):
            raise AuditError("Codacy API request or response failed") from None
        finally:
            connection.close()

    return request


def scan_head(request, branch):
    data = request("/commits", {"branch": branch, "limit": 1}).get("data")
    if not isinstance(data, list) or not data:
        raise AuditError("No Codacy branch commit returned")
    entry = data[0]
    commit = entry.get("commit", {})
    ended = commit.get("endedAnalysis")
    if ended is None:
        return commit.get("sha"), None
    if not isinstance(ended, str):
        raise AuditError("Invalid Codacy analysis timestamp")
    try:
        parsed = datetime.fromisoformat(ended)
        if parsed.tzinfo is None:
            raise ValueError("Timezone required")
        canonical = parsed.astimezone(timezone.utc).isoformat()
    except (ValueError, OverflowError):
        raise AuditError("Invalid Codacy analysis timestamp") from None
    return commit.get("sha"), canonical


def wait_for_scan(request, branch, sha, sleep=time.sleep):
    for attempt in range(SCAN_ATTEMPTS):
        observed = scan_head(request, branch)
        if observed[0] == sha and observed[1]:
            return observed
        if attempt + 1 < SCAN_ATTEMPTS:
            sleep(30)
    raise AuditError("Codacy branch analysis not confirmed at requested SHA")


def all_issues(request, branch):
    cursor = None
    seen_cursors = set()
    issues = {}
    total = None
    for _ in range(MAX_PAGES):
        params = {"limit": PAGE_LIMIT}
        if cursor:
            params["cursor"] = cursor
        response = request("/issues/search", params, {"branchName": branch})
        data, pagination = response.get("data"), response.get("pagination")
        if not isinstance(data, list) or not isinstance(pagination, dict):
            raise AuditError("Unexpected Codacy issue response")
        reported = pagination.get("total")
        if not isinstance(reported, int) or isinstance(reported, bool) or reported < 0:
            raise AuditError("Codacy issue total missing or invalid")
        if total is not None and total != reported:
            raise AuditError("Codacy issue total changed during pagination")
        total = reported
        for issue in data:
            key = issue.get("issueId")
            if not isinstance(key, str) or not key or key in issues:
                raise AuditError("Missing or duplicate Codacy issue ID")
            issues[key] = issue
        cursor = pagination.get("cursor")
        if not cursor:
            if len(issues) != total:
                raise AuditError("Codacy issue count does not match reported total")
            return list(issues.values())
        if not isinstance(cursor, str) or cursor in seen_cursors or not data:
            raise AuditError("Invalid or repeated Codacy pagination cursor")
        seen_cursors.add(cursor)
    raise AuditError("Codacy pagination exceeded safety limit")


def public_issue(issue, tracked_paths):
    # The repository is public. Export only explicitly allowlisted benign
    # patterns, never arbitrary API messages, snippets, suggestions or advisories.
    pattern = issue.get("patternInfo", {})
    rule, category = pattern.get("id"), pattern.get("category")
    path, line = issue.get("filePath"), issue.get("lineNumber")
    tool = issue.get("toolInfo", {}).get("name")
    allowed = (
        category == "Complexity" and rule in SAFE_RULES
        and tool in {"detekt", "Lizard"}
        and pattern.get("level") in {"Info", "Warning"}
        and pattern.get("severityLevel") in {"Info", "Warning"}
    ) or (
        rule == SAFE_REFERENCE_RULE and category == "ErrorProne"
        and tool == "Agentlinter" and path == "AGENTS.md"
    )
    if not allowed or path not in tracked_paths or not isinstance(line, int) or isinstance(line, bool) or line < 1:
        return None
    return {"filePath": path, "lineNumber": line, "patternId": rule, "tool": tool}


def snapshot(request, branch, sha, tracked_paths, sleep=time.sleep):
    before = wait_for_scan(request, branch, sha, sleep)
    issues = all_issues(request, branch)
    if scan_head(request, branch) != before:
        raise AuditError("Codacy branch analysis changed during export")
    safe = [entry for issue in issues if (entry := public_issue(issue, tracked_paths))]
    safe.sort(key=lambda item: (item["filePath"], item["lineNumber"], item["patternId"]))
    return {
        "repository": "CHS-Haple/Guiyuan",
        "branch": branch,
        "requestedSha": sha,
        "observedAnalysisSha": before[0],
        "endedAnalysis": before[1],
        "exportedAt": datetime.now(timezone.utc).isoformat(),
        "source": "Codacy API v3 branch commits and paginated issue search",
        "reportedTotal": len(issues),
        "exportedCount": len(safe),
        "withheldCount": len(issues) - len(safe),
        "issues": safe,
    }


def main():
    token = os.environ.get("CODACY_PROJECT_TOKEN")
    branch = os.environ.get("GITHUB_REF_NAME")
    sha = os.environ.get("GITHUB_SHA")
    if not token or branch not in {"main", "dev"} or not sha:
        raise AuditError("Missing repository secret or trusted branch identity")
    manifest = Path(os.environ["RUNNER_TEMP"]) / "codacy-tracked-files"
    tracked = set(manifest.read_text(encoding="utf-8").split("\0"))
    report = snapshot(api_client(token), branch, sha, tracked)
    output = Path("codacy-audit.json")
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"Codacy snapshot: {report['reportedTotal']} total; "
          f"{report['exportedCount']} exported; {report['withheldCount']} withheld.")


if __name__ == "__main__":
    try:
        main()
    except AuditError as error:
        raise SystemExit(str(error)) from None
    except Exception:
        # Never dump remote response contents, credentials or arbitrary traceback data.
        raise SystemExit("Unexpected Codacy audit failure") from None
