import base64
import unittest

from admit_release_build import admit

REPO = "CHS-Haple/Guiyuan"
SHA = "a" * 40
OTHER = "b" * 40
ROOT = f"repos/{REPO}/"


def run(number=1, **changes):
    return {
        "id": number, "path": ".github/workflows/build.yml", "event": "push",
        "head_branch": "main", "head_sha": SHA, "head_repository": {"full_name": REPO},
        "repository": {"full_name": REPO}, "status": "completed", "conclusion": "success",
        **changes,
    }


def asset(**changes):
    return {
        "name": f"unsigned-main-{SHA}", "expired": False, "size_in_bytes": 100,
        "digest": "sha256:" + "e" * 64, **changes,
    }


class ReleaseAdmissionTest(unittest.TestCase):
    def setUp(self):
        self.responses = {
            ROOT + "branches/main": {"commit": {"sha": SHA}},
            ROOT + f"contents/gradle.properties?ref={SHA}": {
                "content": base64.b64encode(
                    b"combinedStatus.versionName=1.2.4\ncombinedStatus.buildId=20270101-2132\n"
                ).decode()
            },
            ROOT + "actions/runs/1": run(),
            ROOT + "actions/runs/1/artifacts?per_page=100": {"total_count": 1, "artifacts": [asset()]},
            ROOT + f"actions/workflows/build.yml/runs?branch=main&event=push&status=success&head_sha={SHA}&per_page=100":
            {"workflow_runs": [run()]},
        }

    def api(self, path):
        return self.responses[path]

    def manual(self):
        return admit(self.api, REPO, SHA, requested_version="1.2.4")

    def test_exact_artifact_reused_for_both_triggers(self):
        self.assertEqual(self.manual(), admit(self.api, REPO, SHA, source_run_id="1"))
        self.assertEqual(self.manual()["source_run_id"], "1")

    def test_expired_or_missing_artifact_permits_manual_source_build(self):
        for assets in ([], [asset(expired=True)]):
            self.responses[ROOT + "actions/runs/1/artifacts?per_page=100"] = {
                "total_count": len(assets), "artifacts": assets,
            }
            self.assertIsNone(self.manual())

    def test_stale_main_rejects_manual_and_skips_auto(self):
        self.responses[ROOT + "branches/main"] = {"commit": {"sha": OTHER}}
        self.assertIsNone(admit(self.api, REPO, SHA, source_run_id="1"))
        with self.assertRaises(ValueError):
            self.manual()

    def test_version_mismatch_rejected(self):
        with self.assertRaises(ValueError):
            admit(self.api, REPO, SHA, requested_version="1.2.5")

    def test_invalid_source_build_rejected(self):
        path = ROOT + f"contents/gradle.properties?ref={SHA}"
        for build in ("20270231-2133", "20270101-02133", "20270101-123456789"):
            self.responses[path]["content"] = base64.b64encode(
                f"combinedStatus.versionName=1.2.4\ncombinedStatus.buildId={build}\n".encode()
            ).decode()
            with self.subTest(build=build), self.assertRaises(ValueError):
                self.manual()

    def test_wrong_source_or_untrusted_runs_rejected(self):
        list_path = ROOT + f"actions/workflows/build.yml/runs?branch=main&event=push&status=success&head_sha={SHA}&per_page=100"
        for invalid in (run(head_sha=OTHER), run(event="pull_request"), run(conclusion="failure"),
                        run(head_repository={"full_name": "other/repo"})):
            self.responses[list_path] = {"workflow_runs": [invalid]}
            with self.assertRaises(ValueError):
                self.manual()

    def test_ambiguous_or_incomplete_artifacts_rejected(self):
        path = ROOT + "actions/runs/1/artifacts?per_page=100"
        for response in (
            {"total_count": 2, "artifacts": [asset(), asset()]},
            {"total_count": 2, "artifacts": [asset()]},
            {"total_count": 1, "artifacts": [asset(digest=None)]},
        ):
            self.responses[path] = response
            with self.assertRaises(ValueError):
                self.manual()

    def test_latest_eligible_run_is_preferred(self):
        path = ROOT + f"actions/workflows/build.yml/runs?branch=main&event=push&status=success&head_sha={SHA}&per_page=100"
        self.responses[path] = {"workflow_runs": [run(), run(2)]}
        self.responses[ROOT + "actions/runs/2"] = run(2)
        self.responses[ROOT + "actions/runs/2/artifacts?per_page=100"] = {"total_count": 1, "artifacts": [asset()]}
        self.assertEqual(self.manual()["source_run_id"], "2")

    def test_older_exact_run_reused_if_newer_artifact_expired(self):
        path = ROOT + f"actions/workflows/build.yml/runs?branch=main&event=push&status=success&head_sha={SHA}&per_page=100"
        self.responses[path] = {"workflow_runs": [run(), run(2)]}
        self.responses[ROOT + "actions/runs/2"] = run(2)
        self.responses[ROOT + "actions/runs/2/artifacts?per_page=100"] = {
            "total_count": 1, "artifacts": [asset(expired=True)]
        }
        self.assertEqual(self.manual()["source_run_id"], "1")

    def test_changed_run_identity_rejected(self):
        self.responses[ROOT + "actions/runs/1"] = run(head_sha=OTHER)
        with self.assertRaises(ValueError):
            self.manual()


if __name__ == "__main__":
    unittest.main()
