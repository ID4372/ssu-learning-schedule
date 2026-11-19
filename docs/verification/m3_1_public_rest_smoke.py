"""Opt-in public contract probe. No credentials, cookies, raw rows, titles or links logged."""
import json
from urllib.error import HTTPError
from urllib.parse import urlencode, urlparse
from urllib.request import Request, build_opener, HTTPRedirectHandler


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


opener = build_opener(NoRedirect())
base = "https://ssumcp.duckdns.org/api/notices"


def probe(label, path, expected):
    request = Request(base + path, headers={"Accept": "application/json", "User-Agent": "ssu-learning-schedule-contract/0.1"})
    try:
        response = opener.open(request, timeout=30)
    except HTTPError as failure:
        response = failure
    with response:
        body = json.load(response)
        assert response.code == expected, (label, response.code)
        if expected != 200:
            assert body["data"] is None and isinstance(body["error"], dict)
            print(json.dumps({"probe": label, "http": response.code, "errorCode": body["error"].get("code")}))
            return body
        assert body["error"] is None and isinstance(body["data"], dict)
        data = body["data"]
        if "categories" in data:
            assert all(isinstance(x["slug"], str) and isinstance(x["label"], str) for x in data["categories"])
            summary = {"count": len(data["categories"])}
        else:
            assert isinstance(data["items"], list)
            assert isinstance(data["currentPage"], int) and isinstance(data["totalPages"], int)
            assert data["empty"] == (len(data["items"]) == 0)
            for item in data["items"]:
                assert all(isinstance(item[x], str) and item[x] for x in ("title", "link", "date", "department", "category"))
                assert urlparse(item["link"]).hostname == "scatch.ssu.ac.kr"
            summary = {"count": len(data["items"]), "page": data["currentPage"], "totalPages": data["totalPages"],
                       "empty": data["empty"], "explicitDeadlines": sum(x.get("deadlineAt") is not None for x in data["items"])}
        print(json.dumps({"probe": label, "http": response.code, **summary}))
        return body


if __name__ == "__main__":
    probe("categories", "/categories", 200)
    probe("page1", "?page=1", 200)
    probe("page2", "?page=2", 200)
    probe("category", "?" + urlencode({"page": 1, "category": "학사"}), 200)
    probe("invalid-page", "?page=0", 400)
    empty = probe("empty-search", "/search?" + urlencode({"keyword": "ssu-learning-schedule-m31-no-match-20261119", "page": 1}), 200)
    assert empty["data"]["empty"] is True
