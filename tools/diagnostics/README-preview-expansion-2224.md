# Preview Expansion diagnostic (#2224)

This is a disposable investigation tool, **not** an app runtime fix or an upstream patch.

1. Check out `compose-miuix-ui/miuix` at exact revision `48dfafa8241a10f418fe99941e752e83fc23ba95` in a **clean, separate** working directory. Do not edit the tracked Guiyuan dependency coordinates.
2. Run `python3 tools/diagnostics/preview_expansion_2224.py /absolute/path/to/miuix` from the Guiyuan checkout. The script refuses any other revision or dirty source tree, then instruments only two upstream navigation files.
3. Build the Guiyuan diagnostic candidate using the existing source substitution: `./gradlew -Pgy.os4.miuixDir=/absolute/path/to/miuix -Pgy.os4.miuixRevision=48dfafa8241a10f418fe99941e752e83fc23ba95 :app:testDebugUnitTest :app:assembleDebug`. This does **not** sign or deliver a device-ready APK automatically.
4. On a test device, capture logcat during one Home → Preview Sandbox navigation. Filter for `GY_NAV2224`. Preserve the matching source SHA, APK SHA and the actual output privately; do not publish unrelated device logs or personal information.
5. Interpret `prepare` (live candidates, active source, capture result) alongside `transition` (anchor and opaque colors). If no `prepare` line appears, inspect route metadata and `usesExpansion` rather than claiming the source capture failed.
6. Discard the instrumented MIUIX checkout after the investigation. Do not merge this diagnostic helper into `dev` as a permanent dependency.

**Limitations:** This tool has not yet been run or compiled against a real MIUIX checkout. A desktop/JVM CI pass on this Python helper cannot establish Android navigation behavior. The exact-SHA source build and one device trace are required before a root-cause fix.
