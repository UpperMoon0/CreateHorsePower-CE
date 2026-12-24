#!/usr/bin/env python3
"""Witness Gin chunk unload/reload from a genuine integrated client position change."""
from __future__ import annotations

import argparse
import json
import math
import os
from pathlib import Path
import shutil
import tempfile

from run_restart_probe import gradle_launcher, run
from restart_properties import properties


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--project", choices=["forge-1.20.1", "neoforge-1.21.1"], required=True)
    parser.add_argument("--fixture", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=900)
    args = parser.parse_args()
    if os.name == "nt":
        import ctypes
        if ctypes.windll.user32.GetSystemMetrics(80) == 0:
            raise RuntimeError("Natural player acceptance requires an interactive display")
    root = Path(__file__).resolve().parents[1]
    fixture = args.fixture.resolve()
    if fixture.parent != (root / args.project / "build/restart-evidence").resolve() or not (fixture / ".chp-isolated-restart-probe").is_file():
        raise RuntimeError("Only a marked repository restart fixture may be copied")
    summary = json.loads((fixture / "restart-summary.json").read_text(encoding="utf-8"))
    if any(summary.get(k) != v for k, v in {"project": args.project, "icy": "false", "addon": None, "status": "PASS"}.items()):
        raise RuntimeError("Expected successful vanilla dedicated restart evidence")
    output = root / args.project / "build/natural-player-chunk-evidence"
    output.mkdir(parents=True, exist_ok=True)
    work = Path(tempfile.mkdtemp(prefix="client-", dir=output)).resolve()
    (work / ".chp-isolated-natural-player-probe").write_text("isolated player-driven chunk acceptance\n", encoding="utf-8")
    # The source completed a controlled restart test with forced fixtures.
    # The *copy* must restore no such persisted tickets. The original fixture
    # is read-only, and no chunk is forced or otherwise loaded by this script.
    shutil.copytree(fixture / "probe-world", work / "saves/probe-world",
                    ignore=shutil.ignore_patterns("session.lock", "chunks.dat", "forcedchunks.dat"))
    (work / "options.txt").write_text("renderDistance:4\nsimulationDistance:5\nmaxFps:30\npauseOnLostFocus:false\n", encoding="utf-8")
    print(f"Isolated genuine-player acceptance evidence: {work}", flush=True)
    os.environ["CHP_NATURAL_PLAYER_CHUNKS_DIR"] = str(work)
    os.environ.pop("CHP_PONDER_PLAYBACK", None)
    os.environ.pop("CHP_PONDER_AUTOMATED", None)
    run([*gradle_launcher(root), f":{args.project}:runClient", f"-PchpPonderRunDir={work}",
         "--no-daemon", "--stacktrace", "--max-workers=2"], root, work / "client-console.log", args.timeout)
    result = properties(work / "natural-player-chunks.properties")
    screenshot = work / "gin-oriented-outline.png"
    outline = work / "gin-oriented-outline.txt"
    if not screenshot.is_file() or screenshot.stat().st_size <= 100 or screenshot.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
        raise RuntimeError("Missing actual native Gin oriented outline framebuffer")
    if not outline.is_file() or "edges=12" not in outline.read_text(encoding="utf-8"):
        raise RuntimeError("Missing actual oriented cuboid render witness")
    validate_result(result)
    (work / "natural-player-chunk-summary.json").write_text(json.dumps({"project": args.project, "result": result}, indent=2), encoding="utf-8")
    print(f"CHP_NATURAL_PLAYER_CHUNK_ACCEPTANCE PASS {args.project}", flush=True)


def validate_result(result: dict[str, str]) -> None:
    for name, expected in {"status": "PASS", "forcedChunkCount": "0", "ginRemoved": "true",
                           "receiverRemoved": "true", "reconstructed": "true", "noResidualPower": "true", "beforeRotatingPartHit": "true", "afterRotatingPartHit": "true", "unloadedHitboxAbsent": "true", "invalidRemoteHitRejected": "true", "validRemoteUseAccepted": "true", "validRemoteBreakAccepted": "true"}.items():
        if result.get(name) != expected:
            raise RuntimeError(f"Missing acceptance witness {name}: {result}")
    if int(result.get("absentTicks", "0")) < 40 or not result.get("playerUuid"):
        raise RuntimeError(f"Missing genuine player-driven chunk absence: {result}")
    for phase in ("before", "after"):
        rpm, capacity = float(result.get(f"{phase}Rpm", "0")), float(result.get(f"{phase}Capacity", "0"))
        if not math.isfinite(rpm) or not math.isfinite(capacity) or abs(rpm) <= .01 or capacity <= 0:
            raise RuntimeError(f"Missing live {phase} receiver output: {result}")
    if abs(float(result["beforeRpm"]) - float(result["afterRpm"])) >= .001 or abs(float(result["beforeCapacity"]) - float(result["afterCapacity"])) >= .1:
        raise RuntimeError(f"Recovered output differs from baseline: {result}")
    for i in range(4):
        for phase in ("before", "after"):
            if int(result.get(f"worker.{i}.{phase}TickDelta", "0")) < 20 or float(result.get(f"worker.{i}.{phase}Displacement", "0")) <= .02:
                raise RuntimeError(f"Missing actual worker motion witness {i} {phase}: {result}")
        for field in ("uuid", "arm", "attachment"):
            if not result.get(f"worker.{i}.{field}"):
                raise RuntimeError(f"Missing recovered worker identity {i} {field}: {result}")
        if result.get(f"worker.{i}.detached") != "true":
            raise RuntimeError(f"Missing detach witness {i}: {result}")
    for field in ("uuid", "arm"):
        if len({result[f"worker.{i}.{field}"] for i in range(4)}) != 4:
            raise RuntimeError(f"Duplicate {field}: {result}")


if __name__ == "__main__":
    main()
