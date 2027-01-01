import base64
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from generate_update_manifest import generate
from republish_release import main, republish
from test_refresh_update_manifest import APK, FakeRelease, MANIFEST, REPO, ROOT, TAG, asset

OLD_SHA = "a" * 40
NEW_SHA = "b" * 40
NEW_APK = "Guiyuan-1.2.4-HyperOS-20270101-2133-release.apk"
BUILD = "20270101-2133"
CODE = "270101133"
NOTES = "New bilingual notes\n"


class FakeReplacement(FakeRelease):
    def __init__(self):
        super().__init__()
        self.tag_sha = OLD_SHA
        self.main_sha = NEW_SHA
        self.fail_tag = False
        self.corrupt_upload = False
        self.fail_manifest = False
        self.uploads = {}

    def api(self, path, *, paginate=False, method=None, fields=None, upload=None, upload_type="application/json"):
        if path == ROOT + "branches/main":
            return {"commit": {"sha": self.main_sha}}
        if path == ROOT + f"git/ref/tags/{TAG}":
            return {"object": {"type": "commit", "sha": self.tag_sha}}
        if path == ROOT + f"git/refs/tags/{TAG}" and method == "PATCH":
            self.ops.append(("tag", fields))
            if self.fail_tag:
                raise ValueError("tag update failed")
            assert fields == {"sha": NEW_SHA, "force": False}
            self.tag_sha = NEW_SHA
            return {"object": {"type": "commit", "sha": NEW_SHA}}
        if path == ROOT + f"commits/{TAG}":
            return {"sha": self.tag_sha}
        if path == ROOT + "contents/gradle.properties?ref=" + NEW_SHA:
            return {"content": base64.b64encode(
                b"combinedStatus.versionName=1.2.4\ncombinedStatus.versionCode=270101133\n"
                b"combinedStatus.buildId=20270101-2133\n"
            ).decode()}
        if path == ROOT + "releases/1" and method == "PATCH":
            self.ops.append(("body", fields))
            self.release.update(fields)
            return self.release.copy()
        if path == ROOT + "releases/1/assets" and upload is not None:
            name, payload = upload
            number = max(self.assets) + 1
            self.assets[number] = asset(number, name, payload)
            self.uploads[name] = payload
            self.ops.append(("upload", name, upload_type))
            if self.corrupt_upload:
                self.assets[number]["digest"] = "sha256:" + "f" * 64
            if self.edit_after_upload:
                self.release["body"] = "Concurrent edit"
            return self.assets[number].copy()
        if path == ROOT + "releases/assets/5" and method == "PATCH" and self.fail_manifest and fields["name"] == MANIFEST:
            raise ValueError("manifest rename failed")
        return super().api(path, paginate=paginate, method=method, fields=fields, upload=upload)

    def replace(self, version="1.2.4", build=BUILD, code=CODE, tamper=False, cli=False):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            apk = directory / NEW_APK
            apk.write_bytes(b"new signed apk fixture")
            notes = directory / "notes.md"
            notes.write_text(NOTES, encoding="utf-8")
            manifest = directory / MANIFEST
            pages = self.api(ROOT + "releases?per_page=100", paginate=True)
            manifest.write_bytes(b"corrupt" if tamper else generate("1.2.4", BUILD, apk, NOTES, pages)[0])
            source = {"version": version, "build": build, "code": code, "sha": NEW_SHA}
            if cli:
                argv = ["republish_release.py"]
                for key, value in {**source, "apk": apk, "manifest": manifest, "notes": notes}.items():
                    argv.extend((f"--{key}", str(value)))
                env = {"GITHUB_REPOSITORY": REPO,
                       "GITHUB_RUN_ID": "123", "GITHUB_RUN_ATTEMPT": "1"}
                with patch.dict(os.environ, env, clear=True), patch("sys.argv", argv):
                    main(api=self.api)
            else:
                republish(self.api, REPO, source, apk=apk, manifest=manifest, notes=notes, suffix="123-1")


class ReplacementTest(unittest.TestCase):
    def setUp(self):
        self.repo = FakeReplacement()

    def assert_old_assets(self):
        self.assertEqual(self.repo.assets[2]["name"], APK)
        self.assertEqual(self.repo.assets[3]["name"], MANIFEST)
        self.assertFalse(any(op[0] == "DELETE" for op in self.repo.ops))

    def test_verified_replacement_keeps_release_record_and_history(self):
        self.repo.replace()
        self.assertEqual(self.repo.release["id"], 1)
        self.assertEqual(self.repo.release["tag_name"], TAG)
        self.assertEqual(self.repo.tag_sha, NEW_SHA)
        self.assertEqual(self.repo.release["body"], NOTES)
        self.assertEqual({a["name"] for a in self.repo.assets.values()}, {NEW_APK, MANIFEST})
        self.assertEqual([op[0] for op in self.repo.ops], ["upload", "upload", "tag", "body", "PATCH", "PATCH", "DELETE", "DELETE"])
        self.assertEqual(self.repo.ops[0][2], "application/octet-stream")
        doc = json.loads(self.repo.uploads["update-candidate-123-1.json"])
        self.assertEqual(doc["build"], BUILD)
        self.assertEqual(doc["history"], [{"tag": "v1.2.3", "notes": "Earlier notes"}])
        self.assertEqual(doc["apk"]["sha256"], self.repo.assets[4]["digest"].split(":")[1])

    def test_workflow_cli_executes_verified_replacement(self):
        self.repo.replace(cli=True)
        self.assertEqual(self.repo.tag_sha, NEW_SHA)
        self.assertEqual({a["name"] for a in self.repo.assets.values()}, {NEW_APK, MANIFEST})
        doc = json.loads(self.repo.uploads["update-candidate-123-1.json"])
        self.assertEqual(doc["build"], BUILD)

    def test_workflow_cli_without_auth_fails_before_publication(self):
        argv = ["republish_release.py", "--version", "1.2.4", "--build", BUILD,
                "--code", CODE, "--sha", NEW_SHA, "--apk", NEW_APK,
                "--manifest", MANIFEST, "--notes", "notes.md"]
        with patch.dict(os.environ, {}, clear=True), patch("sys.argv", argv):
            with self.assertRaises(KeyError) as failure:
                main()
            self.assertEqual(failure.exception.args, ("GH_TOKEN",))

    def test_other_version_same_build_or_nonincreasing_code_rejected(self):
        for args in ({"version": "1.2.3"}, {"build": "20270101-2132"}, {"code": "270101132"}):
            with self.subTest(args=args), self.assertRaises(ValueError):
                self.repo.replace(**args)
        self.assertEqual(self.repo.ops, [])
        self.assert_old_assets()

    def test_backdated_replacement_rejected_before_writes(self):
        with self.assertRaisesRegex(ValueError, "Build date must not decrease"):
            self.repo.replace(build="20261231-2134", code="270101134")
        self.assertEqual(self.repo.ops, [])
        self.assert_old_assets()

    def test_stale_main_or_immutable_release_rejected(self):
        self.repo.main_sha = OLD_SHA
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.repo.main_sha = NEW_SHA
        self.repo.release["immutable"] = True
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual(self.repo.ops, [])
        self.assert_old_assets()

    def test_manifest_mismatch_rejected_before_writes(self):
        with self.assertRaises(ValueError):
            self.repo.replace(tamper=True)
        self.assertEqual(self.repo.ops, [])
        self.assert_old_assets()

    def test_staged_digest_mismatch_keeps_old_release(self):
        self.repo.corrupt_upload = True
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual([op[0] for op in self.repo.ops], ["upload"])
        self.assertEqual(self.repo.tag_sha, OLD_SHA)
        self.assert_old_assets()

    def test_concurrent_release_edit_keeps_old_assets(self):
        self.repo.edit_after_upload = True
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual(self.repo.tag_sha, OLD_SHA)
        self.assert_old_assets()

    def test_tag_failure_keeps_old_assets(self):
        self.repo.fail_tag = True
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual(self.repo.tag_sha, OLD_SHA)
        self.assert_old_assets()

    def test_manifest_failure_restores_old_metadata_without_deleting_apk(self):
        self.repo.fail_manifest = True
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual(self.repo.tag_sha, NEW_SHA)
        self.assert_old_assets()

    def test_existing_staging_asset_fails_before_writes(self):
        self.repo.assets[8] = asset(8, "update-candidate-123-1.json", b"prior attempt")
        with self.assertRaises(ValueError):
            self.repo.replace()
        self.assertEqual(self.repo.ops, [])
        self.assert_old_assets()


if __name__ == "__main__":
    unittest.main()
