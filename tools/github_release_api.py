"""Bounded GitHub release API I/O; never follow redirects or execute response data."""
import json
from http.client import HTTPSConnection, HTTPException
from urllib.parse import urlencode

MAX_RESPONSE_BYTES = 16 * 1024 * 1024


class GitHubError(ValueError):
    """Sanitized HTTP/transport failure."""


def github_client(token):
    headers = {
        "Accept": "application/vnd.github+json",
        "Authorization": "Bearer " + token,
        "User-Agent": "Guiyuan-release-workflow",
    }

    def request(host, path, method="GET", body=None, content_type="application/json"):
        if host not in ("api.github.com", "uploads.github.com") or not path.startswith("/repos/"):
            raise GitHubError("Unexpected GitHub origin or route")
        connection = HTTPSConnection(host, timeout=30)
        try:
            connection.request(method, path, body=body, headers={**headers, "Content-Type": content_type})
            response = connection.getresponse()
            if response.status not in (200, 201, 204):
                raise GitHubError(f"GitHub API HTTP {response.status}")
            data = response.read(MAX_RESPONSE_BYTES + 1)
            if len(data) > MAX_RESPONSE_BYTES:
                raise GitHubError("GitHub response exceeds safety limit")
            return json.loads(data) if data else None
        except (OSError, HTTPException, ValueError) as e:
            if isinstance(e, GitHubError):
                raise
            raise GitHubError("GitHub API request or response failed") from None
        finally:
            connection.close()

    def api(path, *, paginate=False, method=None, fields=None, upload=None, upload_type="application/json"):
        path = "/" + path
        if upload is not None:
            name, payload = upload
            return request(
                "uploads.github.com", path + "?" + urlencode({"name": name}),
                "POST", payload, upload_type,
            )
        if not paginate:
            return request(
                "api.github.com", path, method or "GET",
                json.dumps(fields).encode() if fields is not None else None,
            )
        if method or fields:
            raise GitHubError("Pagination is read-only")
        pages = []
        for page in range(1, 101):
            batch = request("api.github.com", path + ("&" if "?" in path else "?") + f"page={page}")
            if not isinstance(batch, list):
                raise GitHubError("Unexpected paginated GitHub response")
            pages.append(batch)
            if len(batch) < 100:
                return pages
        raise GitHubError("GitHub pagination exceeds safety limit")

    return api
