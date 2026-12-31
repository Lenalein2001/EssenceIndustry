package com.neolena.essenceindustry.fusion;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

/** Client-only plasma mesh driven by synchronized reactor state; no particle entities. */
final class FusionEffects {
    private static final Identifier TEXTURE = Identifier.parse("essenceindustry:textures/block/tokamak/plasma_flow.png");
    private static final Identifier CORE_TEXTURE = Identifier.parse("essenceindustry:textures/block/tokamak/plasma.png");
    private static final Identifier MANTLE = Identifier.parse("essenceindustry:textures/block/tokamak/plasma_mantle.png");
    private static final ContextKey<java.util.List<View>> VIEW = new ContextKey<>(Identifier.parse("essenceindustry:tokamak_plasma"));

    private static final int FULLBRIGHT = 0xF000F0, SUBDIVISIONS = 4, SIDES = 8;
    private static final double[][] CORNERS = loadRoute();
    private static final int SEGMENTS = CORNERS.length * SUBDIVISIONS;
    private static final double[][] PATH = new double[SEGMENTS + 1][4];
    private static final double[] NORMAL_Z = new double[SEGMENTS+1];
    private static final double[] SIN = new double[SIDES+1], COS = new double[SIDES+1];
    private static final FusionPlasma GROUND=groundField();
    private static boolean registered;
    private static FusionPlasma groundField(){
        var route=new java.util.ArrayList<FusionPlasma.Frame>(161);
        for(int i=0;i<=160;i++){
            double at=(i%160)*CORNERS.length/160.;
            int segment=(int)at;
            double fraction=at-segment;
            double[] before=CORNERS[(segment+CORNERS.length-1)%CORNERS.length];
            double[] a=CORNERS[segment], b=CORNERS[(segment+1)%CORNERS.length];
            double[] after=CORNERS[(segment+2)%CORNERS.length];
            double x=curve(before[0],a[0],b[0],after[0],fraction),z=curve(before[2],a[2],b[2],after[2],fraction);
            double y=a[1]+(b[1]-a[1])*fraction;
            double dx=tangent(before[0],a[0],b[0],after[0],fraction),dz=tangent(before[2],a[2],b[2],after[2],fraction);
            double length=Math.sqrt(dx*dx+dz*dz);
            double nx=dz/length,nz=-dx/length;
            route.add(new FusionPlasma.Frame(new Vec3(x,y,z),new Vec3(-nz,0,nx),
                    new Vec3(nx,0,nz),new Vec3(0,1,0)));
        }
        return new FusionPlasma(route,false);
    }
    private record View(FusionClient.Transform transform, Vec3 camera, double time, String phase, double intensity) {}

    static {
        // Cache a smooth closed route through the authored chamber centers. Catmull-Rom
        // removes hard elbows without disconnecting the plasma from its enclosing chamber.
        for (int i=0;i<=SEGMENTS;i++) {
            int segment=(i%SEGMENTS)/SUBDIVISIONS;
            double fraction=(i%SUBDIVISIONS)/(double)SUBDIVISIONS;
            double[] before=CORNERS[(segment+CORNERS.length-1)%CORNERS.length];
            double[] a=CORNERS[segment], b=CORNERS[(segment+1)%CORNERS.length];
            double[] after=CORNERS[(segment+2)%CORNERS.length];
            double x=curve(before[0],a[0],b[0],after[0],fraction),z=curve(before[2],a[2],b[2],after[2],fraction);
            double y=a[1]+(b[1]-a[1])*fraction;
            double dx=tangent(before[0],a[0],b[0],after[0],fraction),dz=tangent(before[2],a[2],b[2],after[2],fraction);
            double length=Math.sqrt(dx*dx+dz*dz);
            double nx=dz/length,nz=-dx/length;
            PATH[i]=new double[]{x,y,z,nx};
            // Horizontal normal z is kept separately to avoid per-frame allocations.
            NORMAL_Z[i]=nz;
        }
        for(int i=0;i<=SIDES;i++){double a=i*Math.PI*2/SIDES;SIN[i]=Math.sin(a);COS[i]=Math.cos(a);}
    }
    private static double curve(double p0,double p1,double p2,double p3,double t){
        return .5*(2*p1+(-p0+p2)*t+(2*p0-5*p1+4*p2-p3)*t*t+(-p0+3*p1-3*p2+p3)*t*t*t);
    }
    private static double tangent(double p0,double p1,double p2,double p3,double t){
        return .5*((-p0+p2)+2*(2*p0-5*p1+4*p2-p3)*t+3*(-p0+3*p1-3*p2+p3)*t*t);
    }

    private static double[][] loadRoute(){
        try(var input=FusionEffects.class.getResourceAsStream("/assets/essenceindustry/fusion/tokamak-scene.json")){
            if(input==null)throw new IllegalStateException("Missing native tokamak route");
            var json=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var points=json.getAsJsonArray("route");
            if(points.size()<8||points.size()>64)throw new IllegalStateException("Unexpected plasma route size");
            double[][] route=new double[points.size()][3];
            for(int i=0;i<route.length;i++)for(int axis=0;axis<3;axis++)route[i][axis]=points.get(i).getAsJsonArray().get(axis).getAsDouble();
            for(int i=0;i<route.length;i++){
                double[] a=route[i],b=route[(i+1)%route.length];
                for(double value:a)if(!Double.isFinite(value))throw new IllegalStateException("Non-finite tokamak route");
                if(a[1]!=b[1]||Math.hypot(a[0]-b[0],a[2]-b[2])<.001)throw new IllegalStateException("Plasma route must be flat with distinct consecutive vertices");
            }
            return route;
        }catch(java.io.IOException ex){throw new IllegalStateException("Cannot read native tokamak route",ex);}
    }

    static void register(){
        if(registered)return;registered=true;
        NeoForge.EVENT_BUS.addListener(FusionEffects::extract);
        NeoForge.EVENT_BUS.addListener(FusionEffects::submit);
    }

    private static void extract(ExtractLevelRenderStateEvent event){
        var views=new java.util.ArrayList<View>();
        double time=event.getLevel().getGameTime()+event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for(var controller:FusionController.clientTiles(event.getLevel())){
            if(controller.isStellarator()||!controller.formed())continue;
            double intensity=controller.visualIntensity();if(intensity<=.001)continue;
            var transform=FusionClient.transform(controller,event.getCamera().position());
            if(transform.distanceSquared()>128*128||!event.getFrustum().isVisible(transform.bounds()))continue;
            views.add(new View(transform,transform.localCamera(),time,controller.visualPhase(),intensity));
        }
        event.getRenderState().setRenderData(VIEW,java.util.List.copyOf(views));
    }
    private static void submit(SubmitCustomGeometryEvent event){
        var views=event.getLevelRenderState().getRenderData(VIEW);if(views==null)return;
        if(views.isEmpty())return;
        boolean shaderPack = FusionGlowType.shaderPackActive();
        for(var view:views){
            var stack=event.getPoseStack();stack.pushPose();view.transform.apply(stack);
            if(view.transform.scale()==1){
                GROUND.submit(event,view.camera,view.time,view.intensity,shaderPack);
                stack.popPose();
                continue;
            }
            // The compact orbital core has different clearances and keeps its own sheath.
            if (shaderPack) {
                // Keep the pack's entity program and depth test. Resolve the outer emission
                // on a single layer instead of stacking translucent cylinders in the G-buffer.
                event.getSubmitNodeCollector().submitCustomGeometry(
                        stack, RenderTypes.entityTranslucentEmissive(CORE_TEXTURE, false),
                        (pose, vertices) -> drawCore(view, pose, vertices));
                event.getSubmitNodeCollector().submitCustomGeometry(
                        stack, RenderTypes.entityTranslucentEmissive(MANTLE, false),
                        (pose, vertices) -> mantle(view, pose, vertices));
                stack.popPose();
                continue;
            }
            event.getSubmitNodeCollector().submitCustomGeometry(stack,FusionGlowType.type(CORE_TEXTURE),
                (pose,vertices)->drawCore(view,pose,vertices));
            event.getSubmitNodeCollector().submitCustomGeometry(stack,FusionGlowType.type(TEXTURE),
                (pose,vertices)->{draw(view,pose,vertices,2);draw(view,pose,vertices,0);});
            event.getSubmitNodeCollector().submitCustomGeometry(stack,FusionGlowType.corona(),
                (pose,vertices)->halo(view,pose,vertices));
            stack.popPose();
        }
    }
    // Three unequal currents turn around the white core. All share its existing
    // material and depth test, including when Iris handles the emissive pass.
    private static void drawCore(View view,PoseStack.Pose pose,VertexConsumer out){
        draw(view,pose,out,1);
        if(view.intensity<.04 || view.transform.distanceSquared()>64*64)return;
        int samples=view.transform.distanceSquared()<24*24?2:1;
        FilamentPoint a=new FilamentPoint(),b=new FilamentPoint();
        for(int strand=0;strand<(samples==2?5:3);strand++){
            filamentPoint(view,0,strand,a);
            for(int i=0;i<SEGMENTS*samples;i++){
                filamentPoint(view,(i+1)/(double)samples,strand,b);
                for(int side=-1;side<=0;side++){
                    filamentVertex(pose,out,a,side);
                    filamentVertex(pose,out,a,side+1);
                    filamentVertex(pose,out,b,side+1);
                    filamentVertex(pose,out,b,side);
                }
                FilamentPoint swap=a;a=b;b=swap;
            }
        }
    }

    private static final class FilamentPoint {
        double x,y,z,dx,dy,dz;
        int color;
    }

    private static void filamentPoint(View view,double index,int strand,FilamentPoint result){
        int i=Math.min((int)index,SEGMENTS-1);
        double[] p=PATH[i],q=PATH[i+1];
        double f=index-i,arc=index/SEGMENTS*Math.PI*2;
        double drift=arc*(4+strand)-view.time*(.10+.014*strand)+strand*2.094;
        double twist=arc*(strand==1?-4:5+strand)+strand*2.094
                -view.time*(strand==1?-.083:.138)+.43*Math.sin(drift);
        double peak=.5+.36*Math.cos(drift)+.14*Math.sin(arc*11-view.time*.22);
        double radius=((switch(strand){case 0->.23;case 1->.34;case 3->.40;case 4->.255;default->.155;})+.068*peak)*view.intensity;
        double nx=p[3]+f*(q[3]-p[3]),nz=NORMAL_Z[i]+f*(NORMAL_Z[i+1]-NORMAL_Z[i]),radial=radius*Math.cos(twist);
        double x=p[0]+f*(q[0]-p[0])+nx*radial,z=p[2]+f*(q[2]-p[2])+nz*radial;
        double y=p[1]+f*(q[1]-p[1])+radius*Math.sin(twist);
        double horizontal=(view.camera.x-x)*nx+(view.camera.z-z)*nz;
        double vertical=view.camera.y-y;
        // A grazing strand fades as its projected width approaches zero.
        double scale=(strand==0?.042:strand==1?.028:.022)*(.72+peak)*view.intensity
                /Math.sqrt(horizontal*horizontal+vertical*vertical+.04);
        double dx=-nx*vertical*scale,dy=horizontal*scale,dz=-nz*vertical*scale;
        boolean warning=view.phase.equals("warning")&&index>=48&&index<60;
        int tint=warning?0xffbe63:switch(strand){case 0->0x4feaff;case 1,3->0xae83ff;case 4->0x518cff;default->0xd9fcff;};
        int color=((int)((strand>=3?18+186*peak*peak:54+183*peak)*view.intensity)<<24)|tint;
        result.x=x;result.y=y;result.z=z;
        result.dx=dx;result.dy=dy;result.dz=dz;result.color=color;
    }

    private static void filamentVertex(PoseStack.Pose pose,VertexConsumer out,FilamentPoint point,int side){
        int color=point.color;
        out.addVertex(pose,(float)(point.x+side*point.dx),(float)(point.y+side*point.dy),(float)(point.z+side*point.dz))
                .setColor(side==0?color:color&0xffffff).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULLBRIGHT).setNormal(0,1,0);
    }

    // Sample the projected emission at the local tangent. Split at every wrapped U,
    // including the last segment, because the entity sampler can clamp on Iris.
    private static void mantle(View view,PoseStack.Pose pose,VertexConsumer out){
        boolean warning=view.phase.equals("warning");
        double step=5.0/SEGMENTS;
        for(int i=0;i<SEGMENTS;i++){
            double u=i*step-view.time*.016;
            u-=Math.floor(u);
            int tint=warning&&i>=48&&i<60?0xffa23c:0xffffff;
            if(u+step>1){
                double seam=i+(1-u)/step;
                band(view,pose,out,i,seam,(float)u,1,tint);
                band(view,pose,out,seam,i+1,0,(float)(u+step-1),tint);
            }else band(view,pose,out,i,i+1,(float)u,(float)(u+step),tint);
        }
    }

    private static void band(View view,PoseStack.Pose pose,VertexConsumer out,double from,double to,float u0,float u1,int tint){
        edge(view,pose,out,from,u0,tint,false);
        edge(view,pose,out,to,u1,tint,true);
    }

    private static void edge(View view,PoseStack.Pose pose,VertexConsumer out,double at,float u,int tint,boolean reverse){
        int i=Math.min(SEGMENTS-1,(int)at);
        double f=at-i;
        var a=PATH[i];var b=PATH[i+1];
        double nx=a[3]+(b[3]-a[3])*f,nz=NORMAL_Z[i]+(NORMAL_Z[i+1]-NORMAL_Z[i])*f;
        double arc=at*(Math.PI*2/SEGMENTS);
        double surge=.5+.5*Math.cos(4*arc-.10*view.time);
        double wave=Math.sin(6*arc-.11*view.time);
        double x=a[0]+(b[0]-a[0])*f,z=a[2]+(b[2]-a[2])*f;
        double y=a[1]+.018*Math.sin(3*arc-.055*view.time);
        double radial=(view.camera.x-x)*nx+(view.camera.z-z)*nz,up=view.camera.y-y;
        // A grazing line of sight can change handedness. Collapse the strip smoothly
        // there, leaving the true three-dimensional core and helical strands visible.
        double scale=(.68+.086*surge+.035*wave)*(.55+.45*view.intensity)/Math.sqrt(radial*radial+up*up+.015);
        double dx=-nx*up*scale,dy=radial*scale,dz=-nz*up*scale;
        int color=((int)((181+65*surge)*view.intensity)<<24)|tint;
        for(int k=0;k<2;k++){
            int side=(k==0)==reverse?1:-1;
            out.addVertex(pose,(float)(x+side*dx),(float)(y+side*dy),(float)(z+side*dz))
                    .setColor(color).setUv(u,side>0?1:0).setLight(FULLBRIGHT)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setNormal(0,1,0);
        }
    }

    // One ribbon per segment. The fragment pass resolves the fine structure across it.
    private static void halo(View view,PoseStack.Pose pose,VertexConsumer vertices){
        for(int segment=0;segment<SEGMENTS;segment++){
            haloPoint(view,pose,vertices,segment,-1);
            haloPoint(view,pose,vertices,segment,1);
            haloPoint(view,pose,vertices,segment+1,1);
            haloPoint(view,pose,vertices,segment+1,-1);
        }
    }
    private static void haloPoint(View view,PoseStack.Pose pose,VertexConsumer out,int index,double offset){
        double[] p=PATH[index];
        double vx=view.camera.x-p[0],vy=view.camera.y-p[1],vz=view.camera.z-p[2];
        double tx=-NORMAL_Z[index],tz=p[3];
        double sx=-tz*vy,sy=tz*vx-tx*vz,sz=tx*vy;
        double len=Math.sqrt(sx*sx+sy*sy+sz*sz);
        if(len<.0001){sx=0;sy=1;sz=0;len=1;}
        double width=.80;
        // Uniform across the whole strip. RG preserves partial ticks over a 12 s loop.
        int clock=(int)((view.time%240)*65536/240)&65535;
        int warning=view.phase.equals("warning")&&index>=48&&index<60?255:0;
        int color=((int)(255*view.intensity)<<24)|(clock<<8)|warning;
        out.addVertex(pose,(float)(p[0]+sx/len*offset*width),(float)(p[1]+sy/len*offset*width),(float)(p[2]+sz/len*offset*width))
          .setColor(color).setUv((float)index/SEGMENTS,(float)(offset*.5+.5))
          .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(0,1,0);
    }
    private static void draw(View view,PoseStack.Pose pose,VertexConsumer vertices,int layer){
        Vector3f normal=new Vector3f();
        boolean warning=view.phase.equals("warning");
        {
            double radius=layer==0?.32:layer==1?.096*view.intensity:.51;
            // Thin white-hot spine, energetic blue filaments, soft violet outer wisps.
            // White is reserved for the core so brightness has readable depth without bloom.
            int rgb=layer==1?0xF5FAFF:layer==0?0x349FFF:0x7551DF;
            for(int segment=0;segment<SEGMENTS;segment++){
                double progress=segment/(double)SEGMENTS;
                // Broad traveling highlights communicate circulation without a blinking lamp.
                double flow=.70+.21*Math.cos(progress*Math.PI*8-view.time*.10)
                        +.09*Math.sin(progress*Math.PI*18-view.time*.23);
                int alpha=(int)((layer==0?155:layer==1?255:61)*(layer==1?1:flow)*view.intensity);
                if(alpha<1)continue;
                // Camera-facing north/east sector remains steadily amber across several bays.
                boolean warningSector=warning&&segment>=48&&segment<60;
                int segmentRgb=warningSector?(layer==1?0xFFF3D9:layer==0?0xFFA137:0xCC734A):rgb;
                if(warningSector)alpha=Math.max(alpha,layer==1?255:190);
                int color=alpha<<24|segmentRgb;
                for(int side=0;side<SIDES;side++){
                    double mid=(side+.5)*Math.PI*2/SIDES;
                    pose.transformNormal((float)(PATH[segment][3]*Math.cos(mid)),(float)Math.sin(mid),
                            (float)(NORMAL_Z[segment]*Math.cos(mid)),normal);
                    double unwrapped=progress*4-view.time*(layer==0?.013:layer==1?.018:.007)+layer*.37;
                    double u0=unwrapped-Math.floor(unwrapped),span=4d/SEGMENTS,u1=u0+span;
                    float v0=side/(float)SIDES,v1=(side+1f)/SIDES;
                    // Explicitly split the texture seam. Raw entity textures may use a clamped
                    // sampler; unbounded scrolling UVs otherwise become a uniform cyan pipe.
                    if(u1>1){
                        double split=(1-u0)/span;
                        quad(vertices,pose,segment,segment+split,side,radius,(float)u0,1,v0,v1,color,normal,view.time,layer);
                        quad(vertices,pose,segment+split,segment+1,side,radius,0,(float)(u1-1),v0,v1,color,normal,view.time,layer);
                    }else{
                        quad(vertices,pose,segment,segment+1,side,radius,(float)u0,(float)u1,v0,v1,color,normal,view.time,layer);
                    }
                }
            }
        }
    }
    private static void quad(VertexConsumer v,PoseStack.Pose pose,double from,double to,int side,double radius,
            float u0,float u1,float v0,float v1,int color,Vector3f normal,double time,int layer){
        point(v,pose,from,side,radius,u0,v0,color,normal,time,layer);
        point(v,pose,from,side+1,radius,u0,v1,color,normal,time,layer);
        point(v,pose,to,side+1,radius,u1,v1,color,normal,time,layer);
        point(v,pose,to,side,radius,u1,v0,color,normal,time,layer);
    }
    private static void point(VertexConsumer v,PoseStack.Pose pose,double path,int side,double radius,
            float u,float texV,int color,Vector3f normal,double time,int layer){
        int index=Math.min(SEGMENTS-1,(int)path);double f=path-index;
        double[] a=PATH[index],b=PATH[index+1];
        double x=a[0]+(b[0]-a[0])*f,y=a[1]+(b[1]-a[1])*f,z=a[2]+(b[2]-a[2])*f;
        double nx=a[3]+(b[3]-a[3])*f,nz=NORMAL_Z[index]+(NORMAL_Z[index+1]-NORMAL_Z[index])*f;
        // Low-amplitude coherent waves prevent a rigid pipe silhouette. Whole-frame time
        // interpolation keeps motion continuous, while the maximum envelope stays < .57.
        double phase=path/SEGMENTS*Math.PI*12-time*.11;
        radius*=1+(layer==1?.17:.08)*Math.sin(phase+layer);
        y+=(layer==1?.018:.025)*Math.sin(phase*.5+layer);
        v.addVertex(pose,(float)(x+nx*COS[side]*radius),(float)(y+SIN[side]*radius),
                (float)(z+nz*COS[side]*radius)).setColor(color).setUv(u,texV)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(normal.x,normal.y,normal.z);
    }
    private FusionEffects(){}
}
