import unittest
from urllib.request import Request
from public_notice_source_check import OfficialRedirects, matches_source, safe_official_url


class PublicNoticeSourceCheckTest(unittest.TestCase):
    row = {"title": "Synthetic & notice", "category": "학사", "date": "2026-11-24"}
    html = ('<span class="label small">학사</span><h1>Synthetic &amp; notice</h1>'
            '<div><i class="ion ion-ios-calendar"></i> 2026년 11월 24일</div>'
            '<p>Body deadline 2026년 12월 31일</p>')

    def test_matches_display_header_without_using_body_deadline(self):
        self.assertTrue(matches_source(self.row, self.html))

    def test_wrong_title_category_or_publication_date_fails(self):
        for field, value in (("title", "Other"), ("category", "Other"), ("date", "2026-12-31")):
            with self.subTest(field=field):
                self.assertFalse(matches_source(dict(self.row, **{field: value}), self.html))

    def test_missing_or_ambiguous_header_fails(self):
        self.assertFalse(matches_source(self.row, '<p>Synthetic &amp; notice 학사 2026년 11월 24일</p>'))
        self.assertFalse(matches_source(self.row, self.html + '<h1>Other</h1>'))

    def test_only_exact_https_official_origin_is_allowed(self):
        self.assertTrue(safe_official_url("https://scatch.ssu.ac.kr/공지사항/?slug=synthetic"))
        for url in ("http://scatch.ssu.ac.kr/", "https://scatch.ssu.ac.kr.evil.test/",
                    "https://synthetic@scatch.ssu.ac.kr/", "https://scatch.ssu.ac.kr:444/",
                    "https://scatch.ssu.ac.kr:bad/", "https://scatch.ssu.ac.kr/\n", "/relative"):
            with self.subTest(url=url):
                self.assertFalse(safe_official_url(url))

    def test_external_or_downgraded_redirect_is_rejected_before_following(self):
        handler = OfficialRedirects()
        request = Request("https://scatch.ssu.ac.kr/공지사항/")
        for target in ("https://example.test/", "http://scatch.ssu.ac.kr/"):
            with self.subTest(target=target), self.assertRaises(ValueError):
                handler.redirect_request(request, None, 302, "Found", {}, target)


if __name__ == "__main__":
    unittest.main()
