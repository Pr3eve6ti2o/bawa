#!/usr/bin/env python3
"""Tests for tools/check-links.py fenced-block / HTML-comment handling (1E-F30).

Runnable with plain `python3 test/test_check_links.py` — no pytest, no
TTY, no network. Fixtures are temp files; check_file resolves relative
targets against the fixture's own directory.
"""
import importlib.util
import os
import sys
import tempfile
import unittest

# tools/check-links.py has a hyphen, so it is not importable by name;
# load it by file path.
_spec = importlib.util.spec_from_file_location(
    "check_links",
    os.path.join(os.path.dirname(__file__), "..", "tools", "check-links.py"),
)
_module = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_module)
anchors_of = _module.anchors_of
check_file = _module.check_file


class CheckLinksFenceCommentTests(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)

    def write(self, name, text):
        path = os.path.join(self.dir.name, name)
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(text)
        return path

    def test_fenced_definition_is_not_collected(self):
        # A [ref]: target inside a fenced example is not a definition:
        # the live reference link's target is never checked through it,
        # so the fenced example's nonexistent target is not reported.
        path = self.write(
            "fenced.md",
            "# Doc\n\n```md\n[ref]: missing-target.md\n```\n\n[link text][ref]\n",
        )
        self.assertEqual(check_file(path, {}, {}), [])

    def test_commented_definition_is_not_collected(self):
        # Same for a definition inside a multi-line HTML comment.
        path = self.write(
            "commented.md",
            "# Doc\n\n<!--\n[ref]: missing-target.md\n-->\n\n[link text][ref]\n",
        )
        self.assertEqual(check_file(path, {}, {}), [])

    def test_live_definition_is_still_checked(self):
        # Control: a live definition pointing at a missing file fails.
        path = self.write(
            "live.md",
            "# Doc\n\n[ref]: missing-target.md\n\n[link text][ref]\n",
        )
        failures = check_file(path, {}, {})
        self.assertEqual(len(failures), 1)
        self.assertEqual(failures[0][1], "missing-target.md")
        self.assertEqual(failures[0][2], "target not found")

    def test_definition_with_trailing_comment_is_live(self):
        # A definition on a line with a trailing comment is live — only
        # the comment span is blanked, not the line.
        path = self.write(
            "trailing.md",
            "# Doc\n\n[ref]: missing-target.md <!-- see the guide -->\n\n[link text][ref]\n",
        )
        self.assertEqual(len(check_file(path, {}, {})), 1)

    def test_link_inside_comment_is_not_checked(self):
        path = self.write(
            "comment-link.md",
            "# Doc\n\n<!-- [text](missing-target.md) -->\n",
        )
        self.assertEqual(check_file(path, {}, {}), [])

    def test_live_link_beside_a_comment_is_checked(self):
        # Only the comment span is blanked: the live link on the same
        # line is still checked, the commented one is not.
        path = self.write(
            "beside.md",
            "# Doc\n\n[text](missing-a.md) <!-- [other](missing-b.md) -->\n",
        )
        failures = check_file(path, {}, {})
        self.assertEqual([f[1] for f in failures], ["missing-a.md"])

    def test_link_inside_fence_is_not_checked(self):
        # Control: the link loop already skipped fences before 1E-F30.
        path = self.write(
            "fence-link.md",
            "# Doc\n\n```md\n[text](missing-target.md)\n```\n",
        )
        self.assertEqual(check_file(path, {}, {}), [])

    def test_commented_anchor_is_not_collected(self):
        path = self.write(
            "anchor.md",
            "# Doc\n\n<!-- <a id=\"hidden\"></a> -->\n\n<a id=\"shown\"></a>\n",
        )
        anchors = anchors_of(path)
        self.assertNotIn("hidden", anchors)
        self.assertIn("shown", anchors)

    def test_commented_heading_is_not_collected(self):
        path = self.write(
            "heading.md",
            "# Doc\n\n<!--\n## Hidden heading\n-->\n\n## Shown heading\n",
        )
        anchors = anchors_of(path)
        self.assertNotIn("hidden-heading", anchors)
        self.assertIn("shown-heading", anchors)


if __name__ == "__main__":
    unittest.main()
