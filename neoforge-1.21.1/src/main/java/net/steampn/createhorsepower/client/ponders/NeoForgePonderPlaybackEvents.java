package net.steampn.createhorsepower.client.ponders;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "createhorsepower", value = Dist.CLIENT)
public final class NeoForgePonderPlaybackEvents {
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        PonderPlaybackProbe.tick();
        NaturalPlayerChunkClientProbe.tick();
    }

    @SubscribeEvent public static void render(ScreenEvent.Render.Post event) {
        PonderPlaybackProbe.rendered(event.getScreen());
    }
}
