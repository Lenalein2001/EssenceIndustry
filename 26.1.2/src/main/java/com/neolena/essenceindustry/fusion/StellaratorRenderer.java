package com.neolena.essenceindustry.fusion;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

/** Local mesh shared by formed machines. Immutable camera snapshots keep rendering off the server ledger. */
final class StellaratorRenderer {
    private static final ContextKey<List<View>> KEY=new ContextKey<>(Identifier.parse("essenceindustry:stellarator"));
    private static final Map<String,List<Quad>> MESH=new LinkedHashMap<>();
    private static FusionPlasma fieldMesh;
    private static final int LIGHT=0xf000f0;
    private record Quad(float[][] v,float[] normal,int color,double sector){}
    private record View(Vec3 pivot,float angle,Vec3 camera,double time,int light,StellaratorDisplay.Status status){}
    private static Identifier texture(String name){return Identifier.parse("essenceindustry:textures/block/stellarator/"+name+".png");}

    static void register(){
        loadMesh();
        NeoForge.EVENT_BUS.addListener(StellaratorRenderer::extract);
        NeoForge.EVENT_BUS.addListener(StellaratorRenderer::submit);
    }

    private static void loadMesh(){
        try(var stream=StellaratorRenderer.class.getResourceAsStream("/assets/essenceindustry/fusion/stellarator-scene.json")){
            var root=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(var entry:root.getAsJsonObject("mesh").entrySet()){
                var quads=new ArrayList<Quad>();
                for(var element:entry.getValue().getAsJsonArray()){
                    var obj=element.getAsJsonObject();
                    float[][] vertices=new float[4][3];
                    for(int a=0;a<4;a++)for(int b=0;b<3;b++)
                        vertices[a][b]=obj.getAsJsonArray("v").get(a).getAsJsonArray().get(b).getAsFloat();
                    float[] normal=new float[3];
                    for(int i=0;i<3;i++)normal[i]=obj.getAsJsonArray("n").get(i).getAsFloat();
                    double x=0,z=0;
                    for(var vertex:vertices){x+=vertex[0]-20;z+=vertex[2]-18;}
                    quads.add(new Quad(vertices,normal,(int)obj.get("color").getAsLong(),Math.atan2(z,x)*5));
                }
                MESH.put(entry.getKey(),List.copyOf(quads));
            }
            var route=new ArrayList<FusionPlasma.Frame>();
            for(var element:root.getAsJsonArray("route")){
                var obj=element.getAsJsonObject();
                route.add(new FusionPlasma.Frame(vec(obj,"p"),vec(obj,"t"),vec(obj,"u"),vec(obj,"v")));
            }
            fieldMesh=new FusionPlasma(route,true);
        }catch(Exception e){throw new IllegalStateException("Invalid stellarator geometry",e);}
    }

    private static Vec3 vec(JsonObject obj,String name){
        var a=obj.getAsJsonArray(name);
        return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
    }

    private static void extract(ExtractLevelRenderStateEvent event){
        var level=event.getLevel();
        var camera=event.getCamera().position();
        var views=new ArrayList<View>();
        double time=level.getGameTime()+event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for(var controller:FusionController.clientTiles(level)){
            if(!controller.isStellarator()||!controller.formed())continue;
            var bounds=AABB.encapsulatingFullBlocks(controller.minimum(),controller.maximum()).inflate(3);
            if(bounds.distanceToSqr(camera)>192*192||!event.getFrustum().isVisible(bounds))continue;
            float angle=(float)Math.toRadians(switch(controller.facing()){
                case EAST->-90;case SOUTH->-180;case WEST->-270;default->0;
            });
            var pivot=Vec3.atCenterOf(controller.getBlockPos());
            var local=camera.subtract(pivot).yRot(-angle).add(20.5,2.5,-1.5);
            var lightPos=controller.position(new BlockPos(20,14,18));
            int light=net.minecraft.client.renderer.LevelRenderer.getLightCoords(level,lightPos);
            var status=new StellaratorDisplay.Status(controller.visualPhase(),controller.visualIntensity(),controller.visualSteam());
            views.add(new View(pivot.subtract(camera),angle,local,time,light,status));
        }
        event.getRenderState().setRenderData(KEY,List.copyOf(views));
    }

    private static void submit(SubmitCustomGeometryEvent event){
        var views=event.getLevelRenderState().getRenderData(KEY);
        if(views==null||views.isEmpty())return;
        var stack=event.getPoseStack();
        var collector=event.getSubmitNodeCollector();
        var plasma=texture("plasma");
        boolean iris=FusionGlowType.shaderPackActive();
        for(var view:views){
            stack.pushPose();
            stack.translate(view.pivot.x,view.pivot.y,view.pivot.z);
            stack.mulPose(Axis.YP.rotation(view.angle));
            stack.translate(-20.5,-2.5,1.5);
            for(var entry:MESH.entrySet()){
                String name=entry.getKey();
                var type=switch(name){
                    case "glass"->RenderTypes.entityTranslucent(texture(name));
                    case "field","indicator"->RenderTypes.entityTranslucentEmissive(Identifier.parse("minecraft:textures/block/white_concrete.png"),false);
                    case "lights"->RenderTypes.entityTranslucentEmissive(plasma,false);
                    default->RenderTypes.entitySolid(texture(name));
                };
                collector.submitCustomGeometry(stack,type,(pose,out)->housing(entry.getValue(),pose,out,name,view));
            }
            fieldMesh.submit(event,view.camera,view.time,view.status.intensity(),iris);
            if(view.camera.distanceToSqr(20,3,-2)<48*48)
                collector.submitCustomGeometry(stack,RenderTypes.entityTranslucentEmissive(Identifier.parse("minecraft:textures/block/white_concrete.png"),false),
                    (pose,out)->StellaratorDisplay.draw(pose,out,view.status));
            stack.popPose();
        }
    }

    private static void housing(List<Quad> quads,PoseStack.Pose pose,VertexConsumer out,String group,View view){
        var normal=new Vector3f();
        boolean lightStrip=group.equals("lights");
        boolean field=group.equals("field");
        int light=lightStrip||field||group.equals("indicator")||group.equals("screen")?LIGHT:view.light;
        // Passive work lighting and reflected plasma on the vessel liner.
        if(light!=LIGHT)light=(light&0xffff0000)|Math.max(light&0xffff,(int)(5+5*view.status.intensity())<<4);
        for(var q:quads){
            pose.transformNormal(q.normal[0],q.normal[1],q.normal[2],normal);
            int color=q.color;
            if(field||lightStrip){
                double crest=.5+.5*Math.cos(q.sector-view.time*.093);
                int tint=FusionLighting.strip(view.status.phase(),view.status.intensity(),crest,true);
                int alpha=field?(view.status.phase().equals("idle")?92:216):255;
                color=(alpha<<24)|(tint&0xffffff);
            }
            // Closed machinery has outward faces. Windows and inner surfaces need both faces.
            for(int i=0;i<4;i++)emit(out,pose,q.v[i],i<2?0:1,i==0||i==3?0:1,color,light,normal);
            normal.negate();
            for(int i=3;i>=0;i--)emit(out,pose,q.v[i],i<2?0:1,i==0||i==3?0:1,color,light,normal);
        }
    }
    private static void emit(VertexConsumer out,PoseStack.Pose pose,float[] p,float u,float v,int color,int light,Vector3f n){
        out.addVertex(pose,p[0],p[1],p[2]).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(n.x,n.y,n.z);
    }

}
