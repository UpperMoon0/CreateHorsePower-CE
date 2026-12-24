#!/usr/bin/env python3
"""Launch actual graphical Ponder playback using a copied, completed test world."""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import shutil
import tempfile

from run_restart_probe import gradle_launcher, run


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", choices=["forge-1.20.1", "neoforge-1.21.1"], required=True)
    parser.add_argument("--fixture", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--crank-only", action="store_true", help="Target Crank graphical regression without rerunning the unchanged Gin")
    args = parser.parse_args()
    if os.name == "nt":
        # A Windows service session can have no monitor even on a GPU-equipped
        # host. Forge/NeoForge then display a modal startup error indefinitely.
        # Fail before launching rather than mislabeling the timeout as a test.
        import ctypes
        if ctypes.windll.user32.GetSystemMetrics(80) == 0:  # SM_CMONITORS
            raise RuntimeError("No monitor in this Windows session; graphical Ponder acceptance requires a display")
    root = Path(__file__).resolve().parents[1]
    evidence = (root / args.project / "build/restart-evidence").resolve()
    fixture = args.fixture.resolve()
    if fixture.parent != evidence or not (fixture / ".chp-isolated-restart-probe").is_file():
        raise RuntimeError("Only an isolated restart fixture of this repository may be copied")
    summary = json.loads((fixture / "restart-summary.json").read_text(encoding="utf-8"))
    if any(summary.get(k) != v for k, v in {"project": args.project, "icy": "false", "addon": None, "status": "PASS"}.items()):
        raise RuntimeError("Expected successful vanilla dedicated restart evidence")
    output_root = root / args.project / "build/ponder-evidence"
    output_root.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix="client-", dir=output_root)).resolve()
    (work / ".chp-isolated-ponder-probe").write_text("isolated Ponder playback\n", encoding="utf-8")
    shutil.copytree(fixture / "probe-world", work / "saves/probe-world", ignore=shutil.ignore_patterns("session.lock"))
    (work / "options.txt").write_text("renderDistance:4\nsimulationDistance:5\nmaxFps:30\npauseOnLostFocus:false\n", encoding="utf-8")
    log = work / "client-console.log"
    print(f"Isolated Ponder client evidence: {work}", flush=True)
    os.environ["CHP_PONDER_PLAYBACK"] = "true"
    os.environ["CHP_PONDER_AUTOMATED"] = "true"
    os.environ["CHP_PONDER_CRANK_ONLY"] = str(args.crank_only).lower()
    run([*gradle_launcher(root), f":{args.project}:runClient", f"-PchpPonderRunDir={work}",
         "--no-daemon", "--stacktrace", "--max-workers=2"], root, log, args.timeout)
    latest = (work / "logs/latest.log").read_text(encoding="utf-8", errors="replace")
    for component in (("horse_crank",) if args.crank_only else ("horse_crank", "horse_gin")):
        if (f"CHP_PONDER_PLAYBACK_PASS createhorsepower:{component}" not in latest
                or f"CHP_PONDER_GAIT_PASS createhorsepower:{component}" not in latest or f"CHP_PONDER_DIRECTION_PASS createhorsepower:{component}" not in latest):
            raise RuntimeError(f"Missing real playback and rendered gait evidence: {component}")
    for stage in (
        "horse_crank", "horse_crank_horse", "horse_crank_cow", "horse_crank_stopped",
        "horse_crank_harness_selection", "horse_crank_harness_released", "horse_gin_harness_selection", "horse_gin_yoke_selection",
        "horse_gin", "horse_gin_foundation", "horse_gin_full_team", "horse_gin_stopped",
        "horse_gin_resumed", "horse_gin_redstone_stopped", "horse_gin_redstone_resumed", "horse_gin_released",
    ):
        if args.crank_only and not stage.startswith("horse_crank"):
            continue
        screenshot = work / "chp-ponder-evidence" / f"{stage}.png"
        if not screenshot.is_file() or screenshot.stat().st_size <= 100 or screenshot.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
            raise RuntimeError(f"Missing or invalid framebuffer evidence: {stage}")
    if "CHP_PONDER_CRANK_ATTACHMENT_PASS" not in latest:
        raise RuntimeError("Missing actual native Crank lead and custom harness evidence")
    if args.crank_only:
        if "CHP_PONDER_CRANK_ONLY_PASS" not in latest or "CHP_PONDER_EQUIPMENT_ROUTES_PASS" not in latest:
            raise RuntimeError("Crank targeted Ponder or actual equipment item entry did not finish")
        for stage in ("item_harness_ponder", "item_yoke_ponder"):
            screenshot = work / "chp-ponder-evidence" / f"{stage}.png"
            if not screenshot.is_file() or screenshot.stat().st_size <= 100:
                raise RuntimeError(f"Missing in-game item Ponder entry screenshot: {stage}")
    else:
        if "CHP_PONDER_ATTACHMENT_PASS" not in latest:
            raise RuntimeError("Missing actual vanilla arm-rope and distinct attachment rendering evidence")
        if "CHP_PONDER_PLAYBACK_SUITE_PASS" not in latest:
            raise RuntimeError("Ponder suite did not finish")
    print(f"CHP_PONDER_CLIENT_ACCEPTANCE PASS {args.project}", flush=True)


if __name__ == "__main__":
    main()
