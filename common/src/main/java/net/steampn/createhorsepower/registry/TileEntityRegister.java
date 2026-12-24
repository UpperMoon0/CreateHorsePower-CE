package net.steampn.createhorsepower.registry;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import net.steampn.createhorsepower.CreateHorsePower;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankCogInstance;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankRender;
import net.steampn.createhorsepower.blocks.horse_crank.HorseCrankTileEntity;

public final class TileEntityRegister {
    public static final BlockEntityEntry<HorseCrankTileEntity> HORSE_CRANK = CreateHorsePower.CREATE_REGISTRATE
            .blockEntity("horse_crank", HorseCrankTileEntity::new).visual(() -> HorseCrankCogInstance::new, HorseCrankTileEntity::isGin)
            .validBlocks(BlockRegister.HORSE_CRANK, BlockRegister.HORSE_GIN).renderer(() -> HorseCrankRender::new).register();
    public static void register() {
        CreateHorsePower.CREATE_REGISTRATE.displaySource("animal_power",
                net.steampn.createhorsepower.blocks.crank.AnimalPowerDisplay::new)
                .onRegisterAfter(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, source -> {
                    com.simibubi.create.api.behaviour.display.DisplaySource.BY_BLOCK_ENTITY.add(HORSE_CRANK.get(), source);
                    com.simibubi.create.api.behaviour.display.DisplaySource.BY_BLOCK.add(BlockRegister.GIN_STRUCTURE.get(), source);
                })
                .register();
    }
}
