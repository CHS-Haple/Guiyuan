# MIUIX background effect source

The files in `app/src/main/kotlin/top/yukonga/miuix/kmp/effect/bg/` are a
source-pinned adaptation of MIUIX's experimental
[`miuix-effect` PR #321](https://github.com/compose-miuix-ui/miuix/pull/321)
at commit `73bdd49b4ea965dc7822e276b0a6ce29a5564f54`, licensed Apache-2.0.
Preserve the original
upstream packages, names and copyright/SPDX headers.

The seven `effect.bg` files retain the original source attribution. Local changes:
- Restart the existing color animation job on theme, device preset or effect
  state changes, retaining the current color stage and cancelling the old job.
- Retire the unused OS2 presets, identical duplicate shader and variant
  selection parameters. Keep the four active phone/pad and light/dark
  presets and the original OS3 shader body unchanged.

Guiyuan owns only `GyBgEffect` in `ui/screens/about`, shared by About and
Onboarding. About pauses both upstream animation jobs when the gradient is fully
transparent; Onboarding follows its existing lifecycle `resumed` gate.
The retained shader parameters, rendering and animation algorithms derive from
MIUIX. The original source is available at the pinned revision for comparison.
The visual effect does not imply HyperOS 2 or 3 runtime support.

On 2026-11-28, upstream PR #321 was **closed without merging**. No
`miuix-effect` module appears in upstream main's module inventory. The
pinned snapshot remains an experimental, app-compiled source integration,
not a published MIUIX contract. The closure provided no stated replacement
or reason in the upstream PR discussion; do not remove or alter these
classes solely to satisfy historical parameter-count Codacy findings.

If a maintained, published effect API becomes available, assess that
implementation and its compatibility independently. Only then replace
the source copy atomically, retain the app-owned `GyBgEffect` adapter,
and remove the vendored classes and this snapshot record. Validate
Android/Compose ABI, the current MIUIX interface, About collapse/restore,
Onboarding resume, theme changes and Backdrop capture. This remains an
isolated experimental migration outside the accepted dependency graph.
