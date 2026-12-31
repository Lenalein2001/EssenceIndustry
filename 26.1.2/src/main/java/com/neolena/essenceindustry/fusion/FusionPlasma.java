package com.neolena.essenceindustry.fusion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** Closed field in local machine space. Only the camera, power and clock vary per draw. */
final class FusionPlasma {
    record Frame(Vec3 p,Vec3 tangent,Vec3 u,Vec3 v){}
    private record View(Vec3 camera,double time,double power){}
    private static final int LIGHT=0xf000f0;
    private static final double TAU=Math.PI*2;
    private static final int[] ICE={0x8ffaff,0xc3ffed,0x529bff,0x42ffde,0x86b9ff,0x42ccff};
    private final Frame[] smooth=new Frame[641];
    private final Vec3 center;
    private final int[] spectrum;
    private final int lobes,coreColor;
    private final Identifier mantle,plasma,stream;

    private static Identifier texture(String file){
        return Identifier.parse("essenceindustry:textures/block/"+file+".png");
    }

    FusionPlasma(List<Frame> route,boolean stellarator){
        center=stellarator?new Vec3(20,9,18):new Vec3(11.5,4.8,11.5);
        lobes=stellarator?5:4;
        coreColor=stellarator?0xffecff:0xd9ffff;
        spectrum=stellarator?SPECTRUM:ICE;
        mantle=texture(stellarator?"stellarator/aurora":"tokamak/corona");
        plasma=texture("stellarator/plasma");
        stream=texture("stellarator/stream");
        if(route.size()!=161||route.getFirst().p.distanceToSqr(route.getLast().p)>1e-8)
            throw new IllegalStateException("Open fusion field");
        // Four subdivisions at close range. Cache the rotating basis rather than rebuilding
        // it per pixel, per strand, or per active reactor.
        for(int i=0;i<640;i++){
            int k=i/4;double t=(i%4)*.25;
            var a=route.get(k);var b=route.get(k+1);
            var center=cubic(route.get((k+159)%160).p,a.p,b.p,route.get((k+2)%160).p,t);
            smooth[i]=new Frame(center,a.tangent.lerp(b.tangent,t).normalize(),
                    a.u.lerp(b.u,t).normalize(),a.v.lerp(b.v,t).normalize());
        }
        smooth[640]=smooth[0];
    }

    void submit(SubmitCustomGeometryEvent event,Vec3 camera,double time,double intensity,boolean iris){
        if(intensity<=.001)return;
        var view=new View(camera,time,Math.clamp(intensity,0.,1.));
        var collector=event.getSubmitNodeCollector();
        var stack=event.getPoseStack();
        // Keep Iris's depth-tested entity pass. The native pipeline uses additive emission.
        collector.submitCustomGeometry(stack,iris?RenderTypes.entityTranslucentEmissive(stream,false):FusionGlowType.type(stream),
            (pose,out)->filaments(pose,out,view));
        collector.submitCustomGeometry(stack,iris?RenderTypes.entityTranslucentEmissive(plasma,false):FusionGlowType.type(plasma),
            (pose,out)->core(pose,out,view));
        collector.submitCustomGeometry(stack,iris?RenderTypes.entityTranslucentEmissive(mantle,false):FusionGlowType.type(mantle),
            (pose,out)->ribbon(pose,out,view));
    }

    private static Vec3 cubic(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double t){
        double s=t*t,r=s*t;
        return a.scale(-.5*t+s-.5*r).add(b.scale(1-2.5*s+1.5*r))
            .add(c.scale(.5*t+2*s-1.5*r)).add(d.scale(-.5*s+.5*r));
    }

    // Keep fine geometry near the viewer, with fewer subdivisions on the far side of the torus.
    private int stride(View view,int i){
        double d=smooth[4*i].p.distanceToSqr(view.camera);
        return d<12*12?1:d<30*30?2:4;
    }

    private static final double[] X=new double[8],Y=new double[8];
    static {
        for(int i=0;i<8;i++){ X[i]=Math.cos(TAU*i/8);Y[i]=Math.sin(TAU*i/8); }
    }

    // Solid centre remains visible when looking along the bore. Travelling compressions repeat
    // four or five times per circuit and the smaller oscillation breaks up the uniform cylinder.
    private void core(PoseStack.Pose pose,VertexConsumer out,View view){
        double scale=Math.sqrt(view.power);
        int color=((int)(255*scale)<<24)|coreColor;
        double ra=radius(0,view.time,scale);
        for(int i=0;i<160;i++){
            int step=Math.max(2,stride(view,i));
            for(int n=4*i;n<4*i+4;n+=step){
                var a=smooth[n];var b=smooth[n+step];
                double rb=radius((n+step)*TAU/640,view.time,scale);
                for(int k=0;k<8;k++){
                    int l=(k+1)&7;
                    point(pose,out,a,ra*X[k],ra*Y[k],color);
                    point(pose,out,a,ra*X[l],ra*Y[l],color);
                    point(pose,out,b,rb*X[l],rb*Y[l],color);
                    point(pose,out,b,rb*X[k],rb*Y[k],color);
                }
                ra=rb;
            }
        }
    }

    private double radius(double t,double time,double scale){
        double pinch=.5+.5*Math.cos(lobes*t-time*.155);
        return (.064+.042*pinch*pinch*pinch+.008*Math.sin(16*t-time*.25))*scale;
    }

    private void point(PoseStack.Pose pose,VertexConsumer out,Frame f,double x,double y,int color){
        emitLight(pose,out,f.p.x+x*f.u.x+y*f.v.x,f.p.y+x*f.u.y+y*f.v.y,f.p.z+x*f.u.z+y*f.v.z,.5f,.5f,color);
    }

    private static final int[] SPECTRUM={0x69edff,0xe4ddff,0x7787ff,0xcf91ff,0x38cdff,0xee84ff};
    // Each strand has a soft cross-section and a changing pitch. Transverse offsets and
    // phases are periodic, so neither the surface nor the motion snaps at the loop seam.
    private void filaments(PoseStack.Pose pose,VertexConsumer out,View view){
        double power=view.power,scale=Math.sqrt(power);
        int count=view.camera.distanceToSqr(center)<50*50?6:3;
        for(int j=0;j<count;j++){
            for(int i=0;i<160;i++){
                int step=stride(view,i);
                for(int n=i*4;n<(i+1)*4;n+=step){
                    // Exactly eight texture repeats, aligned to all three mesh resolutions.
                    float u=(n%80)/80f;
                    strand(pose,out,smooth[n],n*TAU/640,j,view.time,scale,u,1);
                    strand(pose,out,smooth[n+step],(n+step)*TAU/640,j,view.time,scale,u+step/80f,-1);
                }
            }
        }
    }

    private void strand(PoseStack.Pose pose,VertexConsumer out,Frame f,double t,int index,
                               double time,double scale,float u,int dir){
        double phase=(5+index)*t-time*(.135+.011*index)+index*2.39;
        double pulse=.5+.5*Math.cos(phase+.42*Math.sin(3*t-index));
        double angle=t*(index<3?7+index:3-index*2)+index*2.4-time*(.055+index*.008)
            +.64*Math.sin(phase)+.16*Math.sin(13*t-time*.24+index);
        double r=(.14+.055*index+.105*pulse+.035*Math.sin(14*t-time*.23+index))*scale;
        double width=dir*(.067+.118*pulse)*scale;
        int color=((int)((48+195*pulse*pulse)*scale)<<24)|spectrum[index];
        double c=Math.cos(angle),s=Math.sin(angle);
        double x=f.p.x+r*(c*f.u.x+s*f.v.x),y=f.p.y+r*(c*f.u.y+s*f.v.y),z=f.p.z+r*(c*f.u.z+s*f.v.z);
        double dx=width*(c*f.v.x-s*f.u.x),dy=width*(c*f.v.y-s*f.u.y),dz=width*(c*f.v.z-s*f.u.z);
        emitLight(pose,out,x+dx,y+dy,z+dz,u,dir>0?1:0,color);
        emitLight(pose,out,x-dx,y-dy,z-dz,u,dir>0?0:1,color);
    }

    // Split each wrapped UV rather than relying on the active shader's sampler wrapping mode.
    private void ribbon(PoseStack.Pose pose,VertexConsumer out,View view){
        double scroll=view.time*.020;
        for(int i=0;i<160;i++){
            int stride=stride(view,i);
            double step=stride/64d;
            for(int n=i*4;n<(i+1)*4;n+=stride){
                double u=n/64d-scroll;u-=Math.floor(u);
                if(u+step>1){
                    double split=n+(1-u)*64;
                    section(pose,out,view,n,split,u,1);
                    section(pose,out,view,split,n+stride,0,u+step-1);
                }else section(pose,out,view,n,n+stride,u,u+step);
            }
        }
    }
    private void section(PoseStack.Pose pose,VertexConsumer out,View view,double start,double end,double from,double to){
        edge(pose,out,view,start,(float)from,1);
        edge(pose,out,view,end,(float)to,-1);
    }
    private void edge(PoseStack.Pose pose,VertexConsumer out,View view,double at,float uv,int direction){
        int i=Math.min(639,(int)at);
        var a=smooth[i];var b=smooth[i+1];
        var xyz=a.p.lerp(b.p,at-i);
        var normal=a.tangent.lerp(b.tangent,at-i).cross(view.camera.subtract(xyz));
        double surge=.5+.5*Math.sin(at*TAU*lobes/640-view.time*.155);
        double power=view.power;
        double width=(.84+.19*surge)*Math.sqrt(power);
        var s=normal.scale(direction*width/Math.sqrt(normal.lengthSqr()+.08));
        int color=((int)((205+50*surge)*power)<<24)|0xffffff;
        emitLight(pose,out,xyz.x+s.x,xyz.y+s.y,xyz.z+s.z,uv,direction>0?1:0,color);
        emitLight(pose,out,xyz.x-s.x,xyz.y-s.y,xyz.z-s.z,uv,direction>0?0:1,color);
    }
    private void emitLight(PoseStack.Pose pose,VertexConsumer out,double x,double y,double z,float u,float v,int color){
        out.addVertex(pose,(float)x,(float)y,(float)z).setColor(color).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT).setNormal(0,1,0);
    }
}
