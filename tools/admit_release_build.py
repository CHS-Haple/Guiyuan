"""Select an immutable unsigned APK from a successful, exact-main Build run."""
import base64
import os
import re
from pathlib import Path

from build_identity import build_key
from github_release_api import github_client


def trusted_run(run, repo, sha):
    return (
        run.get("path") == ".github/workflows/build.yml"
        and run.get("event") == "push"
        and run.get("head_branch") == "main"
        and run.get("head_sha") == sha
        and (run.get("head_repository") or {}).get("full_name") == repo
        and (run.get("repository") or {}).get("full_name") == repo
        and run.get("status") == "completed"
        and run.get("conclusion") == "success"
    )


def one_artifact(response, sha):
    artifacts = response["artifacts"]
    if response["total_count"] != len(artifacts):
        raise ValueError("Incomplete Build artifact listing")
    matches = [
        item for item in artifacts
        if item["name"] == f"unsigned-main-{sha}"
        and not item["expired"] and item["size_in_bytes"] > 0
    ]
    if len(matches) > 1:
        raise ValueError("Ambiguous unsigned main artifact")
    if not matches:
        return False
    if not re.fullmatch(r"sha256:[0-9a-f]{64}", matches[0].get("digest") or ""):
        raise ValueError("Unsigned main artifact lacks a verified digest")
    return True


def properties(api, repo, sha):
    text = base64.b64decode(api(f"repos/{repo}/contents/gradle.properties?ref={sha}")["content"]).decode()
    fields = {}
    for key in ("versionName", "buildId"):
        matches = re.findall(rf"^combinedStatus\.{key}=(.*)$", text, re.M)
        if len(matches) != 1:
            raise ValueError(f"Invalid release source {key}")
        fields[key] = matches[0]
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+([._-][A-Za-z0-9]+)*", fields["versionName"]):
        raise ValueError("Invalid release source versionName")
    build_key(fields["buildId"])
    return fields


def admit(api, repo, sha, source_run_id=None, requested_version=None):
    if not re.fullmatch(r"[0-9a-f]{40}", sha):
        raise ValueError("Invalid release source SHA")
    if api(f"repos/{repo}/branches/main")["commit"]["sha"] != sha:
        if source_run_id is not None:
            return None  # The automatic trigger was superseded.
        raise ValueError("Manual release source is no longer current main")
    fields = properties(api, repo, sha)
    if requested_version is not None and requested_version != fields["versionName"]:
        raise ValueError("Requested version does not match main source")

    if source_run_id is not None:
        if not re.fullmatch(r"[0-9]+", str(source_run_id)):
            raise ValueError("Invalid triggering Build run")
        runs = [api(f"repos/{repo}/actions/runs/{source_run_id}")]
        if not trusted_run(runs[0], repo, sha) or str(runs[0]["id"]) != str(source_run_id):
            raise ValueError("Triggering Build is not trusted")
    else:
        runs = api(
            f"repos/{repo}/actions/workflows/build.yml/runs"
            f"?branch=main&event=push&status=success&head_sha={sha}&per_page=100"
        )["workflow_runs"]
    runs = [run for run in runs if trusted_run(run, repo, sha)]
    if not runs:
        raise ValueError("No successful exact-main protected Build")
    for run in sorted(runs, key=lambda item: item["id"], reverse=True):
        run_id = run["id"]
        if not isinstance(run_id, int) or run_id <= 0:
            raise ValueError("Invalid Build run identity")
        # Re-read the exact run to confirm selection, rather than trusting a list summary.
        observed = api(f"repos/{repo}/actions/runs/{run_id}")
        if observed["id"] != run_id or not trusted_run(observed, repo, sha):
            raise ValueError("Build run changed during admission")
        if one_artifact(api(f"repos/{repo}/actions/runs/{run_id}/artifacts?per_page=100"), sha):
            if api(f"repos/{repo}/branches/main")["commit"]["sha"] != sha:
                raise ValueError("main moved during artifact admission")
            return {
                "ready": "true", "source_sha": sha, "source_run_id": str(run_id),
                "version_name": fields["versionName"], "build_id": fields["buildId"],
            }
    return None


def main():
    api = github_client(os.environ["GH_TOKEN"])
    automatic = os.environ["GITHUB_EVENT_NAME"] == "workflow_run"
    result = admit(
        api, os.environ["GITHUB_REPOSITORY"], os.environ["SOURCE_SHA"],
        source_run_id=os.environ["SOURCE_RUN_ID"] if automatic else None,
        requested_version=None if automatic else os.environ["REQUESTED_VERSION_NAME"],
    )
    if result is None:
        print("No eligible current unsigned main artifact; explicit release may build source.")
        return
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
        for key, value in result.items():
            print(f"{key}={value}", file=out)
    print(f"Admitted exact main Build run {result['source_run_id']} ({result['source_sha']})")


if __name__ == "__main__":
    main()
