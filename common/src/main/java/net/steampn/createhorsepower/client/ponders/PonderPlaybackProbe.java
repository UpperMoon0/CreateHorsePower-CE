package net.steampn.createhorsepower.client.ponders;

import com.mojang.logging.LogUtils;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.steampn.createhorsepower.registry.BlockRegister;

/** Opt-in actual UI playback witness. No production behavior when disabled. */
public final class PonderPlaybackProbe {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getenv("CHP_PONDER_PLAYBACK"));
    private static int sceneIndex;
    private static int elapsed;
    private static int renderedFrames;
    private static PonderUI screen;

    private PonderPlaybackProbe() {}

    public static void rendered(Screen rendered) {
        if (ENABLED && screen != null && rendered == screen) renderedFrames++;
    }

    public static void tick() {
        if (!ENABLED || sceneIndex >= 2) return;
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return;
        var component = sceneIndex == 0 ? BlockRegister.HORSE_CRANK.getId() : BlockRegister.HORSE_GIN.getId();
        if (screen == null) {
            if (client.screen != null) return;
            if (!PonderIndex.getSceneAccess().doScenesExistForId(component)) {
                throw new IllegalStateException("Unregistered Ponder component " + component);
            }
            if (PonderIndex.streamPlugins().noneMatch(plugin -> plugin instanceof HorseCrankPonderPlugin)) {
                throw new IllegalStateException("Horse Power Ponder plugin not registered");
            }
            screen = PonderUI.of(component);
            elapsed = 0;
            renderedFrames = 0;
            client.setScreen(screen);
            return;
        }
        if (client.screen != screen) throw new IllegalStateException("Ponder playback screen was interrupted");
        var scene = screen.getActiveScene();
        if (!scene.getId().equals(component)) {
            throw new IllegalStateException("Wrong Ponder story for " + component + ": " + scene.getId());
        }
        if (++elapsed > 12000) throw new IllegalStateException("Ponder playback timed out " + component);
        if (!scene.isFinished() || scene.getSceneProgress() < 0.99f) return;
        if (renderedFrames < 2 || scene.getTotalTime() <= 0) {
            throw new IllegalStateException("Ponder playback did not render a real timed story " + component);
        }
        LogUtils.getLogger().info("CHP_PONDER_PLAYBACK_PASS {} frames={} ticks={}", component, renderedFrames, elapsed);
        client.setScreen(null);
        screen = null;
        sceneIndex++;
        if (sceneIndex == 2) {
            LogUtils.getLogger().info("CHP_PONDER_PLAYBACK_SUITE_PASS");
        }
    }
}
