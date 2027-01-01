import hashlib
import json
import pathlib
import tempfile
import unittest

from generate_update_manifest import MAX_BYTES, generate


def release(tag, body, *, draft=False, prerelease=False):
    return {"tag_name": tag, "body": body, "draft": draft, "prerelease": prerelease}


class UpdateManifestTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.apk = pathlib.Path(self.folder.name) / "Guiyuan-1.2.2-HyperOS-20261226-2107-release.apk"
        self.apk.write_bytes(b"signed APK fixture")

    def build(self, entries, notes="正式版本日志", **kwargs):
        return generate(
            kwargs.get("version", "1.2.2"),
            kwargs.get("build", "20261226-2107"),
            kwargs.get("apk", self.apk),
            notes,
            [entries],
        )

    def test_official_asset_and_stable_history(self):
        payload, kept, total = self.build([
            release("v1.0.0", "old"),
            release("v1.2.0", "newer"),
            release("v1.2.2", "current"),
            release("v1.3.0", "draft", draft=True),
            release("v1.3.0", "pre", prerelease=True),
            release("nightly", "test"),
        ])
        d = json.loads(payload)
        self.assertEqual((2, 2), (kept, total))
        self.assertEqual(d["schema"], 1)
        self.assertEqual(d["tag"], "v1.2.2")
        self.assertEqual(d["build"], "20261226-2107")
        self.assertEqual(d["notes"], "正式版本日志")
        self.assertEqual(d["apk"], {
            "name": self.apk.name,
            "sha256": hashlib.sha256(self.apk.read_bytes()).hexdigest(),
            "size": self.apk.stat().st_size,
        })
        self.assertEqual([r["tag"] for r in d["history"]], ["v1.2.0", "v1.0.0"])
        fixture = pathlib.Path(__file__).resolve().parents[1] / "app/src/test/resources/update-manifest-v1.json"
        self.assertEqual(payload, fixture.read_bytes())

    def test_rejects_conflicting_or_newer_releases(self):
        for entries in (
            [release("v1.1.0", "a"), release("1.1.0", "b")],
            [release("v1.3.0", "newer")],
            [release("1.2.2", "ambiguous current")],
        ):
            with self.subTest(entries=entries), self.assertRaises(ValueError):
                self.build(entries)

    def test_rejects_invalid_release_identity(self):
        for kwargs in ({"version": "1.2.2-rc"},
                       {"build": "20260230-2107"},
                       {"build": "20261226-02107"},
                       {"build": "20261226-123456789"},
                       {"apk": self.apk.with_name("canary.apk")}):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                self.build([], **kwargs)
        with self.assertRaises(ValueError):
            self.build([], notes=" ")

    def test_history_boundary_does_not_remove_latest_or_skip_intermediate_versions(self):
        payload, kept, total = self.build([
            release("v1.2.1", "a" * (MAX_BYTES // 2)),
            release("v1.2.0", "b" * (MAX_BYTES // 2)),
            release("v1.1.0", "small older entry"),
        ])
        self.assertLessEqual(len(payload), MAX_BYTES)
        self.assertEqual((1, 3), (kept, total))
        self.assertEqual([r["tag"] for r in json.loads(payload)["history"]], ["v1.2.1"])
        with self.assertRaises(ValueError):
            self.build([], notes="x" * MAX_BYTES)


if __name__ == "__main__":
    unittest.main()
