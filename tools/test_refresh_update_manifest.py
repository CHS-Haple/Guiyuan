import base64
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

from refresh_update_manifest import MANIFEST, prepare, refresh, read_identity

REPO = "CHS-Haple/Guiyuan"
TAG = "v1.2.4"
APK = "Guiyuan-1.2.4-HyperOS-20270101-2132-release.apk"
APK_BYTES = b"verified fixture apk"
ROOT = f"repos/{REPO}/"


def asset(number, name, body):
    return {
        "id": number, "name": name, "state": "uploaded", "size": len(body),
        "digest": "sha256:" + hashlib.sha256(body).hexdigest(),
    }


class FakeRelease:
    def __init__(self):
        self.release = {"id": 1, "tag_name": TAG, "draft": False, "prerelease": False,
                        "immutable": False, "body": "Current bilingual release notes"}
        self.assets = {2: asset(2, APK, APK_BYTES), 3: asset(3, MANIFEST, b"old update")}
        self.payload = None
        self.ops = []
        self.fail_rename = False
        self.lost_response = False
        self.edit_after_upload = False
        self.verified = False

    def api(self, path, *, paginate=False, method=None, fields=None, upload=None):
        if path == ROOT + "releases/latest":
            return self.release.copy()
        if path == ROOT + f"commits/{TAG}":
            return {"sha": "a" * 40}
        if path == ROOT + "contents/gradle.properties?ref=" + "a" * 40:
            return {"content": base64.b64encode(
                b"combinedStatus.versionName=1.2.4\ncombinedStatus.versionCode=270101132\n"
                b"combinedStatus.buildId=20270101-2132\n"
            ).decode()}
        if path == ROOT + "releases?per_page=100" and paginate:
            return [[self.release.copy(), {"id": 5, "tag_name": "v1.2.3", "draft": False,
                                            "prerelease": False, "body": "Earlier notes"}]]
        if path == ROOT + "releases/1/assets?per_page=100" and paginate:
            return [[item.copy() for item in self.assets.values()]]
        if path == ROOT + "releases/1/assets" and upload is not None:
            name, payload = upload
            self.payload = payload
            self.assets[4] = asset(4, name, payload)
            self.ops.append(("upload", 4, None))
            if self.edit_after_upload:
                self.release["body"] = "Edited during refresh"
            return self.assets[4].copy()

        prefix = ROOT + "releases/assets/"
        if path.startswith(prefix):
            number = int(path.removeprefix(prefix))
            self.ops.append((method, number, fields))
            if method == "PATCH":
                if number == 4 and fields["name"] == MANIFEST and self.fail_rename:
                    raise ValueError("fixture rename failure")
                self.assets[number]["name"] = fields["name"]
                if number == 4 and fields["name"] == MANIFEST and self.lost_response:
                    raise ValueError("fixture rename failure")
                return self.assets[number].copy()
            if method == "DELETE":
                del self.assets[number]
                return None
        raise AssertionError(path)

    def run(self, dry=False):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            outputs = prepare(self.api, REPO, directory)
            assert outputs == {"tag": TAG, "version": "1.2.4", "code": "270101132", "apk": APK}
            (directory / APK).write_bytes(APK_BYTES)
            # Simulate the workflow's separately tested signed-APK verification.
            self.verified = True
            refresh(self.api, REPO, directory, "123-1", dry_run=dry)


class RefreshTest(unittest.TestCase):
    def setUp(self):
        self.repo = FakeRelease()

    def test_refresh_verifies_published_apk_and_preserves_history(self):
        self.repo.run()
        self.assertTrue(self.repo.verified)
        self.assertEqual(self.repo.assets[2]["name"], APK)
        self.assertEqual(self.repo.assets[4]["name"], MANIFEST)
        self.assertNotIn(3, self.repo.assets)
        data = json.loads(self.repo.payload)
        self.assertEqual(data["tag"], TAG)
        self.assertEqual(data["history"], [{"tag": "v1.2.3", "notes": "Earlier notes"}])
        self.assertEqual(data["apk"]["sha256"], self.repo.assets[2]["digest"].split(":")[1])
        self.assertEqual([op[0] for op in self.repo.ops], ["upload", "PATCH", "PATCH", "DELETE"])

    def test_dry_run_never_writes(self):
        self.repo.run(dry=True)
        self.assertTrue(self.repo.verified)
        self.assertEqual(self.repo.ops, [])
        self.assertEqual(self.repo.assets[3]["name"], MANIFEST)

    def test_same_bytes_noop(self):
        self.repo.run()
        self.repo.ops.clear()
        self.repo.run()
        self.assertEqual(self.repo.ops, [])

    def test_bad_apk_digest_preserves_existing_asset(self):
        self.repo.assets[2]["digest"] = "sha256:" + "a" * 64
        with self.assertRaises(ValueError):
            self.repo.run()
        self.assertEqual(self.repo.ops, [])

    def test_release_edit_during_refresh_never_replaces_official_asset(self):
        self.repo.edit_after_upload = True
        with self.assertRaises(ValueError):
            self.repo.run()
        self.assertEqual(self.repo.assets[3]["name"], MANIFEST)
        self.assertEqual([op[0] for op in self.repo.ops], ["upload"])

    def test_failed_rename_rolls_back_old_asset(self):
        self.repo.fail_rename = True
        with self.assertRaises(ValueError):
            self.repo.run()
        self.assertEqual(self.repo.assets[3]["name"], MANIFEST)
        self.assertNotIn("DELETE", [op[0] for op in self.repo.ops])

    def test_lost_rename_response_recognizes_verified_new_asset(self):
        self.repo.lost_response = True
        self.repo.run()
        self.assertEqual(self.repo.assets[4]["name"], MANIFEST)
        self.assertNotIn(3, self.repo.assets)

    def test_missing_manifest_can_be_recreated(self):
        del self.repo.assets[3]
        self.repo.run()
        self.assertEqual(self.repo.assets[4]["name"], MANIFEST)

    def test_immutable_or_prerelease_rejected(self):
        for key in ("immutable", "prerelease"):
            self.repo.release[key] = True
            with self.assertRaises(ValueError):
                read_identity(self.repo.api, REPO)
            self.repo.release[key] = False

    def test_invalid_stable_build_rejected_before_asset_lookup(self):
        def api(path, **kwargs):
            if path.startswith(ROOT + "contents/gradle.properties"):
                return {"content": base64.b64encode(
                    b"combinedStatus.versionName=1.2.4\ncombinedStatus.versionCode=270101132\n"
                    b"combinedStatus.buildId=20270231-2132\n"
                ).decode()}
            if "/assets" in path:
                self.fail("Invalid Build reached asset lookup")
            return self.repo.api(path, **kwargs)

        with self.assertRaises(ValueError):
            read_identity(api, REPO)
        self.assertEqual(self.repo.ops, [])

    def test_duplicate_official_apk_rejected(self):
        self.repo.assets[7] = asset(7, APK, APK_BYTES)
        with self.assertRaises(ValueError):
            self.repo.run()
        self.assertEqual(self.repo.ops, [])


if __name__ == "__main__":
    unittest.main()
