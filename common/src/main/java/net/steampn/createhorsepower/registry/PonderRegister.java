package net.steampn.createhorsepower.registry;

import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.steampn.createhorsepower.client.ponders.HorseCrankBaseScene;

public class PonderRegister {

    public static void register(PonderSceneRegistrationHelper<ResourceLocation> helper){
        helper.forComponents(BlockRegister.HORSE_CRANK.getId())
                .addStoryBoard("horse_crank/horse_crank_intro", HorseCrankBaseScene::intro);
        helper.forComponents(BlockRegister.HORSE_GIN.getId(), BlockRegister.YOKE.getId())
                .addStoryBoard("horse_crank/horse_gin_intro", HorseCrankBaseScene::gin);
        // Item entry points reuse the authored machine tutorials. Start the
        // universal Work Harness with the simpler Crank, then show the Gin.
        helper.addStoryBoard(BlockRegister.HARNESS.getId(), "horse_crank/horse_crank_intro", HorseCrankBaseScene::intro)
                .orderBefore("horse_gin");
        helper.addStoryBoard(BlockRegister.HARNESS.getId(), "horse_crank/horse_gin_intro", HorseCrankBaseScene::gin);
    }
}
