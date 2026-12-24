package net.steampn.createhorsepower.client.ponders;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.phys.Vec3;
import net.steampn.createhorsepower.blocks.crank.AbstractHorseCrankBlockEntity;
import net.steampn.createhorsepower.blocks.crank.GinAttachmentAppearance;
import net.steampn.createhorsepower.registry.BlockRegister;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Opt-in actual UI playback witness. No production behavior when disabled. */
public final class PonderPlaybackProbe {
    private static final boolean ENABLED = Boolean.parseBoolean(System.getenv("CHP_PONDER_PLAYBACK"));
    private static final boolean AUTOMATED = Boolean.parseBoolean(System.getenv("CHP_PONDER_AUTOMATED"));
    private static final boolean CRANK_ONLY = Boolean.parseBoolean(System.getenv("CHP_PONDER_CRANK_ONLY"));
    private static int sceneIndex, elapsed, renderedFrames;
    private static int isolatedInputs;
    private static String lastIsolatedInput;
    private static PonderUI screen, yokeEntryScreen;
    private static int yokeEntryFrames;
    private static boolean equipmentRoutesChecked, yokeEntryRendered;
    private static final Map<UUID, GaitSample> samples = new HashMap<>();
    private static final Map<String,Integer> walkingSamples = new HashMap<>();
    private static final Map<String,Integer> directionSamples = new HashMap<>();
    private static SpindleFrame spindleFrame;
    private record SpindleFrame(int tick, float rpm, double worldAngle) {}
    private static final Set<String> stoppedTypes = new HashSet<>();
    private static final Set<String> screenshots = new HashSet<>();
    private static final Set<String> readyStages = new HashSet<>();
    private static int maxGinWorkers, leadArmSamples, crankLeadSamples, crankHarnessSamples;
    private static final Map<Integer,GinAttachmentAppearance> renderedEquipment = new HashMap<>();
    private static boolean ginStopped, ginResumed, ginRelease, ginRedstoneStopped, ginRedstoneResumed;
    private static record GaitSample(int tick, Vec3 location, float phase, float left, float right, SpindleFrame spindle) {}
    private PonderPlaybackProbe() {}

    /** Called inside the real block-entity render, while Ponder's render time is active. */
    public static void spindleRendered(AbstractHorseCrankBlockEntity hub) {
        if (!ENABLED || !AUTOMATED || screen==null || hub.getLevel()!=screen.getActiveScene().getWorld()) return;
        var scene=screen.getActiveScene();
        var expected=sceneIndex==0?HorseCrankBaseScene.CRANK_HUB:HorseCrankBaseScene.GIN_HUB;
        if (!hub.getBlockPos().equals(expected)) return;
        float renderedAngle=com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer.getAngleForBe(hub,expected,net.minecraft.core.Direction.Axis.Y);
        var vector=com.mojang.math.Axis.YP.rotation(renderedAngle).transform(new org.joml.Vector3f(1,0,0));
        spindleFrame=new SpindleFrame(scene.getCurrentTime(),hub.getSpeed(),Math.atan2(vector.z(),vector.x()));
    }

    public static void crankLeadRendered(AbstractHorseCrankBlockEntity crank, Mob worker, Vec3 nativeEndpoint) {
        if (!ENABLED || !AUTOMATED || screen == null || sceneIndex != 0 || crank.getLevel() != screen.getActiveScene().getWorld()) return;
        if (!(worker instanceof Horse) || nativeEndpoint.distanceTo(Vec3.atBottomCenterOf(crank.getBlockPos()))>2)
            throw new IllegalStateException("Crank's native lead endpoint was not preserved");
        crankLeadSamples++;
    }

    public static void crankHarnessRendered(AbstractHorseCrankBlockEntity crank, Mob worker, GinAttachmentAppearance appearance) {
        if (!ENABLED || !AUTOMATED || screen == null || sceneIndex != 0 || crank.getLevel() != screen.getActiveScene().getWorld()) return;
        if (!(worker instanceof Cow) || appearance!=GinAttachmentAppearance.HARNESS || worker.getLeashHolder()!=null)
            throw new IllegalStateException("Crank custom harness is not distinct from vanilla lead");
        crankHarnessSamples++;
    }

    public static void ginLeadRendered(AbstractHorseCrankBlockEntity hub, Mob worker, int slot, Vec3 tip, double angle) {
        if (!ENABLED || !AUTOMATED || screen == null || sceneIndex != 1 || hub.getLevel() != screen.getActiveScene().getWorld()) return;
        Vec3 offset = tip.subtract(Vec3.atBottomCenterOf(hub.getBlockPos()));
        double radial = Math.round(hub.sweepRadius()*16)/16.0;
        double direction = angle + slot*Math.PI/2;
        if (worker.getLeashHolder() == null || Math.abs(offset.y - 47.0/16)>1e-6
                || Math.abs(offset.x-radial*Math.cos(direction))>1e-6 || Math.abs(offset.z-radial*Math.sin(direction))>1e-6)
            throw new IllegalStateException("Vanilla Gin lead endpoint does not match real rendered sweep");
        leadArmSamples++;
    }

    public static void ginEquipmentRendered(AbstractHorseCrankBlockEntity hub, int slot, GinAttachmentAppearance appearance) {
        if (!ENABLED || !AUTOMATED || screen == null || sceneIndex != 1 || hub.getLevel() != screen.getActiveScene().getWorld()) return;
        renderedEquipment.put(slot, appearance);
    }

    private static void requireCaption(String key, String expected) {
        String actual = net.minecraft.network.chat.Component.translatable("createhorsepower.ponder."+key).getString();
        if (!expected.equals(actual) || !expected.equals(String.format(java.util.Locale.ROOT, actual))) throw new IllegalStateException("Stale or invalid localized Ponder caption "+key+": "+actual);
    }

    /** Story marks the representative frame interval after an instruction/overlay settles. */
    static void stageReady(PonderScene current,String... stage) {
        if (ENABLED && AUTOMATED && screen!=null && current==screen.getActiveScene())
            java.util.Collections.addAll(readyStages,stage);
    }

    public static void rendered(Screen rendered) {
        if (ENABLED && AUTOMATED && CRANK_ONLY && yokeEntryScreen!=null && rendered==yokeEntryScreen) {
            if (++yokeEntryFrames>=3) {
                readyStages.add("item_yoke_ponder");
                capture(Minecraft.getInstance(),"item_yoke_ponder");
            }
            return;
        }
        if (!ENABLED || screen == null || rendered != screen) return;
        renderedFrames++;
        if (!AUTOMATED) return;
        var client = Minecraft.getInstance();
        var scene = screen.getActiveScene();
        if (CRANK_ONLY && sceneIndex==0) {
            readyStages.add("item_harness_ponder");
            capture(client,"item_harness_ponder");
        }
        if (sceneIndex==0 && readyStages.contains("horse_crank_harness_released")) {
            var machine=scene.getWorld().getBlockEntity(HorseCrankBaseScene.CRANK_HUB);
            if (!(machine instanceof AbstractHorseCrankBlockEntity crank)
                    || (PonderSweepPreview.get(crank)!=null && PonderSweepPreview.get(crank).worker(0)!=null))
                throw new IllegalStateException("Crank release must remove the visible harness");
            capture(client,"horse_crank_harness_released");
        }
        capture(client,"horse_crank_harness_selection");
        capture(client,"horse_gin_harness_selection");
        capture(client,"horse_gin_yoke_selection");
        scene.forEachWorldEntity(Mob.class, mob -> observeGait(client, scene, mob));
        if (sceneIndex == 0) {
            if (walkingSamples.getOrDefault("horse",0) >= 6) {
                capture(client,"horse_crank_horse");
                capture(client,"horse_crank");
            }
            if (walkingSamples.getOrDefault("cow",0) >= 6) capture(client,"horse_crank_cow");
            if (stoppedTypes.contains("cow")) capture(client,"horse_crank_stopped");
        } else {
            observeGin(client,scene);
        }
    }

    /** Test-only mapped model-limb introspection after the real scene framebuffer has rendered. */
    private static float leg(Object model, String name) {
        for (Class<?> type = model.getClass(); type != null; type = type.getSuperclass()) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                return ((ModelPart)field.get(model)).xRot;
            } catch (NoSuchFieldException ignored) {
                // Cow's quadruped leg fields live in its superclass.
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Cannot inspect rendered Ponder limb " + name, ex);
            }
        }
        throw new IllegalStateException("Renderer model lacks mapped limb " + name + " on " + model.getClass());
    }

    private static void observeGait(Minecraft client, PonderScene scene, Mob mob) {
        String type = mob instanceof Horse ? "horse" : mob instanceof Cow ? "cow" : null;
        if (type == null || !mob.isAlive()) return;
        var renderer = client.getEntityRenderDispatcher().getRenderer(mob);
        if (!(renderer instanceof LivingEntityRenderer<?,?> living)) throw new IllegalStateException("Missing animal renderer");
        var model = living.getModel();
        float left = leg(model,"leftHindLeg"), right = leg(model,"rightHindLeg");
        var newSample = new GaitSample(scene.getCurrentTime(),mob.position(),mob.walkAnimation.position(),left,right,spindleFrame);
        var old = samples.get(mob.getUUID());
        if (old != null && old.tick() == newSample.tick()) return; // Frames are not scene ticks.
        samples.put(mob.getUUID(),newSample);
        if (old == null) return;
        double distance = old.location().distanceTo(newSample.location());
        float phaseAdvance = Math.abs(newSample.phase()-old.phase());
        float poseChange = Math.abs(left-old.left()) + Math.abs(right-old.right());
        if (distance > .015 && phaseAdvance > .01 && mob.walkAnimation.speed() > .05f
                && poseChange > .003f && Math.abs(left-right) > .003f) {
            walkingSamples.merge(type,1,Integer::sum);
            observeDirection(scene,type,old,newSample);
        }
        if (walkingSamples.getOrDefault(type,0)>=6 && distance < .001 && mob.walkAnimation.speed() < .05f) {
            stoppedTypes.add(type);
        }
    }

    private static void observeDirection(PonderScene scene,String type,GaitSample old,GaitSample now) {
        var previous=old.spindle(); var current=now.spindle();
        if (previous==null || current==null || previous.tick()!=old.tick() || current.tick()!=now.tick()
                || previous.rpm()!=current.rpm() || Math.abs(current.rpm())<.001f) return;
        Vec3 center=Vec3.atBottomCenterOf(sceneIndex==0?HorseCrankBaseScene.CRANK_HUB:HorseCrankBaseScene.GIN_HUB);
        Vec3 a=old.location().subtract(center), b=now.location().subtract(center);
        double workerDelta=Math.atan2(a.x*b.z-a.z*b.x,a.x*b.x+a.z*b.z);
        double shaftDelta=net.steampn.createhorsepower.blocks.crank.WorkerOrbitMovement.normalizeAngle(current.worldAngle()-previous.worldAngle());
        if (Math.abs(workerDelta)<.001 || Math.abs(shaftDelta)<.0001 || Math.abs(shaftDelta)>.8) return;
        if (workerDelta*shaftDelta<=0 || workerDelta*current.rpm()>=0) {
            throw new IllegalStateException("Rendered spindle and worker rotate oppositely: rpm="+current.rpm()+" worker="+workerDelta+" shaft="+shaftDelta);
        }
        directionSamples.merge(type,1,Integer::sum);
    }

    private static void observeGin(Minecraft client, PonderScene scene) {
        capture(client,"horse_gin_foundation");
        var world = scene.getWorld();
        if (!(world.getBlockEntity(HorseCrankBaseScene.GIN_HUB) instanceof AbstractHorseCrankBlockEntity hub)) return;
        var preview = PonderSweepPreview.get(hub);
        if (preview == null) return;
        int occupied = 0;
        boolean settled = true;
        double anchor = preview.angle(hub,1);
        Vec3 center = Vec3.atBottomCenterOf(hub.getBlockPos());
        for (int slot=0;slot<4;slot++) {
            Mob worker = preview.worker(slot);
            if (worker == null) continue;
            occupied++;
            Vec3 relative=worker.position().subtract(center);
            double error=Math.atan2(relative.z,relative.x)-slot*Math.PI/2-anchor;
            if (Math.abs(Math.atan2(Math.sin(error),Math.cos(error)))>.05
                    || Math.abs(Math.hypot(relative.x,relative.z)-4.5)>.05) {
                throw new IllegalStateException("Rendered Gin sweep lost its real Ponder worker endpoint");
            }
            settled &= worker.walkAnimation.speed() < .05f;
        }
        maxGinWorkers=Math.max(maxGinWorkers,occupied);
        if (!(world.getBlockEntity(HorseCrankBaseScene.GIN_HUB.below()) instanceof KineticBlockEntity shaft)) return;
        boolean rotating = Math.abs(shaft.getSpeed()) > .001f;
        if (!(world.getBlockEntity(new net.minecraft.core.BlockPos(10,0,HorseCrankBaseScene.GIN_HUB.getZ()))
                instanceof com.simibubi.create.content.kinetics.gauge.SpeedGaugeBlockEntity gauge)) return;
        if (occupied==4 && (Math.abs(gauge.getSpeed()-shaft.getSpeed())>.001f
                || rotating != (gauge.dialTarget>0))) throw new IllegalStateException("Ponder output speedometer does not follow the real transmission");
        boolean powered = world.getBlockState(HorseCrankBaseScene.GIN_HUB.north(2)).is(net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK);
        if (occupied==4 && rotating && walkingSamples.getOrDefault("horse",0)>=6 && walkingSamples.getOrDefault("cow",0)>=6) {
            capture(client,"horse_gin");
            capture(client,"horse_gin_full_team");
            if (ginStopped) {
                ginResumed=true;
                capture(client,"horse_gin_resumed");
                if (powered && ginRedstoneStopped) { ginRedstoneResumed=true; capture(client,"horse_gin_redstone_resumed"); }
            }
        }
        if (occupied==4 && maxGinWorkers==4 && !rotating && settled) {
            ginStopped=true;
            capture(client,"horse_gin_stopped");
            if (powered) { ginRedstoneStopped=true; capture(client,"horse_gin_redstone_stopped"); }
        }
        if (maxGinWorkers==4 && ginResumed && occupied==3 && rotating) {
            ginRelease=true;
            capture(client,"horse_gin_released");
        }
    }

    private static void capture(Minecraft client,String name) {
        if (!readyStages.contains(name) || !screenshots.add(name)) return;
        switch (name) {
            case "horse_crank_harness_selection" -> requireCaption("horse_crank.text_5", HorseCrankBaseScene.CRANK_HARNESS_TEXT);
            case "horse_gin_harness_selection" -> requireCaption("horse_gin.text_7", HorseCrankBaseScene.GIN_HARNESS_TEXT);
            case "horse_gin_yoke_selection" -> requireCaption("horse_gin.text_8", HorseCrankBaseScene.GIN_YOKE_TEXT);
        }
        var output=client.gameDirectory.toPath().resolve("chp-ponder-evidence");
        try {
            java.nio.file.Files.createDirectories(output);
            try (var frame=net.minecraft.client.Screenshot.takeScreenshot(client.getMainRenderTarget())) {
                frame.writeToFile(output.resolve(name+".png"));
            }
        } catch(java.io.IOException ex) {
            throw new IllegalStateException("Unable to preserve real Ponder framebuffer evidence",ex);
        }
    }

    /** Prevent incidental input only on the probe-owned Ponder screen of an isolated automated client. */
    public static boolean isolateInput(Screen candidate, String kind) {
        if (!ENABLED || !AUTOMATED || screen==null || candidate!=screen) return false;
        Minecraft client=Minecraft.getInstance();
        if (client.screen!=screen || !client.gameDirectory.toPath().resolve(".chp-isolated-ponder-probe").toFile().isFile()) return false;
        isolatedInputs++;
        lastIsolatedInput=kind;
        return true;
    }

    private static IllegalStateException interrupted(Screen actual) {
        var scene=screen.getActiveScene();
        return new IllegalStateException("Ponder playback screen was interrupted: actual="
                +(actual==null?"<none>":actual.getClass().getName())+", expected="+screen.getClass().getName()
                +", scene="+(scene==null?"<none>":scene.getId())+", progress="+(scene==null?-1:scene.getSceneProgress())
                +", elapsed="+elapsed+", isolatedInputs="+isolatedInputs+", lastIsolatedInput="+lastIsolatedInput);
    }

    public static void tick() {
        if (!ENABLED || sceneIndex >= (CRANK_ONLY ? 1 : 2)) return;
        Minecraft client = Minecraft.getInstance();
        if (AUTOMATED && !client.gameDirectory.toPath().resolve(".chp-isolated-ponder-probe").toFile().isFile()) {
            throw new IllegalStateException("Automated Ponder probe requires a dedicated isolated run directory");
        }
        if (screen!=null && client.screen!=screen) throw interrupted(client.screen);
        if (client.level == null || client.player == null) return;
        if (AUTOMATED && CRANK_ONLY && !yokeEntryRendered) {
            if (!equipmentRoutesChecked) {
                if (client.screen != null) return;
                var routes=PonderIndex.getSceneAccess();
                var harness=routes.compile(BlockRegister.HARNESS.getId()).stream().map(PonderScene::getId).toList();
                var yoke=routes.compile(BlockRegister.YOKE.getId()).stream().map(PonderScene::getId).toList();
                if (harness.size()!=2 || !new HashSet<>(harness).equals(Set.of(BlockRegister.HORSE_CRANK.getId(), BlockRegister.HORSE_GIN.getId()))
                        || !yoke.equals(java.util.List.of(BlockRegister.HORSE_GIN.getId())))
                    throw new IllegalStateException("Equipment Ponder routes missing: harness="+harness+", yoke="+yoke);
                requireCaption("horse_gin.text_7", HorseCrankBaseScene.GIN_HARNESS_TEXT);
                yokeEntryScreen=PonderUI.of(new net.minecraft.world.item.ItemStack(BlockRegister.YOKE.get()));
                client.setScreen(yokeEntryScreen);
                equipmentRoutesChecked=true;
                return;
            }
            if (client.screen!=yokeEntryScreen) throw new IllegalStateException("Yoke item entry was interrupted");
            if (!BlockRegister.HORSE_GIN.getId().equals(yokeEntryScreen.getActiveScene().getId()))
                throw new IllegalStateException("Yoke opened the wrong Ponder");
            if (yokeEntryFrames>=3) {
                LogUtils.getLogger().info("CHP_PONDER_EQUIPMENT_ROUTES_PASS harness=crank,gin yoke=gin");
                client.setScreen(null);
                yokeEntryScreen=null;
                yokeEntryRendered=true;
            }
            return;
        }
        var component = sceneIndex == 0 ? BlockRegister.HORSE_CRANK.getId() : BlockRegister.HORSE_GIN.getId();
        if (screen == null) {
            if (client.screen != null) return;
            if (!PonderIndex.getSceneAccess().doScenesExistForId(component)) throw new IllegalStateException("Unregistered Ponder component " + component);
            if (PonderIndex.streamPlugins().noneMatch(plugin -> plugin instanceof HorseCrankPonderPlugin)) throw new IllegalStateException("Horse Power Ponder plugin not registered");
            screen=CRANK_ONLY && AUTOMATED ? PonderUI.of(new net.minecraft.world.item.ItemStack(BlockRegister.HARNESS.get())) : PonderUI.of(component);
            elapsed=renderedFrames=maxGinWorkers=isolatedInputs=leadArmSamples=crankLeadSamples=crankHarnessSamples=0; renderedEquipment.clear();
            lastIsolatedInput=null;
            ginStopped=ginResumed=ginRelease=ginRedstoneStopped=ginRedstoneResumed=false;
            samples.clear();walkingSamples.clear();directionSamples.clear();spindleFrame=null;stoppedTypes.clear();screenshots.clear();readyStages.clear();
            client.setScreen(screen);
            return;
        }
        var scene=screen.getActiveScene();
        if (!scene.getId().equals(component)) throw new IllegalStateException("Wrong Ponder story for " + component + ": " + scene.getId());
        if (++elapsed>12000) throw new IllegalStateException("Ponder playback timed out " + component);
        if (!scene.isFinished() || scene.getSceneProgress()<.99f) return;
        if (renderedFrames<2 || scene.getTotalTime()<=0) throw new IllegalStateException("Ponder did not render a timed story " + component);
        if (AUTOMATED) {
            if (walkingSamples.getOrDefault("horse",0)<6 || walkingSamples.getOrDefault("cow",0)<6) {
                throw new IllegalStateException("Ponder must render changing leg poses, gait phase and positions of horse and cow: " + walkingSamples);
            }
            if (directionSamples.getOrDefault("horse",0)<6 || directionSamples.getOrDefault("cow",0)<6)
                throw new IllegalStateException("Actual rendered spindle direction must agree with both walking animal types: "+directionSamples);
            LogUtils.getLogger().info("CHP_PONDER_DIRECTION_PASS {} samples={}",component,directionSamples);
            if (sceneIndex==0) {
                if (!stoppedTypes.contains("cow") || crankLeadSamples<6 || crankHarnessSamples<6 || !screenshots.contains("horse_crank_harness_released"))
                    throw new IllegalStateException("Crank stopped gait or attachment missing: lead="+crankLeadSamples+", harness="+crankHarnessSamples);
                LogUtils.getLogger().info("CHP_PONDER_CRANK_ATTACHMENT_PASS leadSamples={} harnessSamples={}",crankLeadSamples,crankHarnessSamples);
            }
            if (sceneIndex==1 && (maxGinWorkers!=4 || !ginStopped || !ginResumed || !ginRelease || !ginRedstoneStopped || !ginRedstoneResumed)) {
                throw new IllegalStateException("Gin did not render four aligned workers, stop/resume and individual release");
            }
            if (sceneIndex==1) {
                if (leadArmSamples<6 || renderedEquipment.get(0)!=GinAttachmentAppearance.LEAD
                        || renderedEquipment.get(1)!=GinAttachmentAppearance.HARNESS || renderedEquipment.get(2)!=GinAttachmentAppearance.YOKE
                        || renderedEquipment.get(3)!=GinAttachmentAppearance.HARNESS)
                    throw new IllegalStateException("Missing actual distinct Gin attachment rendering or redirected vanilla rope: "+renderedEquipment+", samples="+leadArmSamples);
                LogUtils.getLogger().info("CHP_PONDER_ATTACHMENT_PASS leadArmSamples={} modes={}",leadArmSamples,renderedEquipment);
            }
            LogUtils.getLogger().info("CHP_PONDER_GAIT_PASS {} horse={} cow={} stopped={} team={} stop={} resume={} release={} redstoneStop={} redstoneResume={}",
                    component,walkingSamples.get("horse"),walkingSamples.get("cow"),stoppedTypes,maxGinWorkers,ginStopped,ginResumed,ginRelease,ginRedstoneStopped,ginRedstoneResumed);
        }
        LogUtils.getLogger().info("CHP_PONDER_PLAYBACK_PASS {} frames={} ticks={} isolatedInputs={} lastIsolatedInput={}",component,renderedFrames,elapsed,isolatedInputs,lastIsolatedInput);
        client.setScreen(null);
        screen=null;
        sceneIndex++;
        if (sceneIndex==2 || (CRANK_ONLY && sceneIndex==1)) {
            if (CRANK_ONLY) LogUtils.getLogger().info("CHP_PONDER_CRANK_ONLY_PASS");
            else LogUtils.getLogger().info("CHP_PONDER_PLAYBACK_SUITE_PASS");
            if (AUTOMATED) client.stop();
        }
    }
}
