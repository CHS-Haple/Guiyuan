"""Refresh only the official stable update asset from published release data."""
import base64
import hashlib
import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

from generate_update_manifest import BUILD, VERSION, earlier_notes, generate

CERT = "7a64fc85325afe79439afb63369d832d7ddc20fd5b3935b4c28d7bcb85e92fc7"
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
    if field("versionName") != version or not BUILD.fullmatch(build) or not re.fullmatch(r"[1-9][0-9]*", code):
        raise ValueError("Stable tag and source APK identity disagree")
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
    except (subprocess.CalledProcessError, ValueError):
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


def refresh(api, gh, repo, directory, suffix, verify_apk, dry_run=False):
    identity, pages = read_identity(api, repo)
    apk = directory / identity["apk"]["name"]
    gh("release", "download", identity["tag"], "--repo", repo, "--pattern", apk.name, "--dir", str(directory))
    if apk.stat().st_size != identity["apk"]["size"] or digest(apk) != identity["apk"]["digest"]:
        raise ValueError("Published APK bytes differ from its asset record")
    verify_apk(apk, identity["version"], identity["code"])
    payload, retained, total = generate(identity["version"], identity["build"], apk, identity["notes"], pages)
    stage = directory / f"update-candidate-{suffix}.json"
    backup = f"update-backup-{suffix}.json"
    stage.write_bytes(payload)
    old = identity["previous"]
    print(f"Verified {identity['tag']} / {identity['build']}; {retained}/{total} previous release notes.")
    if old and old["size"] == stage.stat().st_size and old["digest"] == digest(stage):
        print("No update metadata change.")
        return
    if dry_run:
        print("Dry run: verified metadata; no release assets modified.")
        return
    latest = api(f"repos/{repo}/releases/latest")
    if latest.get("id") != identity["id"] or latest.get("body") != identity["notes"]:
        raise ValueError("Latest release changed before staging")
    assets = release_assets(api, repo, identity["id"])
    if any(a["name"] in (stage.name, backup) for a in assets):
        raise ValueError("Staging or backup asset already exists")
    gh("release", "upload", identity["tag"], str(stage), "--repo", repo)
    staged = asset_by_name(release_assets(api, repo, identity["id"]), stage.name)
    if staged["size"] != stage.stat().st_size or staged["digest"] != digest(stage):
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
    def gh(*args):
        return subprocess.check_output(["gh", *args], text=True)

    def api(path, *, paginate=False, method=None, fields=None):
        args = ["api", path]
        if paginate:
            args += ["--paginate", "--slurp"]
        if method:
            args += ["--method", method]
        for key, value in (fields or {}).items():
            args += ["-f", f"{key}={value}"]
        result = gh(*args)
        return json.loads(result) if result.strip() else None

    def verify_apk(path, version, code):
        env = dict(os.environ, SIGNED_APK_PATH=str(path), EXPECTED_VERSION_NAME=version,
                   EXPECTED_VERSION_CODE=code, HAPLE_CERT_SHA256=CERT)
        subprocess.run(["bash", "tools/verify_signed_apk.sh"], env=env, check=True)

    suffix = f"{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}"
    if not re.fullmatch(r"[0-9]+-[0-9]+", suffix):
        raise ValueError("Invalid refresh run identity")
    with tempfile.TemporaryDirectory() as directory:
        refresh(api, gh, os.environ["GITHUB_REPOSITORY"], Path(directory), suffix, verify_apk,
                dry_run=os.environ.get("DRY_RUN") == "true")


if __name__ == "__main__":
    main()
