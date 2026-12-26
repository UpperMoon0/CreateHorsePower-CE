"""Regression: real Linux restart probes must not require gradlew's +x bit."""
import os
from pathlib import Path
import tempfile
import unittest

from scripts import run_restart_probe as icy
from scripts import run_bionics_restart_probe as bionics


class RestartLauncherTests(unittest.TestCase):
    @unittest.skipUnless(os.name == "posix", "Requires native POSIX exec permission semantics")
    def test_both_restart_probes_use_bash_for_nonexecutable_gradlew(self):
        with tempfile.TemporaryDirectory(prefix="chp-restart-launch-") as tmp:
            root = Path(tmp)
            wrapper = root / "gradlew"
            wrapper.write_text("#!/bin/sh\nprintf 'CHP_WRAPPER_OK\\n'\n", encoding="utf-8")
            wrapper.chmod(0o600)  # Deliberately lacks executable permission.
            self.assertFalse(os.access(wrapper, os.X_OK))
            for label, runner in (("icy", icy), ("bionics", bionics)):
                with self.subTest(runner=label):
                    command = runner.gradle_launcher(root)
                    self.assertEqual(command, ["bash", str(wrapper)])
                    output = root / f"{label}.log"
                    runner.run(command, root, output, 10)
                    self.assertIn("CHP_WRAPPER_OK", output.read_text(encoding="utf-8"))

    @unittest.skipUnless(os.name == "nt", "Requires native cmd.exe quoting")
    def test_windows_wrapper_and_evidence_paths_with_spaces(self):
        with tempfile.TemporaryDirectory(prefix="chp restart test ") as tmp:
            root = Path(tmp)
            (root / "gradlew.bat").write_text("@echo %~1\n", encoding="utf-8")
            arg = f"-PchpRestartDirectory={root / 'world with spaces'}"
            for runner in (icy, bionics):
                with self.subTest(runner=runner.__name__):
                    output = root / "result.log"
                    runner.run([*runner.gradle_launcher(root), arg], root, output, 10)
                    self.assertEqual(output.read_text().strip(), arg)

    def test_restart_evidence_decodes_java_store_values(self):
        with tempfile.TemporaryDirectory(prefix="chp-restart-properties-") as tmp:
            path = Path(tmp) / "restart-write.properties"
            path.write_text(
                "#CHP fixture\n"
                "worker.0.type=dragnlivestock\\:o_horse\n"
                "gin.physicalRecipeOutput=createhorsepower\\:horse_gin\n"
                "message=space\\ tab\\tunicode\\u00e9\\\\tail\n",
                encoding="iso-8859-1",
            )
            for runner in (icy, bionics):
                with self.subTest(runner=runner.__name__):
                    evidence = runner.properties(path)
                    self.assertEqual(evidence["worker.0.type"], "dragnlivestock:o_horse")
                    self.assertEqual(evidence["gin.physicalRecipeOutput"], "createhorsepower:horse_gin")
                    self.assertEqual(evidence["message"], "space tab\tunicodeé\\tail")

    def test_missing_wrapper_rejected_before_launch(self):
        with tempfile.TemporaryDirectory(prefix="chp-restart-missing-") as tmp:
            for runner in (icy, bionics):
                with self.subTest(runner=runner.__name__):
                    with self.assertRaises(FileNotFoundError):
                        runner.gradle_launcher(Path(tmp))


if __name__ == "__main__":
    unittest.main()
