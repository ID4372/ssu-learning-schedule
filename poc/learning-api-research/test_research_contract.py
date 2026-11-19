"""Offline synthetic research checks, not the Kotlin parser or a server test.

Run: python -B -m unittest discover -s poc/learning-api-research -v
Only anonymous in-memory dictionaries are used. No dependencies or network.
"""
from collections import Counter
from datetime import datetime, timezone
import unittest


def aggregate(subjects):
    """Keep unknown types, permission failures and raw deadline fields separate."""
    items = [item for subject in subjects for item in subject["todoList"]]
    deadlines = ("due_date", "due_at", "submission_deadline", "lock_at", "late_at")
    return {
        "types": Counter(item.get("component_type") or "<missing>" for item in items),
        "permission_failed": sum(s.get("permissionFailed", False) for s in subjects),
        "items": len(items),
        "present": {key: sum(bool(i.get(key)) for i in items) for key in deadlines},
    }


def parse_instant(value):
    if not value:
        return None
    try:
        result = datetime.fromisoformat(value.replace("Z", "+00:00"))
        return result if result.tzinfo is not None else None
    except ValueError:
        return None


def commons_candidate(item, now, module_unlock=None):
    """Specification example of 1.6.13 gates; intentionally not a parser port.

    Flattened synthetic content_data. Exact Kotlin Instant parsing, serialization,
    HTTP errors, DTO defaults and the activities gate are NOT tested here.
    """
    def unlocked(value):
        parsed = parse_instant(value)
        return parsed is None or now >= parsed

    end = item.get("late_at") or item.get("due_at")
    parsed_end = parse_instant(end)
    return (
        item.get("item_content_type") == "commons"
        and item.get("duration") is not None
        and item.get("use_attendance") is not False
        and item.get("completed") is not True
        and parsed_end is not None and parsed_end > now
        and unlocked(module_unlock) and unlocked(item.get("unlock_at"))
    )


class ResearchContractTest(unittest.TestCase):
    def setUp(self):
        self.now = datetime(2026, 11, 19, tzinfo=timezone.utc)
        self.video = {"item_content_type": "commons", "duration": 60,
                      "due_at": "2026-11-20T00:00:00Z"}

    def test_type_counts_keep_quiz_unknown_and_missing(self):
        items = [{"component_type": t} for t in
                 ("commons", "assignment", "quiz", "movie", "", None)] + [{}]
        result = aggregate([{"todoList": items}])
        self.assertEqual(result["types"], Counter({"commons": 1, "assignment": 1,
                         "quiz": 1, "movie": 1, "<missing>": 3}))

    def test_multiple_items_and_duplicate_ids_are_not_silently_removed(self):
        item = {"component_type": "commons", "component_id": 1, "moduleItemId": 0}
        result = aggregate([{"todoList": [item, dict(item)]}, {"todoList": [item]}])
        self.assertEqual(result["items"], 3)

    def test_missing_and_sentinel_ids_do_not_remove_items(self):
        result = aggregate([{"todoList": [{}, {"assignment_id": -1},
                                         {"component_id": 0}, {"moduleItemId": None}]}])
        self.assertEqual(result["items"], 4)

    def test_permission_failure_is_separate_from_empty(self):
        empty = aggregate([{"todoList": []}])
        failed = aggregate([{"todoList": [], "permissionFailed": True}])
        self.assertEqual(empty["items"], failed["items"])
        self.assertNotEqual(empty["permission_failed"], failed["permission_failed"])

    def test_deadline_presence_is_independent(self):
        item = {"due_date": "2026-11-20T00:00:00Z", "due_at": "",
                "submission_deadline": "2026-11-21T00:00:00Z", "lock_at": None,
                "late_at": "2026-11-21T00:00:00Z"}
        before = dict(item)
        self.assertEqual(aggregate([{"todoList": [item]}])["present"],
                         {"due_date": 1, "due_at": 0, "submission_deadline": 1,
                          "lock_at": 0, "late_at": 1})
        self.assertEqual(item, before)

    def test_video_with_expected_fields_is_candidate(self):
        self.assertTrue(commons_candidate(self.video, self.now))

    def test_unknown_type_is_not_automatically_video(self):
        self.assertFalse(commons_candidate(dict(self.video, item_content_type="movie"), self.now))

    def test_missing_duration_attendance_disabled_and_completed(self):
        for delta in ({"duration": None}, {"use_attendance": False}, {"completed": True}):
            with self.subTest(delta=delta):
                self.assertFalse(commons_candidate(dict(self.video, **delta), self.now))

    def test_no_deadline_invalid_and_boundary_end_are_excluded(self):
        for due in (None, "", "invalid", "2026-11-19T00:00:00Z", "2026-11-18T00:00:00Z"):
            with self.subTest(due=due):
                self.assertFalse(commons_candidate(dict(self.video, due_at=due), self.now))

    def test_late_end_can_keep_normal_due_in_past(self):
        item = dict(self.video, due_at="2026-11-18T00:00:00Z",
                    late_at="2026-11-21T00:00:00Z")
        self.assertTrue(commons_candidate(item, self.now))
        self.assertEqual(item["due_at"], "2026-11-18T00:00:00Z")

    def test_nonempty_invalid_late_does_not_fall_back_to_due(self):
        self.assertFalse(commons_candidate(dict(self.video, late_at="invalid"), self.now))

    def test_module_and_item_unlock_gates(self):
        future = "2026-11-20T00:00:00Z"
        self.assertFalse(commons_candidate(self.video, self.now, future))
        self.assertFalse(commons_candidate(dict(self.video, unlock_at=future), self.now))
        self.assertTrue(commons_candidate(dict(self.video, unlock_at="invalid"), self.now))


if __name__ == "__main__":
    unittest.main()
