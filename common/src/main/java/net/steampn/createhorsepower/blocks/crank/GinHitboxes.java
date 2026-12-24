package net.steampn.createhorsepower.blocks.crank;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Rigid Gin geometry from the same model cuboids and assembly transforms as the renderer.
 * Selection intersects the oriented cuboids exactly; vanilla collision uses a conservative
 * 1/16-block voxel approximation. Flexible worker traces, like vanilla leads, are non-solid. */
public final class GinHitboxes {
    public static final int MAX_RADIUS_PIXELS = 96;
    public static final double MAX_EXTENT = 7;
    private static final double EPS = 1e-7;
    private static final int RESOLUTION = 16;
    private static final int TIP_MOUNT_Y = 50, YOKE_MOUNT_Y = 47;
    private static final Vec3 CENTER = new Vec3(.5, 0, .5);
    private static final Map<String, List<ModelBox>> MODELS = loadModels();
    public static final VoxelShape BASE = baseShape();
    private static final VoxelShape[][] BASE_CELLS = baseCells();
    private static final Geometry EMPTY = build(72, 0, 0);

    private static VoxelShape[][] baseCells() {
        VoxelShape[][] cells = new VoxelShape[3][3];
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            cells[x + 1][z + 1] = Shapes.join(BASE, Shapes.box(x, 0, z, x + 1, 1, z + 1),
                    net.minecraft.world.phys.shapes.BooleanOp.AND).move(-x, 0, -z).optimize();
        return cells;
    }

    public static VoxelShape baseCell(int x, int z) { return BASE_CELLS[x + 1][z + 1]; }

    private GinHitboxes() {}

    private record ModelBox(Vec3 from, Vec3 to) {}
    private record Pose(Vec3 origin, Vec3 x, Vec3 y, Vec3 z) {
        static Pose identity() {
            return new Pose(Vec3.ZERO, new Vec3(1,0,0), new Vec3(0,1,0), new Vec3(0,0,1));
        }
        Vec3 vector(Vec3 v) {
            return x.scale(v.x).add(y.scale(v.y)).add(z.scale(v.z));
        }
        Vec3 point(Vec3 v) { return origin.add(vector(v)); }
        Pose translate(double x, double y, double z) {
            return new Pose(point(new Vec3(x,y,z)), this.x,this.y,this.z);
        }
        Pose rotateY(double radians) {
            double c=Math.cos(radians),s=Math.sin(radians);
            return new Pose(origin,x.scale(c).add(z.scale(s)),y,x.scale(-s).add(z.scale(c)));
        }
        Pose rotateZ(double radians) {
            double c=Math.cos(radians),s=Math.sin(radians);
            return new Pose(origin,x.scale(c).add(y.scale(s)),x.scale(-s).add(y.scale(c)),z);
        }
    }

    private static Map<String,List<ModelBox>> loadModels() {
        Map<String,List<ModelBox>> models = new LinkedHashMap<>();
        for (String name : List.of("block","inner","drum","mast","cap","rim","band","tip","brace","yoke",
                "beam_1","beam_2","beam_4","beam_8","beam_16")) {
            String path = "/assets/createhorsepower/models/block/horse_gin/"+name+".json";
            try (var stream = Objects.requireNonNull(GinHitboxes.class.getResourceAsStream(path), path);
                 var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                List<ModelBox> boxes = new ArrayList<>();
                for (var element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements")) {
                    JsonObject box = element.getAsJsonObject();
                    if (box.has("rotation")) throw new IllegalStateException("Unsupported rigid Gin part rotation: "+path);
                    boxes.add(new ModelBox(vector(box.getAsJsonArray("from")),vector(box.getAsJsonArray("to"))));
                }
                models.put(name,List.copyOf(boxes));
            } catch (Exception ex) {
                throw new IllegalStateException("Cannot load Gin collision model "+path,ex);
            }
        }
        return Map.copyOf(models);
    }
    private static Vec3 vector(JsonArray value) {
        return new Vec3(value.get(0).getAsDouble(),value.get(1).getAsDouble(),value.get(2).getAsDouble());
    }
    private static VoxelShape baseShape() {
        VoxelShape shape=Shapes.empty();
        for (ModelBox box:MODELS.get("block"))
            shape=Shapes.or(shape,Shapes.box(box.from.x/16,box.from.y/16,box.from.z/16,box.to.x/16,box.to.y/16,box.to.z/16));
        return shape;
    }

    /** A rigid oriented cuboid, in block-local coordinates. */
    private record Part(Vec3 center, Vec3 half, Vec3 x, Vec3 y, Vec3 z, AABB bounds) {
        static Part create(ModelBox box, Pose pose) {
            Vec3 center=pose.point(box.from.add(box.to).scale(.5));
            Vec3 half=box.to.subtract(box.from).scale(.5);
            // Pose positions are in model pixels; world collision is in blocks.
            center=center.scale(1.0/16).add(CENTER);
            half=half.scale(1.0/16);
            Vec3 extent=new Vec3(
                    Math.abs(pose.x.x)*half.x+Math.abs(pose.y.x)*half.y+Math.abs(pose.z.x)*half.z,
                    Math.abs(pose.x.y)*half.x+Math.abs(pose.y.y)*half.y+Math.abs(pose.z.y)*half.z,
                    Math.abs(pose.x.z)*half.x+Math.abs(pose.y.z)*half.y+Math.abs(pose.z.z)*half.z);
            return new Part(center,half,pose.x,pose.y,pose.z,new AABB(center.subtract(extent),center.add(extent)));
        }

        Hit clip(Vec3 start, Vec3 end) {
            Vec3 delta=end.subtract(start), relative=start.subtract(center);
            double enter=0, exit=1;
            Vec3 normal=delta.scale(-1);
            Vec3[] axes={x,y,z};
            double[] lengths={half.x,half.y,half.z};
            for(int i=0;i<3;i++) {
                Vec3 axis=axes[i];
                double p=relative.dot(axis), d=delta.dot(axis), h=lengths[i];
                if(Math.abs(d)<EPS) {
                    if(p < -h || p > h) return null;
                    continue;
                }
                double a=(-h-p)/d, b=(h-p)/d;
                Vec3 candidate=axis.scale(d>0?-1:1);
                if(a>b){double swap=a;a=b;b=swap;}
                if(a>enter){enter=a;normal=candidate;}
                exit=Math.min(exit,b);
                if(enter>exit+EPS)return null;
            }
            if(enter<0 || enter>1 || exit<0)return null;
            return new Hit(enter,start.add(delta.scale(enter)),Direction.getNearest(normal.x,normal.y,normal.z));
        }

        void fill(BitSetDiscreteVoxelShape grid, int minX, int minY, int minZ,
                  int sizeX, int sizeY, int sizeZ) {
            int startX=Math.max(0,(int)Math.floor(bounds.minX*RESOLUTION+EPS)-minX);
            int startY=Math.max(0,(int)Math.floor(bounds.minY*RESOLUTION+EPS)-minY);
            int startZ=Math.max(0,(int)Math.floor(bounds.minZ*RESOLUTION+EPS)-minZ);
            int endX=Math.min(sizeX,(int)Math.ceil(bounds.maxX*RESOLUTION-EPS)-minX);
            int endY=Math.min(sizeY,(int)Math.ceil(bounds.maxY*RESOLUTION-EPS)-minY);
            int endZ=Math.min(sizeZ,(int)Math.ceil(bounds.maxZ*RESOLUTION-EPS)-minZ);
            // Each cell's projection onto the three OBB axes provides a
            // conservative overlap envelope. World-axis bounds above reject
            // all distant cells; cross-axis approximation is at most one cell.
            double cell=.5/RESOLUTION;
            double px=half.x+cell*l1(x),py=half.y+cell*l1(y),pz=half.z+cell*l1(z);
            for(int i=startX;i<endX;i++)for(int j=startY;j<endY;j++)for(int k=startZ;k<endZ;k++){
                double dx=(minX+i+.5)/RESOLUTION-center.x;
                double dy=(minY+j+.5)/RESOLUTION-center.y;
                double dz=(minZ+k+.5)/RESOLUTION-center.z;
                if(Math.abs(dx*x.x+dy*x.y+dz*x.z)>=px-EPS
                        ||Math.abs(dx*y.x+dy*y.y+dz*y.z)>=py-EPS
                        ||Math.abs(dx*z.x+dy*z.y+dz*z.z)>=pz-EPS)continue;
                grid.fill(i,j,k);
            }
        }
        private static double l1(Vec3 v){return Math.abs(v.x)+Math.abs(v.y)+Math.abs(v.z);}
    }

    /** Block-local box and orthonormal basis, safe to pass to the client renderer. */
    public record SelectionBox(Vec3 center,Vec3 halfExtents,Vec3 axisX,Vec3 axisY,Vec3 axisZ) {
        public org.joml.Quaternionf orientation() {
            org.joml.Matrix3f basis = new org.joml.Matrix3f(
                    (float)axisX.x,(float)axisX.y,(float)axisX.z,
                    (float)axisY.x,(float)axisY.y,(float)axisY.z,
                    (float)axisZ.x,(float)axisZ.y,(float)axisZ.z);
            return new org.joml.Quaternionf().setFromNormalized(basis);
        }

        public Vec3 corner(int bits) {
            if(bits<0||bits>7)throw new IllegalArgumentException("Corner index");
            return center.add(axisX.scale((bits&1)==0?-halfExtents.x:halfExtents.x))
                    .add(axisY.scale((bits&2)==0?-halfExtents.y:halfExtents.y))
                    .add(axisZ.scale((bits&4)==0?-halfExtents.z:halfExtents.z));
        }
    }

    private record Hit(double fraction,Vec3 point,Direction face) {}
    private static final class GridShape extends ArrayVoxelShape {
        GridShape(BitSetDiscreteVoxelShape grid,double[] x,double[] y,double[] z){super(grid,x,y,z);}
    }
    public static final class Geometry {
        private final List<Part> parts;
        private final AABB bounds;
        private final int radiusPixels, rigidYokeMask;
        private final double angle;
        private VoxelShape shape;
        private final Map<Part,VoxelShape> partShapes=new java.util.IdentityHashMap<>();
        private record PartHit(Part part,Hit hit){}
        private Geometry(List<Part> parts,int radiusPixels,double angle,int rigidYokeMask) {
            this.parts=List.copyOf(parts);
            this.radiusPixels=radiusPixels;
            this.angle=angle;
            this.rigidYokeMask=rigidYokeMask;
            AABB extent=parts.get(0).bounds;
            for(Part part:parts)extent=extent.minmax(part.bounds);
            bounds=extent;
        }
        /** Rotate precisely the same rigid topology that supplied the hit ordinal. */
        public Geometry atAngle(double frameAngle) {
            return Double.compare(angle,frameAngle)==0 ? this : build(radiusPixels,frameAngle,rigidYokeMask);
        }
        public int rigidYokeMask() { return rigidYokeMask; }
        public AABB bounds(BlockPos origin){return bounds.move(origin);}
        public boolean intersects(AABB world,BlockPos origin) {
            AABB local=world.move(-origin.getX(),-origin.getY(),-origin.getZ());
            if(!bounds.intersects(local))return false;
            for(Part part:parts)if(part.bounds.intersects(local))return true;
            return false;
        }
        private PartHit nearest(Vec3 a,Vec3 b){
            PartHit best=null;
            for(Part part:parts){
                Hit hit=part.clip(a,b);
                if(hit!=null && (best==null || hit.fraction<best.hit.fraction))best=new PartHit(part,hit);
            }
            return best;
        }
        public BlockHitResult clip(Vec3 start,Vec3 end,BlockPos origin) {
            Vec3 offset=Vec3.atLowerCornerOf(origin);
            PartHit best=nearest(start.subtract(offset),end.subtract(offset));
            return best==null?null:new BlockHitResult(best.hit.point.add(offset),best.hit.face,origin,false);
        }
        public int selectionIndex(Vec3 start,Vec3 end,BlockPos origin){
            Vec3 offset=Vec3.atLowerCornerOf(origin);
            PartHit best=nearest(start.subtract(offset),end.subtract(offset));
            return best==null?-1:parts.indexOf(best.part);
        }
        /** A ray picked during the preceding tick may be millimeters off at a
         * render-frame boundary. Find the closest actual cuboid to that hit point. */
        public int selectionIndexAtPoint(Vec3 point,BlockPos origin){
            Vec3 local=point.subtract(Vec3.atLowerCornerOf(origin));
            double best=.125*.125;
            int result=-1;
            for(int i=0;i<parts.size();i++){
                Part part=parts.get(i);
                Vec3 offset=local.subtract(part.center);
                double dx=Math.max(0,Math.abs(offset.dot(part.x))-part.half.x);
                double dy=Math.max(0,Math.abs(offset.dot(part.y))-part.half.y);
                double dz=Math.max(0,Math.abs(offset.dot(part.z))-part.half.z);
                double distance=dx*dx+dy*dy+dz*dz;
                if(distance<best){best=distance;result=i;}
            }
            return result;
        }
        public SelectionBox selectionBox(int index){
            if(index<0||index>=parts.size())return null;
            Part p=parts.get(index);
            return new SelectionBox(p.center,p.half,p.x,p.y,p.z);
        }
        public VoxelShape outline(Vec3 start,Vec3 end,BlockPos origin){
            Vec3 offset=Vec3.atLowerCornerOf(origin);
            PartHit best=nearest(start.subtract(offset),end.subtract(offset));
            return best==null?BASE:partShape(best.part);
        }
        private VoxelShape partShape(Part part){
            return partShapes.computeIfAbsent(part,p->voxelize(List.of(p),p.bounds));
        }
        /** Only rasterize parts intersecting this query. Avoid allocating the
         * entire rotating sweep grid for a single standing/walking entity. */
        public List<VoxelShape> collisions(AABB world,BlockPos origin){
            AABB local=world.move(-origin.getX(),-origin.getY(),-origin.getZ());
            // Raster cells extend at most one cell beyond the oriented cuboid.
            // Broad-phase bounds may reject distant parts, but only the native
            // voxel intersection establishes that a shape blocks this query.
            AABB broad=local.inflate(1.0/RESOLUTION);
            if(!bounds.intersects(broad))return List.of();
            VoxelShape query=Shapes.create(local);
            List<VoxelShape> result=new ArrayList<>();
            for(Part part:parts) {
                if(!part.bounds.intersects(broad))continue;
                VoxelShape shape=partShape(part);
                if(Shapes.joinIsNotEmpty(shape,query,BooleanOp.AND))
                    result.add(shape.move(origin.getX(),origin.getY(),origin.getZ()));
            }
            return result;
        }
        public VoxelShape shape(){
            if(shape==null)shape=voxelize(parts,bounds);
            return shape;
        }
        private static VoxelShape voxelize(List<Part> parts,AABB bounds){
            int x=(int)Math.floor(bounds.minX*RESOLUTION+EPS),y=(int)Math.floor(bounds.minY*RESOLUTION+EPS),z=(int)Math.floor(bounds.minZ*RESOLUTION+EPS);
            int sx=(int)Math.ceil(bounds.maxX*RESOLUTION-EPS)-x,sy=(int)Math.ceil(bounds.maxY*RESOLUTION-EPS)-y,sz=(int)Math.ceil(bounds.maxZ*RESOLUTION-EPS)-z;
            BitSetDiscreteVoxelShape grid=new BitSetDiscreteVoxelShape(sx,sy,sz);
            for(Part part:parts)part.fill(grid,x,y,z,sx,sy,sz);
            return new GridShape(grid,coordinates(x,sx),coordinates(y,sy),coordinates(z,sz));
        }
        private static double[] coordinates(int start,int size){
            double[] result=new double[size+1];
            for(int i=0;i<=size;i++)result[i]=(start+i)/(double)RESOLUTION;
            return result;
        }
    }

    /** Full-turn swept volume of each actual rigid tip/yoke cuboid. Each horizontal
     * rectangle rotates about the hub; its continuously covered distances
     * are exactly the interval between the nearest and farthest points. */
    public record SweptAnnulus(double innerSquared, double outerSquared, double minY, double maxY) {
        public boolean intersectsCell(int x, int y, int z) {
            if (y + 1 <= minY || y >= maxY) return false;
            double nearX = Math.max(0, Math.abs(x) - .5), nearZ = Math.max(0, Math.abs(z) - .5);
            double farX = Math.abs(x) + .5, farZ = Math.abs(z) + .5;
            return nearX * nearX + nearZ * nearZ < outerSquared
                    && farX * farX + farZ * farZ > innerSquared;
        }
    }

    public static List<SweptAnnulus> tipAndYokeSweep(float radius, boolean rigidYoke) {
        int quantized = Math.max(48, Math.min(MAX_RADIUS_PIXELS, Math.round(radius * 16)));
        List<Part> parts = new ArrayList<>();
        add(parts, "tip", Pose.identity(), quantized, TIP_MOUNT_Y, 0);
        if (rigidYoke) add(parts, "yoke", Pose.identity(), quantized, YOKE_MOUNT_Y, 0);
        List<SweptAnnulus> rings = new ArrayList<>(parts.size());
        for (Part part : parts) {
            AABB b = part.bounds;
            double x0 = b.minX - CENTER.x, x1 = b.maxX - CENTER.x;
            double z0 = b.minZ - CENTER.z, z1 = b.maxZ - CENTER.z;
            double nearX = Math.max(0, Math.max(x0, -x1)), nearZ = Math.max(0, Math.max(z0, -z1));
            double farX = Math.max(Math.abs(x0), Math.abs(x1)), farZ = Math.max(Math.abs(z0), Math.abs(z1));
            rings.add(new SweptAnnulus(nearX * nearX + nearZ * nearZ, farX * farX + farZ * farZ,
                    b.minY, b.maxY));
        }
        return List.copyOf(rings);
    }

    public static Geometry emptyGin(){return EMPTY;}
    public static Geometry build(int radius,double angle,int yokeMask) {
        radius=Math.max(48,Math.min(MAX_RADIUS_PIXELS,radius));
        yokeMask &= 0xf;
        List<Part> parts=new ArrayList<>();
        Pose base=Pose.identity();
        add(parts,"block",base,0,0,0);
        add(parts,"inner",base,0,0,0);
        Pose rotating=base.rotateY(angle);
        add(parts,"drum",rotating,0,0,0);
        add(parts,"mast",rotating,0,28,0);
        add(parts,"cap",rotating,0,60,0);
        for(int i=0;i<8;i++)add(parts,"rim",rotating.rotateY(i*Math.PI/4),0,14+(i%2)*.125,0);
        for(int i=0;i<4;i++){
            Pose sweep=rotating.rotateY(i*Math.PI/2);
            int x=6,length=radius-9;
            while(length>0){
                int n=Math.min(16,Integer.highestOneBit(length));
                add(parts,"beam_"+n,sweep,x,50,0);
                x+=n;length-=n;
            }
            add(parts,"band",sweep,11,50,0);
            add(parts,"band",sweep,30,50,0);
            if(radius>=60)add(parts,"band",sweep,radius-16,50,0);
            add(parts,"tip",sweep,radius,TIP_MOUNT_Y,0);
            Pose brace=sweep.translate(4,28,0).rotateZ(Math.PI/4);
            add(parts,"brace",brace,0,0,0);
            add(parts,"brace",brace,16,0,0);
            if((yokeMask&(1<<i))!=0)add(parts,"yoke",sweep,radius,YOKE_MOUNT_Y,0);
        }
        return new Geometry(parts,radius,angle,yokeMask);
    }
    private static void add(List<Part> parts,String name,Pose pose,double x,double y,double z){
        Pose local=pose.translate(x-8,y,z-8);
        for(ModelBox box:MODELS.get(name))parts.add(Part.create(box,local));
    }
}

