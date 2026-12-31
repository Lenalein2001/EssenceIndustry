package com.neolena.essenceindustry.fusion;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Client entry point; all geometry is authored locally and transformed per reactor. */
public final class FusionClient {
    public static void register(IEventBus bus) {
        bus.addListener((RegisterMenuScreensEvent event)->event.register(FusionReactor.MENU.get(),FusionScreen::new));
        bus.addListener((RegisterFluidModelsEvent event)->{
            var material=new net.minecraft.client.resources.model.sprite.Material(Identifier.parse("essenceindustry:block/reactor/steam"));
            FusionFluids.ALL.forEach((kind,fluid)->{
                int tint=switch(kind){case "deuterium"->0xffafdfee;case "tritium"->0xffb9ecc8;default->0xffe9d4f5;};
                event.register(new net.minecraft.client.renderer.block.FluidModel.Unbaked(material,material,null,state->tint),fluid);
            });
        });
        FusionGlowType.register(bus);
        FusionHousing.register();
        FusionEffects.register();
        StellaratorRenderer.register();
    }

    record Transform(Vec3 offset,float radians,Vec3 localCamera,AABB bounds,double distanceSquared,float scale) {
        Transform(Vec3 offset,float radians,Vec3 localCamera,AABB bounds,double distanceSquared){this(offset,radians,localCamera,bounds,distanceSquared,1);}
        void apply(PoseStack stack) {
            stack.translate(offset.x+.5,offset.y,offset.z+.5);
            stack.mulPose(new org.joml.Quaternionf().rotationY(radians));
            if(scale!=1){stack.scale(scale,scale,scale);stack.translate(-11.5,-4.8,-11.5);}else stack.translate(-10.5,-4,-.5);
        }
    }

    static Transform transform(FusionController controller,Vec3 camera) {
        float angle=(float)Math.toRadians(switch(controller.facing()){
            case EAST -> -90; case SOUTH -> -180; case WEST -> -270; default -> 0;
        });
        var pos=controller.getBlockPos();
        var origin=new Vec3(pos.getX(),pos.getY(),pos.getZ());
        var pivot=origin.add(.5,0,.5);
        var relative=camera.subtract(pivot);
        double c=Math.cos(angle),s=Math.sin(angle);
        var localCamera=new Vec3(c*relative.x-s*relative.z+10.5,relative.y+4,s*relative.x+c*relative.z+.5);
        double minX=Double.POSITIVE_INFINITY,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxZ=maxX;
        for(double x:new double[]{-2,26})for(double z:new double[]{-2,26}){
            double dx=x-10.5,dz=z-.5,wx=pivot.x+c*dx+s*dz,wz=pivot.z-s*dx+c*dz;
            minX=Math.min(minX,wx);maxX=Math.max(maxX,wx);minZ=Math.min(minZ,wz);maxZ=Math.max(maxZ,wz);
        }
        var bounds=new AABB(minX,origin.y-4,minZ,maxX,origin.y+6,maxZ);
        double distance=localCamera.distanceToSqr(11.5,4.8,11.5);
        return new Transform(origin.subtract(camera),angle,localCamera,bounds,distance);
    }
    private FusionClient() {}
}
