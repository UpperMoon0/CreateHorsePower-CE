package net.steampn.createhorsepower.client.ponders;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "createhorsepower", value = Dist.CLIENT)
public final class ForgePonderPlaybackEvents {
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            PonderPlaybackProbe.tick();
            NaturalPlayerChunkClientProbe.tick();
        }
    }

    @SubscribeEvent public static void render(ScreenEvent.Render.Post event) {
        PonderPlaybackProbe.rendered(event.getScreen());
    }
}
