package com.neolena.essenceindustry.renewable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.neolena.essenceindustry.EssenceIndustry;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** The anchored mast uses baked block models. Only the single three-blade assembly moves. */
final class WindRotor implements BlockEntityRenderer<GeneratorTile, WindRotor.State> {
    private static final Identifier SKIN = EssenceIndustry.id("textures/block/renewable/rotor.png");
    private final WeakHashMap<GeneratorTile, Motion> motion = new WeakHashMap<>();

    static void register(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(Renewables.TILE.get(), ctx -> new WindRotor()));
    }

    // Spanwise stations in sixteenths. The circular pitch bearing blends into
    // a cambered airfoil with a rounded leading edge and thin trailing edge.
    private static final double[] CHORD = {-.50,-.34,-.06,.48,.50,-.06,-.34,-.48};
    private static final double[] DEPTH = {0,-.39,-.49,-.09,.02,.28,.33,.23};
    private record Section(double radius, double center, double width, double thickness, double twist) {
        Vec3 corner(int i) {
            double theta = Math.PI + Math.PI * i / 4;
            double x = width * (radius <= 7 ? .5 * Math.cos(theta) : CHORD[i]);
            double z = thickness * (radius <= 7 ? .5 * Math.sin(theta) : DEPTH[i]);
            double a = Math.toRadians(twist);
            return new Vec3(center + x * Math.cos(a) - z * Math.sin(a), radius,
                    x * Math.sin(a) + z * Math.cos(a)).scale(1.0 / 16);
        }
    }

    private record Face(Vec3[] points, Vec3 normal, int color) {
        Face(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
            this(new Vec3[]{a,b,c,d}, b.subtract(a).cross(d.subtract(a)).normalize(), color);
        }

        void draw(PoseStack.Pose pose, VertexConsumer out, int light) {
            for (var p : points) {
                out.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color)
                        .setUv(.875f, .875f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
            }
        }
    }

    private static Face[] blade() {
        Section[] stations = {
                new Section(2.4, 0, 3.04, 3.04, 0),
                new Section(4.5, 0, 3.04, 3.04, 0),
                new Section(4.9, 0, 3.28, 3.28, 0),
                new Section(5.5, 0, 3.28, 3.28, 0),
                new Section(5.8, 0, 2.8, 2.8, 0),
                new Section(7, 0, 2.8, 2.8, 0),
                new Section(9, -.24, 3.74, 2.38, 13),
                new Section(12, -.77, 5.12, 1.99, 14),
                new Section(16, -.99, 5.65, 1.6, 12),
                new Section(21, -.86, 5.34, 1.41, 9),
                new Section(28, -.5, 4.65, 1.18, 7),
                new Section(38, .32, 3.49, .85, 4),
                new Section(45, .94, 2.69, .66, 2),
                new Section(48, 1.22, 2.28, .58, 1),
                new Section(51, 1.63, 1.8, .45, 0),
                new Section(52.45, 1.99, 1.2, .37, 0),
                new Section(53, 2.2, .46, .23, 0)
        };
        var faces = new java.util.ArrayList<Face>();
        for (int k = 1; k < stations.length; k++) {
            var a = stations[k - 1];
            var b = stations[k];
            int paint = switch(k) {
                case 1 -> 0xff344552;
                case 2, 4 -> 0xff899ba7;
                case 3 -> 0xff536879;
                case 14, 15, 16 -> 0xffce572b;
                default -> 0xffe6edef;
            };
            for (int i = 0; i < CHORD.length; i++) {
                int j = (i+1) % CHORD.length;
                int material = i == 7 && k > 6 && k < 14 ? 0xffb3c5cd : paint;
                faces.add(new Face(a.corner(i), b.corner(i), b.corner(j), a.corner(j), material));
            }
        }
        var tip = stations[stations.length - 1];
        var center = new Vec3(tip.center, tip.radius, 0).scale(1.0 / 16);
        for (int i=0; i<CHORD.length; i++)
            faces.add(new Face(tip.corner((i+1)%CHORD.length), tip.corner(i), center, center, 0xffce572b));
        return faces.toArray(Face[]::new);
    }

    private static final Face[] BLADE = blade();

    private static Vec3 rim(int sector, double radius, double z) {
        double angle = sector * Math.PI / 8;
        return new Vec3(Math.cos(angle)*radius, Math.sin(angle)*radius, z).scale(1.0/16);
    }

    private static Face[] spinner() {
        var faces = new java.util.ArrayList<Face>();
        // A rotating nose fairing covers the hub. Its rear lip overlaps
        // the stationary bearing by a few millimetres to avoid daylight.
        double[] depth = {1.86,1.52,1.21,.91,-1.23,-1.58,-2.62,-3.56,-4.18,-4.44};
        double[] radius = {2.08,3.15,3.58,3.67,3.67,3.61,3.23,2.52,1.58,.65};
        int[] paint = {0xff304453,0xff647d88,0xffa4b8c2,0xffdee7ea,0xff889fae,
                       0xffe3ecef,0xffe3ecef,0xffe3ecef,0xffe3ecef};
        for (int i=0; i<16; i++) {
            for (int k=0; k<paint.length; k++) {
                faces.add(new Face(rim(i,radius[k],depth[k]), rim(i,radius[k+1],depth[k+1]),
                        rim(i+1,radius[k+1],depth[k+1]), rim(i+1,radius[k],depth[k]), paint[k]));
            }
            Vec3 center = rim(i,0,-4.44);
            faces.add(new Face(rim(i+1,.65,-4.44), rim(i,.65,-4.44), center, center, 0xffadbfc8));
        }
        return faces.toArray(Face[]::new);
    }

    private static final Face[] SPINNER = spinner();

    static final class State extends BlockEntityRenderState {
        Direction face;
        float angle;
        boolean large;
    }

    private static final class Motion {
        double last = Double.NaN, angle, speed;

        float sample(double time, double target) {
            double elapsed = Double.isNaN(last) ? 0 : Math.clamp(time - last, 0, 5);
            last = time;
            double decay = Math.exp(-elapsed / 10);
            angle = (angle + elapsed * target + (speed - target) * 10 * (1 - decay)) % 360;
            speed = target + (speed - target) * decay;
            return (float)angle;
        }
    }

    @Override public State createRenderState() { return new State(); }
    @Override public int getViewDistance() { return 128; }

    @Override public AABB getRenderBoundingBox(GeneratorTile tile) {
        return tile.getBlockState().is(Renewables.WIND.get())
                ? new AABB(tile.getBlockPos()).inflate(3, 0, 3).expandTowards(0, 7, 0) : new AABB(tile.getBlockPos());
    }

    @Override public boolean shouldRender(GeneratorTile tile, Vec3 pos) {
        return tile.getBlockState().is(Renewables.WIND.get()) && BlockEntityRenderer.super.shouldRender(tile, pos);
    }

    @Override public void extractRenderState(GeneratorTile tile, State out, float delta, Vec3 camera,
                                            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(tile, out, delta, camera, overlay);
        var state = tile.getBlockState();
        var level = tile.getLevel();
        out.face = state.getValue(GeneratorBlock.FACING);
        out.large = state.getValue(GeneratorBlock.Turbine.LARGE);
        double speed = 2.35 + Math.clamp(tile.getBlockPos().getY() + 4 - level.getSeaLevel(), 0, 128) / 72.0;
        out.angle = Math.floorMod(47 * tile.getBlockPos().getX() + 79 * tile.getBlockPos().getZ(), 120) + motion.computeIfAbsent(tile, key -> new Motion()).sample(level.getGameTime() + (double)delta,
                state.getValue(GeneratorBlock.ACTIVE) ? speed : 0);
        out.lightCoords = net.minecraft.client.renderer.LevelRenderer.getLightCoords(level, tile.getBlockPos().above(4));
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(.5, 4.46875, .5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - state.face.toYRot()));
        pose.translate(0, 0, -.418);
        pose.mulPose(Axis.ZP.rotationDegrees(state.angle));
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(SKIN), (transform, out) -> {
            for (Face face : SPINNER) face.draw(transform, out, state.lightCoords);
        });
        if (!state.large) pose.scale(38f/53f, 38f/53f, 1);
        int light = state.lightCoords;
        for (int i = 0; i < 3; i++) {
            collector.submitCustomGeometry(pose, RenderTypes.entitySolid(SKIN), (transform, out) -> {
                for (Face face : BLADE) face.draw(transform, out, light);
            });
            pose.mulPose(Axis.ZP.rotationDegrees(120));
        }
        pose.popPose();
    }
}
