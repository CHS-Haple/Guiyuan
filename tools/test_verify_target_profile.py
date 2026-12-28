"""Regression checks for source/profile drift, without modifying the checkout."""
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import json
from pathlib import Path
import runpy
import shutil
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path("app/src/main/kotlin/com/chaners/guiyuan/xposed")
PROFILE = Path("compat/targets/hyperos-17.03.260226.r.json")


class TargetProfileTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        shutil.copytree(ROOT / SOURCE, self.root / SOURCE)
        shutil.copytree(ROOT / PROFILE.parent, self.root / PROFILE.parent)
        script = self.root / "tools/verify_target_profile.py"
        script.parent.mkdir()
        shutil.copyfile(ROOT / "tools/verify_target_profile.py", script)

    def verify(self, failure=None):
        stdout, stderr = StringIO(), StringIO()
        script = str(self.root / "tools/verify_target_profile.py")
        # A fresh script namespace preserves the CLI's exit contract without a child process.
        with redirect_stdout(stdout), redirect_stderr(stderr):
            if failure is None:
                runpy.run_path(script, run_name="__main__")
            else:
                with self.assertRaises(SystemExit) as result:
                    runpy.run_path(script, run_name="__main__")
                self.assertEqual(result.exception.code, 1)
                self.assertIn(failure, stderr.getvalue())
        return stdout.getvalue()

    def test_recorded_sources_agree(self):
        output = self.verify()
        profile = json.loads((self.root / PROFILE).read_text(encoding="utf-8"))
        self.assertIn(
            f"Recorded hook point source identities consistent: {len(profile['hookPoints'])}",
            output,
        )

    def test_hook_drift_fails(self):
        cases = (
            (
                "HomeNativeMoveContract.kt", r"enableAnimation\$1",
                r"enableAnimation\$9", "homeNativeMoveGate",
            ),
            (
                "network/WifiStandardNativeContract.kt", r"wifiStandardFlow\$1",
                r"wifiStandardFlow\$9", "wifiStandardProduced",
            ),
            (
                "network/WifiStandardNativeContract.kt", '"invokeSuspend"',
                '"wrongMethod"', "wifiStandardProduced",
            ),
            (
                "network/SysUiNetworkSource.kt", r"\$bind\$1\$1\$5\$1",
                r"\$bind\$1\$1\$9\$1", "wifiStandardCollected",
            ),
            (
                "network/SysUiNetworkSource.kt", '"invokeSuspend"',
                '"wrongMethod"', "wifiStandardCollected",
            ),
            (
                "network/SysUiNetworkSource.kt",
                "type.getDeclaredMethod(COROUTINE_RESUME_METHOD, Any::class.java)",
                'type.getDeclaredMethod("wrongMethod", Any::class.java)',
                "wifiStandardCollected",
            ),
        )
        for file, original, replacement, hook in cases:
            with self.subTest(hook=hook, original=original):
                path = self.root / SOURCE / file
                text = path.read_text(encoding="utf-8")
                self.assertEqual(text.count(original), 1)
                try:
                    path.write_text(text.replace(original, replacement), encoding="utf-8")
                    self.verify(failure=hook)
                finally:
                    path.write_text(text, encoding="utf-8")

    def test_new_profile_hook_needs_source_check(self):
        path = self.root / PROFILE
        profile = json.loads(path.read_text(encoding="utf-8"))
        profile["hookPoints"]["uncheckedHook"] = profile["hookPoints"]["homeNativeMoveGate"]
        path.write_text(json.dumps(profile), encoding="utf-8")
        self.verify(failure="recorded hooks without source checks: uncheckedHook")

    def test_partial_literal_does_not_pass(self):
        path = self.root / SOURCE / "NativeStatusInventory.kt"
        text = path.read_text(encoding="utf-8")
        original = '"com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView"'
        self.assertEqual(text.count(original), 1)
        path.write_text(text.replace(original, original + ' + "WrongSuffix"'), encoding="utf-8")
        self.verify(failure="WIFI_VIEW_CLASS")


if __name__ == "__main__":
    unittest.main()
