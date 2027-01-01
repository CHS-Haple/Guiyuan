"""Replace a mutable current stable release after explicit owner authorization.

GitHub has no atomic release replacement API. Stage and verify both assets,
advance the existing tag without force, and publish the manifest last. Never
delete the old APK or metadata before the replacement is verified.
"""
import argparse
import os
import re
from pathlib import Path

from build_identity import build_key, require_build_advance
from generate_update_manifest import VERSION, generate
from github_release_api import github_client
from refresh_update_manifest import (
    asset_by_name, digest, read_identity, release_assets, swap_manifest,
)


def require_main(api, repo, sha):
    if not re.fullmatch(r"[0-9a-f]{40}", sha):
        raise ValueError("Invalid release source SHA")
    if api(f"repos/{repo}/branches/main")["commit"]["sha"] != sha:
        raise ValueError("main moved before replacement")


def tag_commit(api, repo, tag):
    ref = api(f"repos/{repo}/git/ref/tags/{tag}")["object"]
    if ref.get("type") != "commit" or not re.fullmatch(r"[0-9a-f]{40}", ref.get("sha", "")):
        raise ValueError("Replacement requires a direct stable tag")
    return ref["sha"]


def verify_staged(api, repo, release_id, name, path):
    asset = asset_by_name(release_assets(api, repo, release_id), name)
    if asset["size"] != path.stat().st_size or asset["digest"] != digest(path):
        raise ValueError("Staged release asset differs from verified file")
    return asset


def republish(api, repo, source, *, apk, manifest, notes, suffix):
    version, build, code, sha = (source[key] for key in ("version", "build", "code", "sha"))
    if not VERSION.fullmatch(version) or not re.fullmatch(r"[1-9][0-9]*", code):
        raise ValueError("Invalid replacement identity")
    build_key(build)
    if not re.fullmatch(r"[0-9]+-[0-9]+", suffix):
        raise ValueError("Invalid replacement run identity")
    require_main(api, repo, sha)
    old, pages = read_identity(api, repo)
    if old["version"] != version or int(code) <= int(old["code"]):
        raise ValueError("Replacement requires the same current version and strictly higher versionCode")
    require_build_advance(old["build"], build)
    if old["previous"] is None or tag_commit(api, repo, old["tag"]) != old["sha"]:
        raise ValueError("Previous release identity is not complete")
    if old["sha"] == sha:
        raise ValueError("Replacement source is already tagged")

    content = notes.read_text(encoding="utf-8")
    expected, _, _ = generate(version, build, apk, content, pages)
    if manifest.read_bytes() != expected:
        raise ValueError("Signed APK, notes and staged manifest do not agree")
    release_id, tag = old["id"], old["tag"]
    candidate = f"update-candidate-{suffix}.json"
    backup = f"update-backup-{suffix}.json"
    assets = release_assets(api, repo, release_id)
    if any(a["name"] in (apk.name, candidate, backup) for a in assets):
        raise ValueError("Replacement or staging asset already exists; inspect prior attempt")

    route = f"repos/{repo}/releases/{release_id}/assets"
    api(route, upload=(apk.name, apk.read_bytes()), upload_type="application/octet-stream")
    new_apk = verify_staged(api, repo, release_id, apk.name, apk)
    api(route, upload=(candidate, expected))
    new_manifest = verify_staged(api, repo, release_id, candidate, manifest)
    require_main(api, repo, sha)
    if read_identity(api, repo)[0] != old or tag_commit(api, repo, tag) != old["sha"]:
        raise ValueError("Previous release changed while staging; official manifest untouched")

    # Update the source reference only by fast-forward. If interrupted, the old
    # manifest still points at its retained APK. Do not force a tag rollback.
    api(f"repos/{repo}/git/refs/tags/{tag}", method="PATCH", fields={"sha": sha, "force": False})
    if tag_commit(api, repo, tag) != sha:
        raise ValueError("Replacement tag cannot be verified; old assets retained")
    api(f"repos/{repo}/releases/{release_id}", method="PATCH", fields={"body": content})
    require_main(api, repo, sha)
    intended = {**old, **source, "notes": content, "apk": new_apk}
    if read_identity(api, repo)[0] != intended:
        raise ValueError("Replacement identity changed; official manifest untouched")

    confirmed = swap_manifest(api, repo, release_id, old["previous"], new_manifest, backup)
    if read_identity(api, repo)[0] != {**intended, "previous": confirmed}:
        raise ValueError("Replacement cannot be verified; old assets retained")

    # The public update is committed only now. Remove the superseded assets
    # after readback, retaining the existing Release record and its URL.
    for asset in (old["previous"], old["apk"]):
        api(f"repos/{repo}/releases/assets/{asset['id']}", method="DELETE")
    if read_identity(api, repo)[0] != {**intended, "previous": confirmed}:
        raise ValueError("Replacement changed during final cleanup")
    print(f"Verified stable replacement: {tag} / {build} / {sha}")


def main(api=None):
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("version", "build", "code", "sha"):
        parser.add_argument(f"--{name}", required=True)
    for name in ("apk", "manifest", "notes"):
        parser.add_argument(f"--{name}", required=True, type=Path)
    args = parser.parse_args()
    if api is None:
        api = github_client(os.environ["GH_TOKEN"])
    republish(
        api, os.environ["GITHUB_REPOSITORY"],
        {key: getattr(args, key) for key in ("version", "build", "code", "sha")},
        apk=args.apk, manifest=args.manifest, notes=args.notes,
        suffix=f"{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}",
    )


if __name__ == "__main__":
    main()
