"""Guard release-facing descriptions and copy-pasteable documentation examples."""
import json
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[1]


class DocumentationExamplesTests(unittest.TestCase):
    def test_json_examples_parse(self):
        for name in ("docs/PACKMAKERS.md", "docs/MACHINES.md"):
            text = (ROOT / name).read_text(encoding="utf-8")
            for example in re.findall(r"```json\n(.*?)\n```", text, re.S):
                if example.lstrip().startswith('"'):
                    example = "{" + example + "}"
                with self.subTest(doc=name, example=example[:60]):
                    json.loads(example)

    def test_overview_descriptions_are_evergreen(self):
        for name in ("README.md", "CURSEFORGE.md"):
            text = (ROOT / name).read_text(encoding="utf-8")
            with self.subTest(doc=name):
                self.assertNotRegex(text, r"(?i)\b(?:new in|in|since|upgrading from)\s+v?\d+\.\d+\.\d+")
                for term in ("Horse Crank", "Horse Gin", "Work Harness", "Draft Yoke",
                             "Jade", "Ponder", "DragN", "Create Tiers"):
                    self.assertIn(term, text)

    def test_local_documentation_links_exist(self):
        for name in ("README.md", "docs/COMPATIBILITY.md", "docs/PACKMAKERS.md",
                     "docs/create-bionics.md", "docs/icy-better-horses.md",
                     "docs/icy-coverage-matrix.md"):
            p = ROOT / name
            for link in re.findall(r"\]\(([^)]+)\)", p.read_text(encoding="utf-8")):
                if link.startswith(("https://", "http://", "#")):
                    continue
                target = link.split("#", 1)[0]
                if target:
                    with self.subTest(doc=name, target=target):
                        self.assertTrue((p.parent / target).exists())

    def test_scripting_examples_no_corrupted_numeric_literals(self):
        text = (ROOT / "docs/PACKMAKERS.md").read_text(encoding="utf-8")
        for script in re.findall(r"```javascript\n(.*?)\n```", text, re.S):
            with self.subTest(example=script[:60]):
                self.assertNotIn("older versions", script)


if __name__ == "__main__":
    unittest.main()
