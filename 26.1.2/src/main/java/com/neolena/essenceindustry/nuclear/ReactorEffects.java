package com.neolena.essenceindustry.nuclear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

/** Approved Cherenkov flow bands, driven only by synchronized running reactors. */
public final class ReactorEffects {
    private static final int[] FUEL_COLORS={0xC6E86A,0x79F0A3,0xFF754B,0xF5C45A,0x72D9EF,0xC56CFF};
    private static final double[][] FUEL_ROD_CENTERS={{5.25,5.25},{5.25,10.75},{10.75,5.25},{10.75,10.75}};
    private static final Identifier SKIN = Identifier.parse("essenceindustry:textures/block/reactor/fuel_skin.png");
    private static final Identifier FLOW = Identifier.parse("essenceindustry:textures/block/reactor/cherenkov.png");
    private static final ContextKey<View> VIEW = new ContextKey<>(Identifier.parse("essenceindustry:reactor_flow"));
    private static final int MAX_COLUMNS = 8;
    private static final int SEGMENTS = 12;
    private static final int FULLBRIGHT = 0xF000F0;
    private static final double RANGE_SQUARED = 48 * 48;
    private static final double RADIUS = .46;
    private static final double[] SIN = new double[SEGMENTS + 1];
    private static final double[] COS = new double[SEGMENTS + 1];
    private static ClientLevel cachedLevel;
    private static List<Column> columns = List.of();
    private static long lastSnapshot = Long.MIN_VALUE;
    private static Vec3 snapshotCamera = Vec3.ZERO;
    private static boolean registered;

    /** Top is exclusive. Owning tile is checked every frame for immediate stop/disassembly. */
    private record Column(ReactorTile owner, BlockPos base, int height) {
        int x() { return base.getX(); }
        int z() { return base.getZ(); }
        int bottom() { return base.getY(); }
        int top() { return bottom() + height; }
        AABB bounds() { return new AABB(x() + .02, bottom(), z() + .02, x() + .98, top(), z() + .98); }
    }
    private record LitColumn(Column path, int color, int alpha) {}
    private record View(List<LitColumn> columns, Vec3 camera, double time) {}

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = i * Math.PI * 2 / SEGMENTS;
            SIN[i] = Math.sin(angle);
            COS[i] = Math.cos(angle);
        }
    }

    public static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(ReactorEffects::extract);
        NeoForge.EVENT_BUS.addListener(ReactorEffects::submit);
        NeoForge.EVENT_BUS.addListener(ReactorEffects::tick);
    }

    private static void tick(ClientTickEvent.Post event) {
        // Release old tile/world references even when there is no next render-level event.
        var level = Minecraft.getInstance().level;
        if (level != cachedLevel) reset(level);
    }

    private static void reset(ClientLevel level) {
        cachedLevel = level;
        columns = List.of();
        lastSnapshot = Long.MIN_VALUE;
        snapshotCamera = Vec3.ZERO;
    }

    private static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        var camera = event.getCamera().position();
        double time = level.getGameTime() + event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        event.getRenderState().setRenderData(VIEW, new View(List.of(), camera, time));
        if (cachedLevel != level) reset(level);
        long tick = level.getGameTime();
        if (lastSnapshot == Long.MIN_VALUE || tick < lastSnapshot || tick - lastSnapshot >= 10
                || snapshotCamera.distanceToSqr(camera) > 4) {
            snapshot(level, camera);
            lastSnapshot = tick;
            snapshotCamera = camera;
        }
        var visible = new ArrayList<LitColumn>(MAX_COLUMNS);
        // At most eight synchronized owners and chunk checks; no block-volume scan per frame.
        for (var column : columns) {
            if (column.owner.isRemoved() || column.owner.getLevel() != level || !column.owner.running()
                    || !level.hasChunkAt(column.base) || distanceSquared(column, camera) > RANGE_SQUARED) continue;
            if (!event.getFrustum().isVisible(column.bounds())) continue;
            var state=level.getBlockState(column.base);
            if(!state.hasProperty(NuclearPart.FUEL) || !state.hasProperty(NuclearPart.FUEL_STATE)
                    || !state.hasProperty(NuclearPart.POWERED) || !state.getValue(NuclearPart.POWERED)) continue;
            int index=state.getValue(NuclearPart.FUEL);
            int spent=state.getValue(NuclearPart.FUEL_STATE);
            visible.add(new LitColumn(column,FUEL_COLORS[index],211-34*spent));
        }
        visible.sort(Comparator.comparingDouble((LitColumn column) -> distanceSquared(column.path, camera)).reversed());
        event.getRenderState().setRenderData(VIEW, new View(List.copyOf(visible), camera, time));
    }

    private static void snapshot(ClientLevel level, Vec3 camera) {
        // Client tiles already contain compact synchronized column bases. The priority queue
        // stays bounded even for many dense reactors; no server world or neighbor reads.
        var nearest = new PriorityQueue<Column>(MAX_COLUMNS,
                Comparator.comparingDouble((Column column) -> distanceSquared(column, camera)).reversed());
        var seen = new HashSet<BlockPos>();
        for (var tile : ReactorTile.clientTiles(level)) {
            if (tile.isRemoved() || !tile.running()) continue;
            int height = tile.height() - 2;
            if (height < 1) continue;
            for (var base : tile.visualFuelColumns()) {
                if (!seen.add(base)) continue;
                var column = new Column(tile, base.immutable(), height);
                double distance = distanceSquared(column, camera);
                if (distance > RANGE_SQUARED) continue;
                if (nearest.size() < MAX_COLUMNS) nearest.add(column);
                else if (distance < distanceSquared(nearest.peek(), camera)) {
                    nearest.remove();
                    nearest.add(column);
                }
            }
        }
        columns = List.copyOf(nearest);
    }

    private static double distanceSquared(Column column, Vec3 camera) {
        double dx = Math.max(Math.abs(camera.x - column.x() - .5) - .5, 0);
        double dz = Math.max(Math.abs(camera.z - column.z() - .5) - .5, 0);
        double dy = Math.max(Math.max(column.bottom() - camera.y, camera.y - column.top()), 0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static void submit(SubmitCustomGeometryEvent event) {
        var view = event.getLevelRenderState().getRenderData(VIEW);
        if (view == null || view.columns.isEmpty()) return;
        var stack = event.getPoseStack();
        stack.pushPose();
        stack.translate(-view.camera.x, -view.camera.y, -view.camera.z);
        event.getSubmitNodeCollector().submitCustomGeometry(stack, RenderTypes.entityTranslucentEmissive(SKIN,false),
                (pose, vertices) -> {for(var fuel:view.columns)drawFuel(fuel,pose,vertices);});
        event.getSubmitNodeCollector().submitCustomGeometry(stack, RenderTypes.entityTranslucentEmissive(FLOW,false),
                (pose, vertices) -> draw(view, pose, vertices));
        stack.popPose();
    }

    private static void draw(View view, PoseStack.Pose pose, VertexConsumer vertices) {
        var normal = new Vector3f();
        for (var fuel : view.columns) {
            var column=fuel.path;
            double cameraX = view.camera.x - column.x() - .5;
            double cameraZ = view.camera.z - column.z() - .5;
            double cameraLength = Math.sqrt(cameraX * cameraX + cameraZ * cameraZ);
            if (cameraLength < .00001) { cameraX = 0; cameraZ = -1; }
            else { cameraX /= cameraLength; cameraZ /= cameraLength; }
            double span = column.height - .4;
            double phase = view.time * .035 / span + column.x() * .113 + column.z() * .071;
            int bands = column.height >= 6 ? 2 : 1;
            // A diffuse blue base persists between crests while the column is running.
            for (int band = -1; band < bands; band++) {
                boolean base=band<0;
                double progress = phase + (double) band / bands;
                progress -= Math.floor(progress);
                if(base)progress=.5;
                double halfHeight = base?span*.5:Math.min(1.05, column.height * .24);
                double centerY = column.bottom() + .2 + progress * span;
                double fade = Math.min(1, Math.min(progress, 1 - progress) * span / (halfHeight * 1.5));
                fade = fade * fade * (3 - 2 * fade);
                int alpha = (int)Math.round((base?65:166*fade)*fuel.alpha/211.);
                if (alpha < 1) continue;
                double drift = view.time * .052 + (column.x() - column.z()) * .57 + band * Math.PI;
                for (int segment = 0; segment < SEGMENTS; segment++) {
                    double midX = (COS[segment] + COS[segment + 1]) * .5;
                    double midZ = (SIN[segment] + SIN[segment + 1]) * .5;
                    if (midX * cameraX + midZ * cameraZ < 0) continue;
                    double length = Math.sqrt(midX * midX + midZ * midZ);
                    pose.transformNormal((float) (midX / length), 0, (float) (midZ / length), normal);
                    // Adjacent faces evaluate the same wave at their common edge.
                    for (int end = 0; end < 2; end++) {
                        int i = segment + end;
                        double theta = 2 * Math.PI * i / SEGMENTS;
                        double crest = Math.cos(2 * theta - drift);
                        double y = base?centerY:centerY + halfHeight * fade * (.32 * crest + .14 * Math.sin(theta + drift));
                        double bottom = Math.max(column.bottom() + .2, y - halfHeight);
                        double top = Math.min(column.top() - .2, y + halfHeight);
                        float vb = (float) Math.clamp(.5 + (bottom - y) / (2 * halfHeight), 0, 1);
                        float vt = (float) Math.clamp(.5 + (top - y) / (2 * halfHeight), 0, 1);
                        int color = (alpha << 24) | ((int)(211 + 39 * crest) << 16)
                                | ((int)(225 + 28 * crest) << 8) | 255;
                        double radius=base?RADIUS-.018:RADIUS;
                        float x = (float) (column.x() + .5 + radius * COS[i]);
                        float z = (float) (column.z() + .5 + radius * SIN[i]);
                        float u = (float)i / SEGMENTS;
                        vertex(pose, vertices, x, (float) (end==0 ? bottom : top), z, u, end==0 ? vb : vt, color, normal);
                        vertex(pose, vertices, x, (float) (end==0 ? top : bottom), z, u, end==0 ? vt : vb, color, normal);
                    }
                }
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float x, float y, float z,
                               float u, float v, int color, Vector3f normal) {
        vertices.addVertex(pose, x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT)
                .setNormal(normal.x, normal.y, normal.z);
    }

    private static void drawFuel(LitColumn glow,PoseStack.Pose pose,VertexConsumer out){
        // A thin sheath sits just outside each opaque 2.5-pixel fuel surface. Do not
        // cross the central absorber passage or alter collision/light-blocking geometry.
        int light=0xF000F0;
        for(var center:FUEL_ROD_CENTERS){double x=glow.path.base.getX()+center[0]/16d,z=glow.path.base.getZ()+center[1]/16d,w=1.25/16d+.003;
            int c=glow.color,a=glow.alpha;
            double y=glow.path.base.getY(),top=y+glow.path.height;
            litQuad(pose,out,x-w,y,z-w,x-w,y,z+w,x-w,top,z+w,x-w,top,z-w,c,a,light,-1,0,0);
            litQuad(pose,out,x+w,y,z+w,x+w,y,z-w,x+w,top,z-w,x+w,top,z+w,c,a,light,1,0,0);
            litQuad(pose,out,x+w,y,z-w,x-w,y,z-w,x-w,top,z-w,x+w,top,z-w,c,a,light,0,0,-1);
            litQuad(pose,out,x-w,y,z+w,x+w,y,z+w,x+w,top,z+w,x-w,top,z+w,c,a,light,0,0,1);
        }
    }
    private static void litQuad(PoseStack.Pose pose,VertexConsumer out,double ax,double ay,double az,double bx,double by,double bz,
                                double cx,double cy,double cz,double dx,double dy,double dz,int color,int alpha,int light,float nx,float ny,float nz){
        float r=((color>>16)&255)/255f,g=((color>>8)&255)/255f,b=(color&255)/255f,a=alpha/255f;
        litVertex(pose,out,ax,ay,az,0,1,r,g,b,a,light,nx,ny,nz);litVertex(pose,out,bx,by,bz,1,1,r,g,b,a,light,nx,ny,nz);
        litVertex(pose,out,cx,cy,cz,1,0,r,g,b,a,light,nx,ny,nz);litVertex(pose,out,dx,dy,dz,0,0,r,g,b,a,light,nx,ny,nz);
    }
    private static void litVertex(PoseStack.Pose pose,VertexConsumer out,double x,double y,double z,float u,float v,float r,float g,float b,float a,int light,float nx,float ny,float nz){
        out.addVertex(pose,(float)x,(float)y,(float)z).setColor(r,g,b,a).setUv(u,v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx,ny,nz);
    }
    private ReactorEffects() {}
}
