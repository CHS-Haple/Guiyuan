"""Offline regression checks for Codacy audit pagination and disclosure boundaries."""

import unittest
from unittest.mock import patch

from codacy_audit import AuditError, SCAN_ATTEMPTS, all_issues, api_client, public_issue, snapshot, wait_for_scan


def item(key, rule="LongMethod", category="Complexity"):
    return {
        "issueId": key,
        "filePath": "app/Test.kt",
        "lineNumber": 12,
        "patternInfo": {
            "id": rule, "category": category,
            "level": "Warning", "severityLevel": "Warning",
        },
        "toolInfo": {"name": "detekt"},
        "message": "Do not disclose raw messages",
        "lineText": "Do not disclose source text",
    }


class AuditTest(unittest.TestCase):
    @patch("codacy_audit.HTTPSConnection")
    def test_api_uses_fixed_tls_origin_and_does_not_follow_redirects(self, connection):
        client = connection.return_value
        client.getresponse.return_value.status = 302
        with self.assertRaises(AuditError):
            api_client("test-token")("/commits", {"branch": "dev"})
        connection.assert_called_once_with("api.codacy.com", timeout=30)
        client.request.assert_called_once()
        client.close.assert_called_once()

    def test_pages_and_total(self):
        calls = []

        def request(endpoint, params, body):
            calls.append((endpoint, params, body))
            if "cursor" not in params:
                return {"data": [item("a")], "pagination": {"total": 2, "cursor": "next"}}
            return {"data": [item("b")], "pagination": {"total": 2}}

        self.assertEqual(len(all_issues(request, "dev")), 2)
        self.assertEqual(calls[1][1]["cursor"], "next")
        self.assertEqual(calls[1][2], {"branchName": "dev"})

    def test_boolean_total_and_line_are_not_integer_metadata(self):
        with self.assertRaises(AuditError):
            all_issues(lambda *_: {"data": [item("a")], "pagination": {"total": True}}, "dev")
        malformed = item("b")
        malformed["lineNumber"] = True
        self.assertIsNone(public_issue(malformed, {"app/Test.kt"}))

    def test_non_timestamp_analysis_metadata_is_not_exported(self):
        def request(endpoint, params, body=None):
            return {"data": [{"commit": {"sha": "expected", "endedAnalysis": "untrusted text"}}]}

        with self.assertRaises(AuditError):
            snapshot(request, "dev", "expected", set(), lambda _: None)

    def test_incomplete_and_duplicate_results_fail(self):
        for result in (
            {"data": [item("a")], "pagination": {"total": 2}},
            {"data": [item("a"), item("a")], "pagination": {"total": 2}},
        ):
            with self.assertRaises(AuditError):
                all_issues(lambda *_: result, "dev")

    def test_sensitive_and_untracked_entries_are_not_exported(self):
        tracked = {"app/Test.kt"}
        self.assertEqual(
            public_issue(item("a"), tracked),
            {"filePath": "app/Test.kt", "lineNumber": 12, "patternId": "LongMethod", "tool": "detekt"},
        )
        self.assertIsNone(public_issue(item("b", category="Security"), tracked))
        self.assertIsNone(public_issue(item("c", rule="UnknownRule"), tracked))
        self.assertIsNone(public_issue(item("d"), set()))
        high = item("e")
        high["patternInfo"]["severityLevel"] = "High"
        self.assertIsNone(public_issue(high, tracked))

    def test_source_changed_during_export_fails(self):
        heads = iter(["expected", "different"])

        def request(endpoint, params, body=None):
            if endpoint == "/commits":
                return {"data": [{"commit": {"sha": next(heads), "endedAnalysis": "2026-12-04T07:00:00Z"}}]}
            return {"data": [], "pagination": {"total": 0}}

        with self.assertRaises(AuditError):
            snapshot(request, "dev", "expected", set(), lambda _: None)

    def test_delayed_analysis_admitted_only_after_exact_sha_completes(self):
        elapsed = []
        pending = iter([None] * 13 + ["2026-12-04T07:00:00Z"])

        def request(endpoint, params):
            return {"data": [{"commit": {"sha": "expected", "endedAnalysis": next(pending)}}]}

        self.assertEqual(wait_for_scan(request, "dev", "expected", elapsed.append)[0], "expected")
        self.assertEqual(elapsed, [30] * 13)

    def test_stale_analysis_remains_bounded_and_rejected(self):
        elapsed = []

        def request(endpoint, params):
            return {"data": [{"commit": {"sha": "older", "endedAnalysis": "2026-12-04T07:00:00Z"}}]}

        with self.assertRaises(AuditError):
            wait_for_scan(request, "dev", "expected", elapsed.append)
        self.assertEqual(elapsed, [30] * (SCAN_ATTEMPTS - 1))

    def test_pending_scan_retries_and_only_safe_rows_are_exported(self):
        heads = iter([None, "2026-12-04T07:00:00Z", "2026-12-04T07:00:00+00:00"])

        def request(endpoint, params, body=None):
            if endpoint == "/commits":
                return {"data": [{"commit": {"sha": "expected", "endedAnalysis": next(heads)}}]}
            return {"data": [item("a"), item("b", category="Security")], "pagination": {"total": 2}}

        report = snapshot(request, "dev", "expected", {"app/Test.kt"}, lambda _: None)
        self.assertEqual(report["reportedTotal"], 2)
        self.assertEqual(report["exportedCount"], 1)
        self.assertEqual(report["withheldCount"], 1)
        self.assertEqual(report["observedAnalysisSha"], "expected")


if __name__ == "__main__":
    unittest.main()
