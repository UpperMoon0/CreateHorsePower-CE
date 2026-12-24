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

    // Screen-level pre-events only. Never intercept opening/closing or another screen.
    @SubscribeEvent public static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "key-press")) event.setCanceled(true);
    }
    @SubscribeEvent public static void keyReleased(ScreenEvent.KeyReleased.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "key-release")) event.setCanceled(true);
    }
    @SubscribeEvent public static void characterTyped(ScreenEvent.CharacterTyped.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "character")) event.setCanceled(true);
    }
    @SubscribeEvent public static void mousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "mouse-press")) event.setCanceled(true);
    }
    @SubscribeEvent public static void mouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "mouse-release")) event.setCanceled(true);
    }
    @SubscribeEvent public static void mouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "mouse-drag")) event.setCanceled(true);
    }
    @SubscribeEvent public static void mouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (PonderPlaybackProbe.isolateInput(event.getScreen(), "mouse-scroll")) event.setCanceled(true);
    }
}
