package net.steampn.createhorsepower.blocks.crank;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GinHitboxesTest {
    @Test void eachAttachmentHasDistinctPresentationAndOnlyYokeIsRigid() {
        var lead=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.VANILLA_LEASH);
        var harness=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.HARNESS);
        var yoke=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.YOKE);
        var virtual=GinAttachmentAppearance.of(net.steampn.createhorsepower.content.attachment.AttachmentMode.VIRTUAL_TETHER);
        assertEquals(0,lead.leatherTraces()); assertFalse(lead.rigidYoke());
        assertEquals(2,harness.leatherTraces()); assertFalse(harness.rigidYoke());
        assertEquals(2,yoke.leatherTraces()); assertTrue(yoke.rigidYoke());
        assertTrue(harness.traceWidth()<yoke.traceWidth());
        assertEquals(1,virtual.leatherTraces()); assertFalse(virtual.rigidYoke());
    }

    @Test void vanillaLeadAnchorUsesExactQuantizedSweepTips() {
        BlockPos pos=new BlockPos(7,20,-5);
        Vec3 origin=Vec3.atBottomCenterOf(pos);
        double angle=.73, radius=Math.round(4.53f*16)/16.0;
        for(int i=0;i<4;i++) {
            Vec3 tip=GinAttachmentAppearance.leadAnchor(pos,4.53f,angle,i);
            double direction=angle+i*Math.PI/2;
            assertEquals(origin.x+radius*Math.cos(direction),tip.x,1e-7);
            assertEquals(origin.y+47/16.0,tip.y,1e-7);
            assertEquals(origin.z+radius*Math.sin(direction),tip.z,1e-7);
        }
    }

    @Test void reservedBaseCellsPartitionTheAuthoredModelExactly() {
        var combined = Shapes.empty();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            var cell = GinHitboxes.baseCell(x, z);
            assertFalse(cell.isEmpty());
            assertTrue(cell.bounds().minX >= 0 && cell.bounds().maxX <= 1
                    && cell.bounds().minZ >= 0 && cell.bounds().maxZ <= 1);
            combined = Shapes.or(combined, cell.move(x, 0, z));
        }
        assertFalse(Shapes.joinIsNotEmpty(combined, GinHitboxes.BASE, BooleanOp.NOT_SAME));
    }
    @Test void sideOnTipAndBeamArePickedWithoutControllerCell() {
        for(int radius=48;radius<=96;radius+=4) {
            var geometry=GinHitboxes.build(radius,0,15);
            double x=radius/16d-.3+.5;
            var hit=geometry.clip(new Vec3(x,3.3,-2),new Vec3(x,3.3,2),BlockPos.ZERO);
            assertNotNull(hit,"outer beam/tip at radius "+radius);
            assertEquals(BlockPos.ZERO,hit.getBlockPos());
            assertTrue(hit.getLocation().x>2.5);
            assertNull(geometry.clip(new Vec3(2,3.3,1.7),new Vec3(3,3.3,1.7),BlockPos.ZERO));
        }
    }

    @Test void rotatedCrossAndYokesFollowWorkerAngle() {
        var geometry=GinHitboxes.build(96,Math.PI/4,1);
        double diagonal=6/Math.sqrt(2)+.5;
        assertNotNull(geometry.clip(new Vec3(diagonal,3.3,diagonal-1),
                new Vec3(diagonal,3.3,diagonal+1),BlockPos.ZERO));
        assertNull(geometry.clip(new Vec3(5,3.3,-1),new Vec3(5,3.3,1.5),BlockPos.ZERO));
        // Yoke is present only at its loaded sweep. Flexible traces are not solid.
        var occupied=GinHitboxes.build(72,0,1);
        var empty=GinHitboxes.build(72,0,0);
        assertNotNull(occupied.clip(new Vec3(5,2.78,-1),new Vec3(5,2.78,2),BlockPos.ZERO));
        assertNull(empty.clip(new Vec3(5,2.78,-1),new Vec3(5,2.78,2),BlockPos.ZERO));
    }

    @Test void outlineIsOneExactRotatedCuboidNotVoxelStairSteps() {
        double angle=Math.PI/4;
        var geometry=GinHitboxes.build(72,angle,15);
        Vec3 origin=new Vec3(.5,0,.5),radial=new Vec3(Math.cos(angle),0,Math.sin(angle)),side=new Vec3(-radial.z,0,radial.x);
        Vec3 at=origin.add(radial.scale(3.5)).add(0,3.3,0);
        int index=geometry.selectionIndex(at.add(side.scale(2)),at.subtract(side.scale(2)),BlockPos.ZERO);
        assertTrue(index>=0);
        var box=geometry.selectionBox(index);
        assertNotNull(box);
        assertEquals(1,box.axisX().length(),1e-7);
        assertEquals(0,box.axisX().dot(box.axisZ()),1e-7);
        assertTrue(Math.abs(box.axisX().x)>.1 && Math.abs(box.axisX().z)>.1);
        assertEquals(2*box.halfExtents().x,box.corner(0).distanceTo(box.corner(1)),1e-7);
        assertEquals(2*box.halfExtents().y,box.corner(0).distanceTo(box.corner(2)),1e-7);
        assertEquals(2*box.halfExtents().z,box.corner(0).distanceTo(box.corner(4)),1e-7);
        assertEquals(8,java.util.stream.IntStream.range(0,8).mapToObj(box::corner).distinct().count());
        var rotated = box.orientation().transform(new org.joml.Vector3f(1,0,0));
        assertEquals(box.axisX().x,rotated.x,1e-6);
        assertEquals(box.axisX().y,rotated.y,1e-6);
        assertEquals(box.axisX().z,rotated.z,1e-6);
        // Same part index at a different frame angle tracks the visual rotation.
        var next=GinHitboxes.build(72,angle+.1,15).selectionBox(index);
        assertNotNull(next);
        assertTrue(next.axisX().distanceTo(box.axisX())>.05);
    }

    @Test void collisionVoxelsContainRigidPartsAndNotWalkingRingOrEmptyGaps() {
        var geometry=GinHitboxes.build(72,0,15);
        var shape=geometry.shape();
        assertTrue(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(3,3.2,.42,3.2,3.35,.6)),BooleanOp.AND));
        assertFalse(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(3,3.2,1.5,3.2,3.35,1.7)),BooleanOp.AND));
        assertFalse(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(4.5,0,.2,5.5,1.8,.8)),BooleanOp.AND));
        assertTrue(Shapes.joinIsNotEmpty(shape,Shapes.create(new AABB(.35,2.2,.35,.65,2.4,.65)),BooleanOp.AND));
        assertSame(shape,geometry.shape(),"Cache the sparse grid for repeated queries");
        var localOutline=geometry.outline(new Vec3(3.5,3.3,-2),new Vec3(3.5,3.3,2),BlockPos.ZERO);
        assertTrue(localOutline.bounds().minX>2,"Only outline the selected rigid beam");
        assertFalse(geometry.collisions(new AABB(4.5,0,.2,5.5,1.8,.8),BlockPos.ZERO).iterator().hasNext());
    }
    @Test void rotatedCollisionIteratorOnlyReturnsIntersectingVoxelShapes() {
        var geometry=GinHitboxes.build(72,Math.PI/4,0);
        var gap=new AABB(1.38,3.28,2.23,1.42,3.32,2.27);
        var beam=new AABB(2.94,3.28,2.94,3.02,3.32,3.02);
        assertTrue(geometry.intersects(gap,BlockPos.ZERO),"Witness must overlap a cuboid broad-phase bound");
        assertFalse(Shapes.joinIsNotEmpty(geometry.shape(),Shapes.create(gap),BooleanOp.AND));
        assertTrue(geometry.collisions(gap,BlockPos.ZERO).isEmpty(),
                "Empty rotated corner must not produce any native collision");
        assertTrue(Shapes.joinIsNotEmpty(geometry.shape(),Shapes.create(beam),BooleanOp.AND));
        var origin=new BlockPos(30,10,-12);
        var world=beam.move(origin);
        var hits=geometry.collisions(world,origin);
        assertFalse(hits.isEmpty());
        assertTrue(hits.stream().allMatch(shape->Shapes.joinIsNotEmpty(shape,Shapes.create(world),BooleanOp.AND)),
                "Every returned shape must intersect the actual world-space query");
    }

    @Test void mixedAttachmentsPreservePartOrdinalsAndDimensionsAtRenderAngle() {
        var modes=new net.steampn.createhorsepower.content.attachment.AttachmentMode[]{
                net.steampn.createhorsepower.content.attachment.AttachmentMode.VANILLA_LEASH,
                net.steampn.createhorsepower.content.attachment.AttachmentMode.YOKE,
                net.steampn.createhorsepower.content.attachment.AttachmentMode.HARNESS,
                net.steampn.createhorsepower.content.attachment.AttachmentMode.YOKE};
        int mask=0;
        for(int slot=0;slot<4;slot++)if(GinAttachmentAppearance.of(modes[slot]).rigidYoke())mask|=1<<slot;
        assertEquals(0b1010,mask);
        double tickAngle=.23, frameAngle=.58;
        var tick=GinHitboxes.build(72,tickAngle,mask);
        var frame=tick.atAngle(frameAngle);
        assertEquals(mask,frame.rigidYokeMask());
        assertSame(tick,tick.atAngle(tickAngle));
        for(int slot=0;slot<4;slot++) {
            int tickYoke=radialSelection(tick,tickAngle,slot,4.5,2.78);
            int frameYoke=radialSelection(frame,frameAngle,slot,4.5,2.78);
            assertEquals(tickYoke,frameYoke);
            if(GinAttachmentAppearance.of(modes[slot]).rigidYoke()) {
                assertTrue(tickYoke>=0,"Equipped yoke must be selected at slot "+slot);
                assertEquals(tick.selectionBox(tickYoke).halfExtents(),frame.selectionBox(frameYoke).halfExtents());
                assertTrue(frame.selectionBox(frameYoke).center().distanceTo(tick.selectionBox(tickYoke).center())>.1);
            }else assertEquals(-1,tickYoke,"Lead or harness must not produce a phantom rigid yoke at slot "+slot);
            int tickBeam=radialSelection(tick,tickAngle,slot,3.5,3.3);
            int frameBeam=radialSelection(frame,frameAngle,slot,3.5,3.3);
            assertTrue(tickBeam>=0);
            assertEquals(tickBeam,frameBeam,"Earlier attachment must not shift later beam ordinal");
            assertEquals(tick.selectionBox(tickBeam).halfExtents(),frame.selectionBox(frameBeam).halfExtents());
        }
    }

    private static int radialSelection(GinHitboxes.Geometry geometry,double angle,int slot,double radius,double height) {
        double direction=angle+slot*Math.PI/2;
        Vec3 at=new Vec3(.5+radius*Math.cos(direction),height,.5+radius*Math.sin(direction));
        Vec3 side=new Vec3(-Math.sin(direction),0,Math.cos(direction));
        return geometry.selectionIndex(at.subtract(side.scale(.8)),at.add(side.scale(.8)),BlockPos.ZERO);
    }
}
