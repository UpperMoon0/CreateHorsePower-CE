package net.steampn.createhorsepower.client.ponders;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.simibubi.create.AllItems;
import net.steampn.createhorsepower.client.outline.GinSelectionOutline;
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
        if (Files.isRegularFile(run.resolve("natural-player-chunks.properties"))) {client.stop();return;}
        if(client.player==null||client.level==null||client.gameMode==null)return;
        for(String action:new String[]{"reject","use","break"}) {
            Path request=run.resolve("gin-client-"+action+".request"),sent=run.resolve("gin-client-"+action+".sent");
            if(!Files.isRegularFile(request)||Files.exists(sent))continue;
            try {
                String[] values=Files.readString(request).trim().split(" ");
                BlockPos owner=new BlockPos(Integer.parseInt(values[0]),Integer.parseInt(values[1]),Integer.parseInt(values[2]));
                Vec3 target=new Vec3(Double.parseDouble(values[3]),Double.parseDouble(values[4]),Double.parseDouble(values[5]));
                Vec3 eye=client.player.getEyePosition();
                if(eye.distanceTo(target)>4||eye.distanceTo(Vec3.atCenterOf(owner))<6)continue;
                if(action.equals("break")&&!client.player.getMainHandItem().isEmpty())continue;
                if(!action.equals("break")&&!AllItems.WRENCH.isIn(client.player.getMainHandItem()))continue;
                Vec3 delta=target.subtract(eye);Vec3 end=target.add(delta.normalize().scale(.1));
                var hit=client.level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,client.player));
                if(action.equals("reject")) {
                    if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(owner))continue;
                    // Use the ordinary client game mode packet path even for
                    // the invalid claim; the server must reject its empty gap.
                    client.gameMode.useItemOn(client.player,InteractionHand.MAIN_HAND,
                            new BlockHitResult(target,Direction.WEST,owner,false));
                }else{
                    if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(owner))continue;
                    if(action.equals("use")) {
                        // Witness the actual loader highlight event on a real,
                        // distant selected part, not a synthetic wireframe.
                        var box=GinSelectionOutline.renderedFor(owner);
                        if(box==null||Math.hypot(box.center().x-.5,box.center().z-.5)<2.5)continue;
                        Path shot=run.resolve("gin-oriented-outline.png");
                        try(var frame=net.minecraft.client.Screenshot.takeScreenshot(client.getMainRenderTarget())){
                            frame.writeToFile(shot);
                        }
                        Files.writeString(run.resolve("gin-oriented-outline.txt"),
                                "owner="+owner+" edges=12 center="+box.center()+" half="+box.halfExtents()
                                        +" x="+box.axisX()+" y="+box.axisY()+" z="+box.axisZ());
                        client.gameMode.useItemOn(client.player,InteractionHand.MAIN_HAND,hit);
                    }
                    else client.gameMode.startDestroyBlock(owner,hit.getDirection());
                }
                Files.writeString(sent,"client sent "+action+"; eye="+eye+" hit="+hit.getLocation());
            }catch(Exception error){throw new IllegalStateException("Gin hitbox packet acceptance",error);}
        }
    }
}
