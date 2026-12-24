package net.steampn.createhorsepower.registry;

import com.simibubi.create.foundation.data.AssetLookup;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.simibubi.create.foundation.data.SharedProperties;
import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.world.level.material.MapColor;
import net.steampn.createhorsepower.CreateHorsePower;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankBlock;
import net.steampn.createhorsepower.blocks.horse_crank.GinBlockItem;
import net.steampn.createhorsepower.blocks.horse_crank.GinStructuralPlatformBlock;
import net.steampn.createhorsepower.content.attachment.AttachmentItem;
import net.steampn.createhorsepower.content.attachment.AttachmentItemTooltip;
import static com.simibubi.create.foundation.data.ModelGen.customItemModel;
import static com.simibubi.create.foundation.data.TagGen.pickaxeOnly;

public final class BlockRegister {
    public static final CreateRegistrate REGISTRATE = CreateHorsePower.CREATE_REGISTRATE.defaultCreativeTab(CHPCreativeTabs.MAIN_TAB.getKey());
    public static final BlockEntry<HorseCrankBlock> HORSE_CRANK = REGISTRATE.block("horse_crank", HorseCrankBlock::new)
            .initialProperties(SharedProperties::stone).properties(p -> p.mapColor(MapColor.STONE)).transform(pickaxeOnly())
            .blockstate((c, p) -> p.simpleBlock(c.getEntry(), AssetLookup.partialBaseModel(c, p))).item().transform(customItemModel()).register();
    public static final BlockEntry<HorseCrankBlock> HORSE_GIN = REGISTRATE.block("horse_gin", properties -> new HorseCrankBlock(properties, true))
            .initialProperties(SharedProperties::stone).properties(p -> p.mapColor(MapColor.WOOD).dynamicShape().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)).transform(pickaxeOnly())
            .blockstate((c, p) -> p.simpleBlock(c.getEntry(), AssetLookup.partialBaseModel(c, p))).item(GinBlockItem::new).transform(customItemModel()).register();
    public static final BlockEntry<GinStructuralPlatformBlock> GIN_STRUCTURE = REGISTRATE
            .block("horse_gin_structure", GinStructuralPlatformBlock::new)
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.mapColor(MapColor.WOOD).noOcclusion().dynamicShape().noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK))
            .transform(pickaxeOnly())
            .register();
    public static final com.tterrag.registrate.util.entry.ItemEntry<net.minecraft.world.item.Item> HARNESS =
            REGISTRATE.<net.minecraft.world.item.Item>item("work_harness", properties -> new AttachmentItem(properties, AttachmentItemTooltip.Kind.HARNESS)).register();
    public static final com.tterrag.registrate.util.entry.ItemEntry<net.minecraft.world.item.Item> YOKE =
            REGISTRATE.<net.minecraft.world.item.Item>item("yoke", properties -> new AttachmentItem(properties, AttachmentItemTooltip.Kind.YOKE)).register();
    public static void register() {}
}
