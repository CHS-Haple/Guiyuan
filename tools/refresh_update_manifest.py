"""Refresh only the official stable update asset from published release data."""
import base64
import hashlib
import json
import os
import re
from pathlib import Path

from build_identity import build_key
from generate_update_manifest import MAX_BYTES, VERSION, earlier_notes, generate
from github_release_api import github_client

MANIFEST = "update.json"


def digest(path):
    with path.open("rb") as stream:
        return "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest()


def asset_by_name(assets, name, required=True):
    matches = [a for a in assets if a["name"] == name]
    if len(matches) > 1 or (required and not matches):
        raise ValueError(f"Missing or ambiguous asset: {name}")
    if not matches:
        return None
    a = matches[0]
    if (
        a.get("state") != "uploaded" or not isinstance(a.get("id"), int) or a["id"] <= 0
        or not isinstance(a.get("size"), int) or a["size"] <= 0
        or not re.fullmatch(r"sha256:[0-9a-f]{64}", a.get("digest") or "")
    ):
        raise ValueError(f"Unverifiable release asset: {name}")
    return {key: a[key] for key in ("id", "name", "size", "digest")}


def release_assets(api, repo, release_id):
    pages = api(f"repos/{repo}/releases/{release_id}/assets?per_page=100", paginate=True)
    return [item for page in pages for item in page]


def read_identity(api, repo):
    release = api(f"repos/{repo}/releases/latest")
    tag = release["tag_name"]
    if release["draft"] or release["prerelease"] or release.get("immutable") is not False:
        raise ValueError("Latest release is not a mutable public stable release")
    if not tag.startswith("v") or not VERSION.fullmatch(tag[1:]):
        raise ValueError("Unexpected latest stable tag")
    version = tag[1:]
    sha = api(f"repos/{repo}/commits/{tag}")["sha"]
    if not re.fullmatch(r"[0-9a-f]{40}", sha):
        raise ValueError("Unexpected stable tag commit")
    props = base64.b64decode(api(f"repos/{repo}/contents/gradle.properties?ref={sha}")["content"]).decode()

    def field(key):
        found = re.findall(rf"^combinedStatus\.{key}=(.*)$", props, re.M)
        if len(found) != 1:
            raise ValueError(f"Missing or ambiguous stable {key}")
        return found[0]

    build, code = field("buildId"), field("versionCode")
    if field("versionName") != version or not re.fullmatch(r"[1-9][0-9]*", code):
        raise ValueError("Stable tag and source APK identity disagree")
    build_key(build)
    release_id = release["id"]
    if not isinstance(release_id, int) or release_id <= 0:
        raise ValueError("Invalid stable release ID")
    assets = release_assets(api, repo, release_id)
    apk = asset_by_name(assets, f"Guiyuan-{version}-HyperOS-{build}-release.apk")
    previous = asset_by_name(assets, MANIFEST, required=False)
    pages = api(f"repos/{repo}/releases?per_page=100", paginate=True)
    notes = release.get("body")
    if not isinstance(notes, str) or not notes.strip():
        raise ValueError("Missing current release notes")
    recorded = [
        item for page in pages for item in page
        if item.get("id") == release_id and not item["draft"] and not item["prerelease"]
    ]
    if len(recorded) != 1 or recorded[0]["tag_name"] != tag or recorded[0].get("body") != notes:
        raise ValueError("Latest release changed during history retrieval")
    return {
        "tag": tag, "version": version, "build": build, "code": code, "sha": sha,
        "id": release_id, "notes": notes, "apk": apk, "previous": previous,
        "history": earlier_notes(pages, tag),
    }, pages


def rename(api, repo, asset_id, name):
    api(f"repos/{repo}/releases/assets/{asset_id}", method="PATCH", fields={"name": name})


def swap_manifest(api, repo, release_id, old, staged, backup):
    """Keep the previous asset as a backup until its verified replacement exists."""
    def current():
        return asset_by_name(release_assets(api, repo, release_id), MANIFEST, required=False)

    if current() != old:
        raise ValueError("Official manifest changed before replacement")
    expected = {**staged, "name": MANIFEST}
    try:
        if old is not None:
            rename(api, repo, old["id"], backup)
        rename(api, repo, staged["id"], MANIFEST)
    except ValueError:
        visible = current()
        if visible == expected:
            return expected  # The last rename succeeded despite a lost response.
        if visible is None and old is not None:
            assets = release_assets(api, repo, release_id)
            if asset_by_name(assets, backup, required=False) == {**old, "name": backup}:
                rename(api, repo, old["id"], MANIFEST)
                if current() != old:
                    raise ValueError("Manifest rollback could not be verified")
        raise
    if current() != expected:
        raise ValueError("New manifest identity is not confirmed; backup retained")
    return expected


def prepare(api, repo, directory):
    identity, _ = read_identity(api, repo)
    directory.mkdir(parents=True, exist_ok=True)
    (directory / "identity.json").write_text(json.dumps(identity), encoding="utf-8")
    return {
        "tag": identity["tag"], "version": identity["version"], "code": identity["code"],
        "apk": identity["apk"]["name"],
    }


def refresh(api, repo, directory, suffix, dry_run=False):
    # The trusted workflow has verified the downloaded APK signature before
    # invoking this step; bind the same file and metadata to the prepared digest.
    prepared = json.loads((directory / "identity.json").read_text(encoding="utf-8"))
    identity, pages = read_identity(api, repo)
    if prepared != identity:
        raise ValueError("Release changed during APK verification")
    apk = directory / identity["apk"]["name"]
    if apk.stat().st_size != identity["apk"]["size"] or digest(apk) != identity["apk"]["digest"]:
        raise ValueError("Published APK bytes differ from its asset record")
    payload, retained, total = generate(identity["version"], identity["build"], apk, identity["notes"], pages)
    name = f"update-candidate-{suffix}.json"
    backup = f"update-backup-{suffix}.json"
    expected_digest = "sha256:" + hashlib.sha256(payload).hexdigest()
    old = identity["previous"]
    print(f"Verified {identity['tag']} / {identity['build']}; {retained}/{total} previous release notes.")
    if old and old["size"] == len(payload) and old["digest"] == expected_digest:
        print("No update metadata change.")
        return
    if dry_run:
        print("Dry run: verified metadata; no release assets modified.")
        return
    if len(payload) > MAX_BYTES:
        raise ValueError("Update metadata exceeds safety limit")
    latest = api(f"repos/{repo}/releases/latest")
    if latest.get("id") != identity["id"] or latest.get("body") != identity["notes"]:
        raise ValueError("Latest release changed before staging")
    assets = release_assets(api, repo, identity["id"])
    if any(a["name"] in (name, backup) for a in assets):
        raise ValueError("Staging or backup asset already exists")
    api(f"repos/{repo}/releases/{identity['id']}/assets", upload=(name, payload))
    staged = asset_by_name(release_assets(api, repo, identity["id"]), name)
    if staged["size"] != len(payload) or staged["digest"] != expected_digest:
        raise ValueError("Staged update asset is not verified")
    if read_identity(api, repo)[0] != identity:
        raise ValueError("Release or history changed before replacement; official asset untouched")
    confirmed = swap_manifest(api, repo, identity["id"], old, staged, backup)
    if read_identity(api, repo)[0] != {**identity, "previous": confirmed}:
        raise ValueError("Release changed during replacement; backup retained")
    if old is not None:
        api(f"repos/{repo}/releases/assets/{old['id']}", method="DELETE")
    print("Verified and refreshed update.json; no APK or tag changed.")


def main():
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("phase", choices=("prepare", "refresh"))
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    repo = os.environ["GITHUB_REPOSITORY"]
    api = github_client(os.environ["GH_TOKEN"])
    if args.phase == "prepare":
        outputs = prepare(api, repo, args.directory)
        with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
            for key, value in outputs.items():
                print(f"{key}={value}", file=out)
        return
    suffix = f"{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}"
    if not re.fullmatch(r"[0-9]+-[0-9]+", suffix):
        raise ValueError("Invalid refresh run identity")
    refresh(api, repo, args.directory, suffix, dry_run=os.environ.get("DRY_RUN") == "true")


if __name__ == "__main__":
    main()
