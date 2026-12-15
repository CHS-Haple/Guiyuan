#!/usr/bin/env python3
"""One-shot MIUIX navigation diagnostic for Guiyuan #2224.

Run against a disposable checkout of the exact pinned MIUIX revision.
This edits only that checkout, never Guiyuan's published dependency.
"""
from pathlib import Path
import argparse
import subprocess

parser = argparse.ArgumentParser()
parser.add_argument("miuix_source", type=Path)
args = parser.parse_args()
root = args.miuix_source.resolve()
expected = "48dfafa8241a10f418fe99941e752e83fc23ba95"
actual = subprocess.run(
    ["git", "-C", str(root), "rev-parse", "HEAD"],
    check=True, capture_output=True, text=True,
).stdout.strip()
if actual != expected:
    raise SystemExit(f"MIUIX revision mismatch: expected {expected}, got {actual}")
if subprocess.run(
    ["git", "-C", str(root), "status", "--porcelain"],
    check=True, capture_output=True, text=True,
).stdout.strip():
    raise SystemExit("MIUIX source checkout must be clean before instrumentation")
base = root / "miuix-nav/src/commonMain/kotlin/top/yukonga/miuix/kmp/nav/transition/internal"

def replace_once(path, before, after):
    source = path.read_text(encoding="utf-8")
    if source.count(before) != 1:
        raise SystemExit(f"Expected exactly one matching source block: {path}")
    path.write_text(source.replace(before, after), encoding="utf-8")
    print(f"Instrumented {path.relative_to(root)}")

state = base / "NavExpansionState.kt"
old = """                val binding = activated?.takeIf {
                    it.origin in previousKeys && it.destination == destination && it.source.hasLivePlacement
                } ?: bindings.singleOrNull { it.origin == origin && it.destination == destination && it.source.hasLivePlacement }
                if (binding != null) {
                    binding.captureAnchor()?.let {
                        anchorState(destination).value = it
                    }
                }"""
new = """                val live = bindings.filter {
                    it.origin == origin && it.destination == destination && it.source.hasLivePlacement
                }
                val active = activated?.takeIf {
                    it.origin in previousKeys && it.destination == destination && it.source.hasLivePlacement
                }
                val binding = active ?: live.singleOrNull()
                val captured = binding?.captureAnchor()
                println("GY_NAV2224 prepare destination=$destination origin=$origin " +
                    "usesExpansion=true totalBindings=${bindings.size} liveCandidates=${live.size} " +
                    "activeValid=${active != null} selected=${binding != null} captured=${captured != null}")
                if (captured != null) {
                    anchorState(destination).value = captured
                }"""
preset = base / "NavExpansionPreset.kt"
old2 = """        val source = anchor?.value ?: return@derivedStateOf NavTransitions.MiuixDefault
        if (navExpansionContainerColor(containerColor(), source.containerColor).isSpecified) delegate else NavTransitions.MiuixDefault"""
new2 = """        val source = anchor?.value
        val hostColor = containerColor()
        val resolved = source?.let { navExpansionContainerColor(hostColor, it.containerColor) }
        val expanded = source != null && resolved != null && resolved.isSpecified
        println("GY_NAV2224 transition anchor=${source != null} " +
            "hostOpaque=${hostColor.isSpecified && hostColor.alpha == 1f} " +
            "sourceOpaque=${source?.containerColor?.let { it.isSpecified && it.alpha == 1f }} " +
            "resolvedOpaque=${resolved?.isSpecified == true} expansion=$expanded")
        if (expanded) delegate else NavTransitions.MiuixDefault"""
# Verify both anchors before writing either file.
for path, old_block in ((state, old), (preset, old2)):
    if path.read_text(encoding="utf-8").count(old_block) != 1:
        raise SystemExit(f"Source mismatch; no changes made: {path}")
replace_once(state, old, new)
replace_once(preset, old2, new2)
print("Diagnostic only. Revert disposable MIUIX checkout after collecting a single navigation trace.")
