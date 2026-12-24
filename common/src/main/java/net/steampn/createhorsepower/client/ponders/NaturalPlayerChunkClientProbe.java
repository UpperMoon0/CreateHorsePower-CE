package net.steampn.createhorsepower.client.ponders;

import net.minecraft.client.Minecraft;
import java.nio.file.Files;
import java.nio.file.Path;

/** Exit only a marked isolated natural-player test client after its server result. */
public final class NaturalPlayerChunkClientProbe {
    private static final String DIRECTORY = System.getenv("CHP_NATURAL_PLAYER_CHUNKS_DIR");
    private NaturalPlayerChunkClientProbe() {}

    public static void tick() {
        if (DIRECTORY == null || DIRECTORY.isBlank()) return;
        var client = Minecraft.getInstance();
        Path run = Path.of(DIRECTORY).toAbsolutePath().normalize();
        if (!run.equals(client.gameDirectory.toPath().toAbsolutePath().normalize())
                || !Files.isRegularFile(run.resolve(".chp-isolated-natural-player-probe"))) return;
        if (Files.isRegularFile(run.resolve("natural-player-chunks.properties"))) client.stop();
    }
}
