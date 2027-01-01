import unittest

from content_audit import audit


class ContentAuditTest(unittest.TestCase):
    def test_release_focus_cards_have_required_content(self):
        report = audit()
        self.assertEqual("PASS", report["status"])
        self.assertEqual(2620, report["checked"])
        self.assertEqual({
            "total_cards": 11222,
            "memory_aids": 8272,
            "bilingual_examples": 8810,
        }, report["counts"])
        self.assertEqual([], report["errors"])


if __name__ == "__main__":
    unittest.main()
