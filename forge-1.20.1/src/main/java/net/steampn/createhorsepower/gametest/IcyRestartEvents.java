package net.steampn.createhorsepower.gametest;

import net.steampn.createhorsepower.compat.IcyRestartProbe;
import net.steampn.createhorsepower.compat.NaturalPlayerChunkProbe;
import net.steampn.createhorsepower.compat.BionicsRestartProbe;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "createhorsepower")
public final class IcyRestartEvents {
    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            if (NaturalPlayerChunkProbe.enabled()) NaturalPlayerChunkProbe.tick(event.getServer());
            else if (BionicsRestartProbe.enabled()) BionicsRestartProbe.tick(event.getServer());
            else IcyRestartProbe.tick(event.getServer());
        }
    }
}
