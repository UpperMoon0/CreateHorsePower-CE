"""Contracts for portable CI packaging, no network/Gradle invocation required."""
import hashlib
import json
from types import SimpleNamespace
import subprocess
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import jenkins_horsepower as ci
from scripts.verify_compat_jar import verify_animal_power, verify_crank_refmap, FORGE_CRANK_REFMAP, CRANK_REFMAP, CRANK_PACKAGE


class HorsePowerCITests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        (self.root / "gradle.properties").write_text("mod_version=1.2.12\n")
        self.root_patch = patch.object(ci, "ROOT", self.root)
        self.root_patch.start()
        self.addCleanup(self.root_patch.stop)

    def make_jars(self):
        for target in ci.TARGETS:
            jar = ci.jar_for(target, "1.2.12")
            jar.parent.mkdir(parents=True)
            with zipfile.ZipFile(jar, "w") as output:
                output.writestr("net/steampn/createhorsepower/CreateHorsePower.class", b"valid class placeholder" * 128)

    def test_forge_crank_refmap_requires_exact_targets_and_shadow_reobfuscation(self):
        jar_path=self.root/"mapping.jar"
        config={"refmap": CRANK_REFMAP}
        for mapping,fields,should_pass in (
            (FORGE_CRANK_REFMAP,b"f_9244_ f_9245_",True),
            ({},b"f_9244_ f_9245_",False),
            (FORGE_CRANK_REFMAP,b"level player",False),
        ):
            with zipfile.ZipFile(jar_path,"w") as jar:
                jar.writestr(CRANK_REFMAP,json.dumps({"mappings":mapping,"data":{"searge":mapping}}))
                jar.writestr(CRANK_PACKAGE+"GinBreakPacketMixin.class",fields)
            with zipfile.ZipFile(jar_path) as jar:
                if should_pass:
                    verify_crank_refmap(jar,"forge",config)
                else:
                    with self.assertRaises(AssertionError):
                        verify_crank_refmap(jar,"forge",config)

    def test_target_names_and_main_only_delegate(self):
        self.assertEqual(ci.TARGETS, ("forge-1.20.1", "neoforge-1.21.1"))
        delegate = Path(__file__).resolve().parents[1] / "Jenkinsfile"
        self.assertEqual(delegate.read_text().strip().splitlines()[-1],
                         "nstutHorsePowerCE()")

    def test_package_emits_exact_hash_provenance_and_both_targets(self):
        self.make_jars()
        with patch.object(ci, "gradle"), patch.object(ci, "script"), \
             patch.object(ci.subprocess, "run") as git:
            git.return_value = SimpleNamespace(returncode=0, stdout="a" * 40 + "\n")
            ci.package()
            git.assert_called_once_with(["git", "rev-parse", "HEAD"], cwd=self.root,
                                        check=True, capture_output=True, text=True)
        output = self.root / "release-output"
        manifest = (output / "SHA256SUMS").read_text().splitlines()
        self.assertEqual(len(manifest), 3)
        for line in manifest:
            digest, name = line.split()
            self.assertEqual(hashlib.sha256((output / name).read_bytes()).hexdigest(), digest)
        provenance = json.loads((output / "provenance.json").read_text())
        self.assertEqual(provenance, {"source_sha": "a" * 40, "version": "1.2.12",
                                      "targets": sorted(ci.TARGETS)})

    def test_generated_files_require_real_content_parity_and_no_untracked_files(self):
        target = "forge-1.20.1"
        generated = self.root / target / "src" / "generated" / "resources"
        generated.mkdir(parents=True)
        tracked = generated / "recipe.json"
        tracked.write_text('{"id":"original"}\n', encoding="utf-8")
        (self.root / ".gitattributes").write_text(
            "**/src/generated/resources/**/*.json text eol=lf\n",
            encoding="utf-8")
        subprocess.run(["git", "init", "-q"], cwd=self.root, check=True)
        subprocess.run(["git", "config", "user.email", "ci-fixture@example.invalid"],
                       cwd=self.root, check=True)
        subprocess.run(["git", "config", "user.name", "CI Fixture"],
                       cwd=self.root, check=True)
        subprocess.run(["git", "config", "core.autocrlf", "true"],
                       cwd=self.root, check=True)
        subprocess.run(["git", "add", "-A"], cwd=self.root, check=True)
        subprocess.run(["git", "commit", "-q", "-m", "fixture"], cwd=self.root, check=True)
        # RunData may rewrite tracked JSON with identical LF bytes on Windows.
        # Stat/CRLF warnings must not produce false failures.
        tracked.write_text('{"id":"original"}\n', encoding="utf-8")
        with patch.object(ci, "gradle") as gradle, patch.object(ci, "semantic_game_test") as semantic, \
             patch.object(ci, "welfare_game_test") as welfare, patch.object(ci, "optional_integration") as optional:
            ci.build(target)
            gradle.assert_called_once_with(f":{target}:runData")
            semantic.assert_called_once_with(target)
            welfare.assert_called_once_with(target)
            self.assertEqual([call.args for call in optional.call_args_list],
                             [(target, "dragn"), (target, "tiers")])
        tracked.write_text('{"id":"changed"}\n', encoding="utf-8")
        with patch.object(ci, "gradle") as gradle:
            with self.assertRaisesRegex(RuntimeError, "changed tracked"):
                ci.build(target)
            gradle.assert_called_once()
        tracked.write_text('{"id":"original"}\n', encoding="utf-8")
        (generated / "extra.json").write_text('{"unexpected":true}\n')
        with patch.object(ci, "gradle") as gradle:
            with self.assertRaisesRegex(RuntimeError, "untracked"):
                ci.build(target)
            gradle.assert_called_once()

    def test_semantic_fixture_must_execute_and_does_not_overwrite_existing_scripts(self):
        target = ci.TARGETS[0]
        fixture = self.root / "docs/examples/kubejs_semantic"
        for kind in ("startup_scripts", "server_scripts"):
            (fixture / kind).mkdir(parents=True)
            (fixture / kind / "chp_semantic.js").write_text("fixture")
        log = self.root / target / "run/logs/latest.log"
        log.parent.mkdir(parents=True)

        def fake_runtime(*args, env, **kwargs):
            self.assertEqual(env["CHP_KUBE_SEMANTIC"], "true")
            log.write_text("CHP_KUBE_SEMANTIC_PASS " + env["CHP_KUBE_SEMANTIC_RUN"])

        with patch.object(ci, "gradle", side_effect=fake_runtime):
            ci.semantic_game_test(target)
        evidence = self.root / target / "run/logs/chp-acceptance"
        saved = list(evidence.glob("semantic-*.log"))
        self.assertEqual(len(saved), 1)
        self.assertEqual(saved[0].read_text(), log.read_text())
        startup = self.root / target / "run/kubejs/startup_scripts/chp_semantic.js"
        self.assertFalse(startup.exists())
        with patch.object(ci, "gradle"):
            with self.assertRaisesRegex(RuntimeError, "did not execute"):
                ci.semantic_game_test(target)
        self.assertFalse(startup.exists())
        startup.write_text("existing user script")
        with patch.object(ci, "gradle") as gradle:
            with self.assertRaises(FileExistsError):
                ci.semantic_game_test(target)
            gradle.assert_not_called()
        self.assertEqual(startup.read_text(), "existing user script")

    def test_welfare_and_addon_evidence_survives_later_game_tests(self):
        target = ci.TARGETS[0]
        run = self.root / target / "run/logs/latest.log"
        run.parent.mkdir(parents=True)
        def welfare_runtime(*args, env, **kwargs):
            run.write_text("CHP_WELFARE_PASS " + env["CHP_WELFARE_RUN"])
        with patch.object(ci, "gradle", side_effect=welfare_runtime):
            ci.welfare_game_test(target)
        evidence = run.parent / "chp-acceptance"
        welfare = list(evidence.glob("welfare-*.log"))
        self.assertEqual(len(welfare), 1)
        saved_welfare = welfare[0].read_bytes()
        run.write_text("subsequent native run")
        self.assertEqual(welfare[0].read_bytes(), saved_welfare)
        for addon in ("dragn", "tiers"):
            with self.subTest(addon=addon):
                log = self.root / target / f"build/{addon}-gametest/logs/latest.log"
                log.parent.mkdir(parents=True)
                log.write_text("stale")
                with patch.object(ci, "gradle"), patch.object(ci, "script") as script:
                    with self.assertRaisesRegex(RuntimeError, "fresh log"):
                        ci.optional_integration(target, addon)
                    script.assert_not_called()
                self.assertEqual(list(evidence.glob(f"{addon}-*.log")), [])
                def fresh_runtime(*args, **kwargs):
                    log.write_text(f"{addon} current-run actual evidence")
                with patch.object(ci, "gradle", side_effect=fresh_runtime), patch.object(ci, "script") as script:
                    ci.optional_integration(target, addon)
                    self.assertEqual(script.call_count, 2)
                saved = list(evidence.glob(f"{addon}-*.log"))
                self.assertEqual(len(saved), 1)
                self.assertEqual(saved[0].read_bytes(), log.read_bytes())
                log.write_text("later run")
                self.assertNotEqual(saved[0].read_bytes(), log.read_bytes())

    def test_release_verifier_rejects_welfare_fixture(self):
        for platform in ("forge", "neoforge"):
            with self.subTest(platform=platform):
                path = self.root / f"{platform}.jar"
                with zipfile.ZipFile(path, "w") as archive:
                    archive.writestr("data/createhorsepower/createhorsepower/machines/horse_crank.json",
                                     '{"work_ticks":40}')
                with zipfile.ZipFile(path) as archive:
                    with self.assertRaisesRegex(AssertionError, "welfare machine policy"):
                        verify_animal_power(archive, platform)

    def test_package_never_checks_tag_uniqueness_in_ordinary_ci(self):
        # A published version may still be built for a documentation-only
        # mainline commit. The host publisher, not packaging, rejects release
        # collisions. Simulate an origin with no working tag service.
        self.make_jars()
        with patch.object(ci, "gradle"), patch.object(ci, "script"), \
             patch.object(ci.subprocess, "run") as git:
            git.return_value = SimpleNamespace(returncode=0, stdout="a" * 40 + "\n")
            ci.package()
            git.assert_called_once_with(["git", "rev-parse", "HEAD"],
                                        cwd=self.root, check=True,
                                        capture_output=True, text=True)

    def test_stale_release_output_refused_without_overwrite(self):
        self.make_jars()
        (self.root / "release-output").mkdir()
        with patch.object(ci, "gradle"), patch.object(ci, "script"), \
             patch.object(ci.subprocess, "run") as git:
            git.return_value = SimpleNamespace(returncode=0, stdout="a" * 40 + "\n")
            with self.assertRaisesRegex(RuntimeError, "stale artifacts"):
                ci.package()


if __name__ == "__main__":
    unittest.main()
