#!/usr/bin/env python3
"""Verify compat hooks, models, recipes and machine resources in built CHP jars."""

import argparse
import gzip
import hashlib
import json
import re
import struct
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


CRANK_REFMAP = "createhorsepower.crank.refmap.json"
CRANK_PACKAGE = "net/steampn/createhorsepower/mixin/"
# Forge 1.20.1 exact SRG targets, independently checked against createMcpToSrg
# and the official distributed Forge 47.4.0 server bytecode.
FORGE_CRANK_REFMAP = {
    CRANK_PACKAGE + "GinClipContextAccessor": {
        "block": "f_45684_:Lnet/minecraft/world/level/ClipContext$Block;",
    },
    CRANK_PACKAGE + "GinUsePacketMixin": {
        "handleUseItemOn": "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;m_6371_(Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;)V",
        "Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;getHitResult()Lnet/minecraft/world/phys/BlockHitResult;":
            "Lnet/minecraft/network/protocol/game/ServerboundUseItemOnPacket;m_134706_()Lnet/minecraft/world/phys/BlockHitResult;",
        "Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;":
            "Lnet/minecraft/server/level/ServerPlayerGameMode;m_7179_(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
    },
    CRANK_PACKAGE + "GinSnapshotMutationMixin": {
        "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z":
            "Lnet/minecraft/world/level/Level;m_6933_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
        "Lnet/minecraft/world/level/chunk/LevelChunk;setBlockState(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;":
            "Lnet/minecraft/world/level/chunk/LevelChunk;m_6978_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
        "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z":
            "Lnet/minecraft/world/level/Level;m_7740_(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
        "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;":
            "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
    },
    CRANK_PACKAGE + "GinBreakPacketMixin": {
        "destroyBlock": "Lnet/minecraft/server/level/ServerPlayerGameMode;m_9280_(Lnet/minecraft/core/BlockPos;)Z",
        "handleBlockBreakAction": "Lnet/minecraft/server/level/ServerPlayerGameMode;m_214168_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V",
        "useItemOn": "Lnet/minecraft/server/level/ServerPlayerGameMode;m_7179_(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
        "Lnet/minecraft/server/level/ServerLevel;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;":
            "Lnet/minecraft/server/level/ServerLevel;m_7702_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
    },
}


def verify_crank_refmap(jar: zipfile.ZipFile, platform: str, config: dict) -> None:
    assert config.get("refmap") == CRANK_REFMAP and CRANK_REFMAP in jar.namelist(), (
        "required crank refmap missing from package")
    refmap = json.loads(jar.read(CRANK_REFMAP))
    if platform == "forge":
        # Refmaps resolve injection/accessor selectors. The processor's
        # separate TSRG output must also reobfuscate protected field shadows.
        assert refmap.get("mappings") == FORGE_CRANK_REFMAP, "Forge crank refmap differs from exact SRG targets"
        assert refmap.get("data", {}).get("searge") == FORGE_CRANK_REFMAP, "Forge searge context missing or incomplete"
        game_mode = jar.read(CRANK_PACKAGE + "GinBreakPacketMixin.class")
        assert b"f_9244_" in game_mode and b"f_9245_" in game_mode, "Forge game-mode shadows were not reobfuscated"
    else:
        # NeoForge ships Mojang named targets; no SRG names should leak here.
        assert refmap == {"mappings": {}, "data": {}}, "NeoForge crank refmap must be identity-only"


def verify_animal_power(jar: zipfile.ZipFile, platform: str) -> None:
    assets = "assets/createhorsepower/"
    data = "data/createhorsepower/"
    recipes, loot = ("recipes", "loot_tables") if platform == "forge" else ("recipe", "loot_table")
    names = set(jar.namelist())
    # Machine policies have built-in defaults. The only bundled Crank policy
    # override in this tree belongs to the opt-in welfare GameTest fixture.
    assert f"{data}createhorsepower/machines/horse_crank.json" not in names, (
        "Test-only welfare machine policy leaked into production JAR")
    for name in ("horse_gin", "yoke", "work_harness"):
        recipe = json.loads(jar.read(f"{data}{recipes}/{name}.json"))
        assert recipe["result"]["item" if platform == "forge" else "id"] == "createhorsepower:" + name
        assert set("".join(recipe["pattern"])) - {" "} == set(recipe["key"])
        model = json.loads(jar.read(f"{assets}models/item/{name}.json"))
        if name == "horse_gin":
            assert recipe["type"] == "create:mechanical_crafting"
            assert len(recipe["pattern"]) == 5 and all(len(row) == 5 for row in recipe["pattern"])
            assert recipe["key"][recipe["pattern"][2][2]] == {"item": "createhorsepower:horse_crank"}
        else:
            texture = model["textures"]["layer0"].split(":")[1]
            assert jar.read(f"{assets}textures/{texture}.png").startswith(b"\x89PNG")
            profile = json.loads(jar.read(f"{data}createhorsepower/attachment_profiles/{name}.json"))
            assert profile["items"] == ["createhorsepower:" + name]
            assert profile["consume_on_attach"] and profile["drop_on_detach"]
            assert ("createhorsepower:horse_crank" in profile["machines"]) == (name == "work_harness")
            if name == "work_harness":
                assert profile["output_multiplier"] == 1 and profile["stress_multiplier"] == 1.1
                assert profile.get("rpm_multiplier", 1) == 1
            else:
                assert profile["output_multiplier"] == 1.15
            assert "createhorsepower:horse_gin" in profile["machines"]
    assert f"{data}{loot}/blocks/horse_gin.json" in names
    assert f"{assets}blockstates/horse_gin.json" in names
    assert f"{assets}blockstates/horse_gin_structure.json" in names
    assert f"{assets}models/block/horse_gin/structure.json" in names
    assert f"{assets}models/item/horse_gin_structure.json" not in names
    assert f"{data}{loot}/blocks/horse_gin_structure.json" not in names
    for cls in ("blocks/crank/GinStructure", "blocks/crank/GinStructuralBlock",
                "blocks/crank/GinPerimeter", "blocks/crank/GinNeighborRefresh",
                "blocks/crank/GinNeighborRefreshData", "blocks/horse_crank/GinStructuralPlatformBlock"):
        assert f"net/steampn/createhorsepower/{cls}.class" in names

    parts = ["block", "inner", "item", "mast", "drum", "rim", "rim_clip", "brace", "band", "cap", "tip", "yoke"]
    parts.extend(f"{name}_{n}" for n in (1, 2, 4, 8, 16) for name in ("beam", "strap"))
    face_axes = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1),
                 "up": (0, 2), "down": (0, 2)}
    atlas = jar.read(f"{assets}textures/block/horse_gin.png")
    assert atlas.startswith(b"\x89PNG\r\n\x1a\n")
    assert struct.unpack(">II", atlas[16:24]) == (256, 256)
    for part in parts:
        model = json.loads(jar.read(f"{assets}models/block/horse_gin/{part}.json"))
        assert model["elements"]
        for box in model["elements"]:
            assert all(-16 <= lo < hi <= 32 for lo, hi in zip(box["from"], box["to"]))
            assert box.get("rotation", {}).get("angle", 0) in (-45, -22.5, 0, 22.5, 45)
            assert all(f["texture"][1:] in model["textures"] for f in box["faces"].values())
            # Model fixes use narrow 1/16-texel offsets to eliminate coplanar
            # faces, not unrestricted fractional model coordinates.
            assert all(type(n) in (int, float) and n * 16 == round(n * 16)
                       for n in box["from"] + box["to"])
            size = [hi - lo for lo, hi in zip(box["from"], box["to"])]
            for direction, face in box["faces"].items():
                axes = face_axes[direction]
                if face.get("rotation", 0) in (90, 270):
                    axes = axes[::-1]
                # UVs use the 0..16 model domain even on the custom 256px atlas.
                texture = model["textures"][face["texture"][1:]]
                pixels = 16 if texture == "createhorsepower:block/horse_gin" else 1
                assert all(type(n) in (int, float) and 0 <= n <= 16 and (n * pixels) % 1 == 0
                           for n in face["uv"])
                u, v, end_u, end_v = [n * pixels for n in face["uv"]]
                # The inventory assembly is quarter scale. Subpixel plates still
                # sample one full texel. Keep world-space density on every face.
                scale = 4 if part == "item" else 1
                assert all(abs(texels - max(1, size[i] * scale)) <= 0.125
                           for texels, i in zip((abs(end_u - u), abs(end_v - v)), axes)), (
                    part, box["name"], direction, face["uv"], size)
                if face["texture"] == "#shaft":
                    assert 6 <= min(u, end_u) and max(u, end_u) <= 10
    plugin = jar.read("kubejs.plugins.txt").decode().strip().replace(".", "/")
    assert f"{plugin}.class" in names
    # Packaging checks do not establish graphical playback; make sure the actual
    # registration classes and NBT schematic required by both scenes survive.
    for cls in ("client/ponders/HorseCrankPonderPlugin",
                "client/ponders/HorseCrankBaseScene", "client/ponders/AnimalPonderMotion",
                "client/ponders/PonderSweepPreview", "registry/PonderRegister"):
        assert f"net/steampn/createhorsepower/{cls}.class" in names
    for name, dimensions in (("horse_crank_intro", (8, 5, 8)), ("horse_gin_intro", (11, 7, 11))):
        schematic = gzip.decompress(jar.read(f"{assets}ponder/horse_crank/{name}.nbt"))
        assert schematic[0] == 10 and b"palette" in schematic and b"blocks" in schematic, (
            "Missing or invalid Ponder schematic root compound")
        size_tag = b"\x09\x00\x04size\x03\x00\x00\x00\x03"
        size_start = schematic.index(size_tag) + len(size_tag)
        assert struct.unpack_from(">iii", schematic, size_start) == dimensions, (
            f"Ponder schematic footprint does not match {name}")

    assert "net/steampn/createhorsepower/blocks/crank/AnimalPowerDisplay.class" in names
    for cls in ("AttachmentItem", "AttachmentItemTooltip", "AttachmentSelection"):
        assert f"net/steampn/createhorsepower/content/attachment/{cls}.class" in names
    for locale in ("en_us", "en_ud"):
        translations = json.loads(jar.read(f"{assets}lang/{locale}.json"))
        assert all(f"tooltip.createhorsepower.attachment.{key}" in translations
                   for key in ("harness.default", "yoke.default", "use", "selected_worker", "selection_cancelled",
                               "selection_invalid", "selection_unavailable", "selection_too_far", "select_first", "wrong_machine"))
        assert "tooltip.createhorsepower.wrench_snapshot_pickup_unavailable" in translations
        assert translations["createhorsepower.ponder.horse_crank.text_5"].startswith("Work Harness: select")
        for key in ("harness.default", "yoke.default", "use"):
            assert len(translations[f"tooltip.createhorsepower.attachment.{key}"]) <= 40, f"Verbose equipment tooltip: {key}"
        assert translations["createhorsepower.ponder.horse_gin.text_7"].startswith("Work Harness: select")
        assert translations["createhorsepower.ponder.horse_gin.text_8"].startswith("Draft Yoke: select") and "%" not in translations["createhorsepower.ponder.horse_gin.text_8"]
    assert "net/steampn/createhorsepower/client/attachment/GinLeadAnchor.class" in names
    assert "net/steampn/createhorsepower/blocks/crank/GinAttachmentAppearance.class" in names



def verify(path: Path, platform: str) -> dict:
    with zipfile.ZipFile(path) as jar:
        verify_animal_power(jar, platform)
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
        verify_crank_refmap(jar, platform, crank_config)
        required_crank_mixins = {
            "LeashFenceKnotMixin", "GinClipContextAccessor", "GinLevelGeometryMixin",
            "GinUsePacketMixin", "GinBreakPacketMixin", "EquipmentInteractionMixin", "GinChunkPublicationMixin",
            "GinSnapshotMutationMixin",
        }
        assert crank_config["required"] and set(crank_config["mixins"]) == required_crank_mixins, (
            f"{path}: required crank leash and Gin geometry/interaction hooks differ"
        )
        crank_package = crank_config["package"].replace(".", "/")
        for mixin in required_crank_mixins:
            assert f"{crank_package}/{mixin}.class" in files, f"{path}: missing required crank mixin {mixin}"
        assert crank_config.get("client")==["GinLeadRenderMixin"], f"{path}: Gin lead hook must be client-only"
        lead_hook = f"{crank_package}/GinLeadRenderMixin.class"
        assert lead_hook in files
        if platform == "forge":
            publication_hook = jar.read(f"{crank_package}/GinChunkPublicationMixin.class")
            assert all(name in publication_hook for name in (b"setBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntity;)V", b"m_142169_(Lnet/minecraft/world/level/block/entity/BlockEntity;)V")), (
                f"{path}: missing dual Forge development/production Gin publication hook mappings")
            hook_bytecode = jar.read(lead_hook)
            assert all(name in hook_bytecode for name in (b"renderLeash", b"m_115461_", b"getRopeHoldPosition", b"m_7398_")), (
                f"{path}: missing dual Forge development/production leash hook mappings")
        if platform == "forge":
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n ", "")
            entry = next((line for line in manifest.splitlines() if line.startswith("MixinConfigs:")), "")
            registered_configs = entry.split(":", 1)[-1].strip().split(",")
        else:
            metadata = tomllib.loads(jar.read("META-INF/neoforge.mods.toml").decode())
            registered_configs = [item.get("config") for item in metadata.get("mixins", [])]
        traversal = "createhorsepower.traversal.mixins.json"
        if platform == "neoforge":
            assert traversal in registered_configs
            assert json.loads(jar.read(traversal))["mixins"] == ["GinTraversalMixin", "SableAssemblyMixin"]
            assert f"{crank_package}/GinTraversalMixin.class" in files
            assert f"{crank_package}/SableAssemblyMixin.class" in files
        else:
            assert traversal not in files and f"{crank_package}/GinTraversalMixin.class" not in files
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
