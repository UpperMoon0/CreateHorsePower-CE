"""Keep release-facing machine documentation valid, readable UTF-8."""
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[1]


class MachineDocumentationTests(unittest.TestCase):
    def test_machine_guide_and_release_notes_match_version_and_glyphs(self):
        properties = (ROOT / "gradle.properties").read_text(encoding="utf-8")
        version = re.search(r"^mod_version\s*=\s*(\S+)\s*$", properties, re.M).group(1)
        guide = (ROOT / "docs/MACHINES.md").read_text(encoding="utf-8")
        notes = (ROOT / "changelog/1.3.1.md").read_text(encoding="utf-8")
        self.assertEqual(guide.splitlines()[0], f"# Horse Crank and Horse Gin \u00b7 {version}")
        self.assertIn("3 \u00d7 3", guide)
        self.assertIn("0.01\u20138", guide)
        self.assertIn("\u22124 through 4", guide)
        self.assertIn("worker SU \u00d7 path modifier", guide)
        self.assertIn("3\u00d73 structural base", notes)
        for text in (guide, notes):
            # These English documents have no legitimate occurrences of the
            # known Windows-1252/UTF-8 transcoding artefacts.
            for marker in ("\u00c3", "\u00c2", "\u00e2\u20ac", "\ufffd"):
                self.assertNotIn(marker, text)


if __name__ == "__main__":
    unittest.main()
