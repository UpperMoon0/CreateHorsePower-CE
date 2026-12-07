#!/usr/bin/env python3
"""Verify mixin packaging in actual built CHP release jars."""

import argparse
import hashlib
import json
import re
import sys
import tomllib
import zipfile
from pathlib import Path

CONFIG = "createhorsepower.compat.mixins.json"
CRANK_CONFIG = "createhorsepower.crank.mixins.json"
PACKAGE = "net/steampn/createhorsepower/compat/mixin/"
ICY_MIXINS = {"IcyHorsePlacementMixin", "IcyHorseManagementMixin", "IcyWagonHandoffMixin"}
BIONICS_MIXINS = {"BionicsOxhaulerSoundscapeMixin"}
MIXINS = ICY_MIXINS | BIONICS_MIXINS


def verify(path: Path, platform: str) -> dict:
    with zipfile.ZipFile(path) as jar:
        files = set(jar.namelist())
        assert CONFIG in files, f"{path}: missing optional mixin config"
        config = json.loads(jar.read(CONFIG))
        assert set(config["mixins"]) == MIXINS, (
            f"{path}: optional hooks differ from required Icy and Bionics mixins: "
            f"missing={sorted(MIXINS - set(config['mixins']))}, "
            f"unexpected={sorted(set(config['mixins']) - MIXINS)}"
        )
        assert config["plugin"] == "net.steampn.createhorsepower.compat.mixin.IcyMixinPlugin", (
            f"{path}: missing bytecode-only optional bootstrap guard"
        )
        for name in MIXINS | {"IcyMixinPlugin"}:
            assert PACKAGE + name + ".class" in files, f"{path}: missing {name}"
        # Optional integration selectors target upstream method names with remap=false.
        # If a refmap is configured, the release jar must contain it.
        if config.get("refmap"):
            assert config["refmap"] in files, f"{path}: configured refmap is missing"
        assert CRANK_CONFIG in files, f"{path}: missing crank mixin config"
        crank_config = json.loads(jar.read(CRANK_CONFIG))
        assert crank_config["required"] and crank_config["mixins"] == ["LeashFenceKnotMixin"], (
            f"{path}: missing required crank leash hook"
        )
        crank_class = crank_config["package"].replace(".", "/") + "/LeashFenceKnotMixin.class"
        assert crank_class in files, f"{path}: missing crank mixin class"
        if platform == "forge":
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n ", "")
            entry = next((line for line in manifest.splitlines() if line.startswith("MixinConfigs:")), "")
            registered_configs = entry.split(":", 1)[-1].strip().split(",")
        else:
            metadata = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode())
            registered_configs = [item.get("config") for item in metadata.get("mixins", [])]
        assert {CONFIG, CRANK_CONFIG}.issubset(registered_configs), f"{path}: mixin config registration is incomplete"
        deps = metadata["dependencies"]["createhorsepower"]
        icy = [item for item in deps if item.get("modId") == "icys_better_horses"]
        create = [item for item in deps if item.get("modId") == "create"]
        assert len(icy) == 1, f"{path}: expected one explicit optional Icy dependency contract"
        assert len(create) == 1, f"{path}: expected one Create dependency"
        assert icy[0]["versionRange"] == "[2.1.7,)", f"{path}: incorrect Icy minimum version"
        assert create[0]["versionRange"] == "[6.0.8,)", f"{path}: incorrect Create minimum version"
        # All mod and loader dependencies must have a minimum but no hard maximum.
        # Minecraft is different: each artifact is compiled against one Minecraft API.
        minimum_only = re.compile(r"\[[^,\[\]\s]+,\)")
        assert minimum_only.fullmatch(metadata.get("loaderVersion", "")), (
            f"{path}: loader version range must have no upper bound"
        )
        for dep in deps:
            if dep.get("modId") == "minecraft":
                continue
            assert minimum_only.fullmatch(dep.get("versionRange", "")), (
                f"{path}: {dep.get('modId')} dependency must have no upper bound"
            )
        if platform == "forge":
            assert icy[0].get("mandatory") is False, f"{path}: Icy accidentally required"
        else:
            assert icy[0].get("type") == "optional", f"{path}: Icy accidentally required"
        assert not any(name.startswith(("icy/betterhorses/", "assets/icys-better-horses/")) for name in files), (
            f"{path}: upstream implementation or assets must not be bundled"
        )
    return {
        "jar": str(path), "platform": platform, "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
        "optional_icy_min_version": "2.1.7", "icy_hooks_packaged": sorted(ICY_MIXINS),
        "bionics_hooks_packaged": sorted(BIONICS_MIXINS), "hooks_packaged": sorted(MIXINS),
        "result": "passed",
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--forge", type=Path)
    parser.add_argument("--neoforge", type=Path)
    args = parser.parse_args()
    if args.forge is None and args.neoforge is None:
        parser.error("provide at least one actual built jar")
    for platform in ("forge", "neoforge"):
        path = getattr(args, platform)
        if path is not None:
            print(json.dumps(verify(path, platform), sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
