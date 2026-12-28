"""Build the small public update asset from a signed release APK and official notes."""

import argparse
import datetime
import hashlib
import json
import pathlib
import re

MAX_BYTES = 512 * 1024
VERSION = re.compile(r"[0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5}")
BUILD = re.compile(r"([0-9]{8})-([0-9]{1,8})")


def version_key(tag):
    version = tag.removeprefix("v")
    if not VERSION.fullmatch(version):
        return None
    return tuple(map(int, version.split(".")))


def earlier_notes(pages, tag):
    latest = version_key(tag)
    versions = set()
    earlier = []
    for page in pages:
        if not isinstance(page, list):
            raise ValueError("Invalid release history page")
        for entry in page:
            if entry["draft"] or entry["prerelease"]:
                continue
            old_tag = entry["tag_name"]
            old_version = version_key(old_tag)
            if old_version is None:
                continue
            if old_version in versions:
                raise ValueError("Ambiguous stable release version")
            versions.add(old_version)
            if old_version > latest or (old_version == latest and old_tag != tag):
                raise ValueError("Manifest cannot replace a newer or ambiguous release")
            if old_version == latest:
                continue
            body = entry.get("body")
            if body is not None and not isinstance(body, str):
                raise ValueError("Invalid release notes")
            earlier.append((old_version, {"tag": old_tag, "notes": body or ""}))
    return [entry for _, entry in sorted(earlier, reverse=True)]


def encode(document):
    return (json.dumps(document, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")


def generate(version, build, apk, notes, pages):
    if not VERSION.fullmatch(version) or int(version.split(".")[0]) < 1:
        raise ValueError("Invalid stable version")
    match = BUILD.fullmatch(build)
    if match is None:
        raise ValueError("Invalid Build")
    datetime.datetime.strptime(match[1], "%Y%m%d")
    if str(int(match[2])) != match[2]:
        raise ValueError("Noncanonical Build")
    tag = f"v{version}"
    if apk.name != f"Guiyuan-{version}-HyperOS-{build}-release.apk":
        raise ValueError("APK name does not match release identity")
    size = apk.stat().st_size
    if size <= 0 or not notes.strip():
        raise ValueError("Missing APK or release notes")
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    history = earlier_notes(pages, tag)
    doc = {
        "schema": 1,
        "tag": tag,
        "build": build,
        "notes": notes,
        "apk": {"name": apk.name, "size": size, "sha256": digest},
        "history": [],
    }
    if len(encode(doc)) > MAX_BYTES:
        raise ValueError("Latest release exceeds manifest size limit")
    # Keep a contiguous recent range; the app checks both ends before combining notes.
    for entry in history:
        doc["history"].append(entry)
        if len(encode(doc)) > MAX_BYTES:
            doc["history"].pop()
            break
    return encode(doc), len(doc["history"]), len(history)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("version", "build"):
        parser.add_argument(f"--{name}", required=True)
    for name in ("apk", "notes", "history", "output"):
        parser.add_argument(f"--{name}", type=pathlib.Path, required=True)
    args = parser.parse_args()
    result, retained, total = generate(
        args.version,
        args.build,
        args.apk,
        args.notes.read_text(encoding="utf-8"),
        json.loads(args.history.read_text(encoding="utf-8")),
    )
    args.output.write_bytes(result)
    print(f"Update manifest: {len(result)} bytes, {retained}/{total} previous stable releases.")


if __name__ == "__main__":
    main()
