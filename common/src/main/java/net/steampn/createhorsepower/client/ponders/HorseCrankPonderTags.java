package net.steampn.createhorsepower.client.ponders;

import com.simibubi.create.infrastructure.ponder.AllCreatePonderTags;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.registry.BlockRegister;

public class HorseCrankPonderTags {

  public static void register(PonderTagRegistrationHelper<ResourceLocation> helper) {

    helper.addToTag(AllCreatePonderTags.KINETIC_SOURCES)
        .add(BlockRegister.HORSE_CRANK.getId()).add(BlockRegister.HORSE_GIN.getId());
  }

}
