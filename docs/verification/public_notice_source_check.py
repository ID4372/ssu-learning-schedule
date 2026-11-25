"""Opt-in, bounded public source comparison. Output contains aggregate results only."""
import argparse
from datetime import date
from html.parser import HTMLParser
import json
import re
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


def safe_official_url(value):
    try:
        parsed = urlsplit(value)
        return (parsed.scheme == "https" and parsed.hostname == "scatch.ssu.ac.kr"
                and parsed.port in (None, 443) and parsed.username is None
                and parsed.password is None and "\\" not in value
                and not any(character.isspace() or ord(character) < 32 or ord(character) == 127
                            for character in value))
    except (ValueError, TypeError):
        return False


class OfficialRedirects(HTTPRedirectHandler):
    max_redirections = 3

    def redirect_request(self, request, response, code, message, headers, new_url):
        if not safe_official_url(new_url):
            raise ValueError("Official source redirect rejected")
        return super().redirect_request(request, response, code, message, headers, new_url)


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, new_url):
        return None


def normalized(value):
    return " ".join(value.split())


class NoticeHeader(HTMLParser):
    """Read the displayed h1, category label, and calendar date, excluding body dates."""
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.stack = []
        self.titles, self.categories, self.dates = [], [], []

    def handle_starttag(self, tag, attributes):
        classes = dict(attributes).get("class", "").split()
        kind = "title" if tag == "h1" else None
        if tag == "span" and "label" in classes:
            kind = "category"
        if tag == "i" and "ion-ios-calendar" in classes:
            for frame in reversed(self.stack):
                if frame[0] == "div":
                    frame[1] = "date"
                    break
        if tag not in ("area", "base", "br", "col", "embed", "hr", "img", "input",
                       "link", "meta", "param", "source", "track", "wbr"):
            self.stack.append([tag, kind, []])

    def handle_data(self, data):
        for frame in self.stack:
            if frame[1]:
                frame[2].append(data)

    def handle_endtag(self, tag):
        index = next((i for i in range(len(self.stack) - 1, -1, -1)
                      if self.stack[i][0] == tag), None)
        if index is None:
            return
        frames, self.stack = self.stack[index:], self.stack[:index]
        for _, kind, parts in frames:
            text = normalized("".join(parts))
            if kind == "title":
                self.titles.append(text)
            elif kind == "category":
                self.categories.append(text)
            elif kind == "date":
                match = re.fullmatch(r"(\d{4})년\s*(\d{1,2})월\s*(\d{1,2})일", text)
                if match:
                    self.dates.append(date(*map(int, match.groups())).isoformat())


def matches_source(row, html):
    parser = NoticeHeader()
    parser.feed(html)
    return (parser.titles == [normalized(row["title"])]
            and parser.categories == [normalized(row["category"])]
            and parser.dates == [row["date"]])


def read_bounded(opener, url, maximum):
    request = Request(url, headers={"User-Agent": "ssu-learning-schedule-source-check/0.1"})
    with opener.open(request, timeout=30) as response:
        if response.status != 200:
            raise ValueError("Unexpected source status")
        payload = response.read(maximum + 1)
        if len(payload) > maximum:
            raise ValueError("Source exceeds verification budget")
        return payload


def run_live():
    # One fixed API request and at most two source requests; never crawl attachments or login.
    payload = read_bounded(build_opener(NoRedirects()),
                           "https://ssumcp.duckdns.org/api/notices?page=1", 1_000_000)
    body = json.loads(payload)
    rows = body["data"]["items"][:2]
    if body["error"] is not None or len(rows) != 2:
        raise ValueError("Two valid source samples are required")
    official = build_opener(OfficialRedirects())
    for index, row in enumerate(rows, 1):
        if not safe_official_url(row["link"]):
            raise ValueError("Unsafe source URL rejected before request")
        html = read_bounded(official, row["link"], 2_000_000).decode("utf-8")
        matched = matches_source(row, html)
        print(json.dumps({"sample": index, "title_category_date_match": matched}))
        if not matched:
            raise ValueError("Public source fields did not match")
    print(json.dumps({"samples": 2, "matched": 2, "scope": "public-html-only"}))


if __name__ == "__main__":
    arguments = argparse.ArgumentParser(description=__doc__)
    arguments.add_argument("--live", action="store_true", help="Allow the three public requests")
    if not arguments.parse_args().live:
        arguments.error("Live requests require --live; CI runs offline tests only")
    try:
        run_live()
    except Exception as failure:
        # Do not emit HTTP exception URLs, response bodies, headings, or cookies.
        print(json.dumps({"result": "FAIL", "error_type": type(failure).__name__}))
        raise SystemExit(1)
