import json
import unittest
from unittest.mock import patch

from github_release_api import GitHubError, github_client


class GitHubReleaseAPITest(unittest.TestCase):
    @patch("github_release_api.HTTPSConnection")
    def test_fixed_api_origin_does_not_follow_redirect(self, connection):
        client = connection.return_value
        client.getresponse.return_value.status = 302
        with self.assertRaises(GitHubError):
            github_client("fixture")("repos/owner/repo/releases/latest")
        connection.assert_called_once_with("api.github.com", timeout=30)
        client.request.assert_called_once()
        client.close.assert_called_once()

    @patch("github_release_api.HTTPSConnection")
    def test_upload_uses_fixed_upload_host_and_encoded_name(self, connection):
        client = connection.return_value
        client.getresponse.return_value.status = 201
        client.getresponse.return_value.read.return_value = json.dumps({"id": 1}).encode()
        result = github_client("fixture")("repos/owner/repo/releases/1/assets", upload=("update test.json", b"{}"))
        self.assertEqual(result, {"id": 1})
        connection.assert_called_once_with("uploads.github.com", timeout=30)
        args = client.request.call_args.args
        self.assertEqual(args[:2], ("POST", "/repos/owner/repo/releases/1/assets?name=update+test.json"))

    @patch("github_release_api.HTTPSConnection")
    def test_binary_apk_upload_keeps_fixed_host_and_content_type(self, connection):
        client = connection.return_value
        client.getresponse.return_value.status = 201
        client.getresponse.return_value.read.return_value = b'{"id":2}'
        github_client("fixture")(
            "repos/owner/repo/releases/1/assets",
            upload=("build.apk", b"apk fixture"),
            upload_type="application/octet-stream",
        )
        connection.assert_called_once_with("uploads.github.com", timeout=30)
        self.assertEqual(client.request.call_args.kwargs["headers"]["Content-Type"], "application/octet-stream")
        self.assertEqual(client.request.call_args.kwargs["body"], b"apk fixture")

    @patch("github_release_api.HTTPSConnection")
    def test_pagination_stops_after_complete_short_page(self, connection):
        response = connection.return_value.getresponse.return_value
        response.status = 200
        response.read.side_effect = [json.dumps([{}] * 100).encode(), b"[{}]"]
        pages = github_client("fixture")("repos/owner/repo/releases?per_page=100", paginate=True)
        self.assertEqual([len(p) for p in pages], [100, 1])

    @patch("github_release_api.HTTPSConnection")
    def test_rejects_untrusted_path_before_network(self, connection):
        with self.assertRaises(GitHubError):
            github_client("fixture")("https://example.invalid")
        connection.assert_not_called()


if __name__ == "__main__":
    unittest.main()
