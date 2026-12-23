#!/usr/bin/env python3
"""Fail if a selected optional integration namespace did not run every test."""
import argparse
from pathlib import Path
import re

parser = argparse.ArgumentParser()
parser.add_argument("--project", choices=["forge-1.20.1", "neoforge-1.21.1"], required=True)
parser.add_argument("--addon", choices=["dragn", "tiers"], required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
wrapper = root / args.project / "src/main/java/net/steampn/createhorsepower/gametest/OptionalIntegrationGameTests.java"
expected = wrapper.read_text(encoding="utf-8").count("@GameTest(")
run_path = "build/tiers-gametest" if args.addon == "tiers" else "run"
log = (root / args.project / run_path / "logs/latest.log").read_text(encoding="utf-8", errors="replace")
counts = [int(n) for n in re.findall(r"(\d+) tests are now running", log)]
passed = [int(n) for n in re.findall(r"All (\d+) required tests passed", log)]
if expected <= 0 or expected not in counts or expected not in passed:
    raise SystemExit(f"Optional integration coverage did not execute fully: addon={args.addon}, expected={expected}, started={counts}, passed={passed}")
print(f"CHP_REAL_{args.addon.upper()}_GAMETEST_COVERAGE PASS: {expected} required scenarios executed")
