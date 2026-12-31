package com.neolena.essenceindustry.fusion;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

/** Cached local compound-beveled vessel mesh, shared across formed reactors. */
final class FusionHousing {
 private static final Identifier STEEL=Identifier.parse("essenceindustry:textures/block/tokamak/steel.png");
 private static final Identifier DARK=Identifier.parse("essenceindustry:textures/block/tokamak/dark.png");
 private static final Identifier LIGHT=Identifier.parse("essenceindustry:textures/block/tokamak/plasma.png");
 private static final Identifier GLASS=Identifier.parse("essenceindustry:textures/block/tokamak/glass.png");
 private static final ContextKey<List<View>> KEY=new ContextKey<>(Identifier.parse("essenceindustry:tokamak_housing"));

 private static final double[][] CROSS={{1.7,.95},{1.35,1.4},{.9,1.65},{-.9,1.65},{-1.35,1.4},{-1.7,.95},
  {-1.7,-.95},{-1.35,-1.4},{-.9,-1.65},{.9,-1.65},{1.35,-1.4},{1.7,-.95}};
 private static final List<Quad> ARMOR=new ArrayList<>(),TRIM=new ArrayList<>(),WINDOWS=new ArrayList<>(),LIGHTS=new ArrayList<>(),DECK=new ArrayList<>(),LINER=new ArrayList<>(),COVERS=new ArrayList<>(),HARDWARE=new ArrayList<>();
 private static final List<Integer> LINER_ENDS=new ArrayList<>();
 private record Vertex(float x,float y,float z){}
 private record Quad(Vertex a,Vertex b,Vertex c,Vertex d,float nx,float ny,float nz,float u0,float v0,float u1,float v1){
  Quad(Vertex a,Vertex b,Vertex c,Vertex d,float nx,float ny,float nz){this(a,b,c,d,nx,ny,nz,0,0,1,1);}
 }
 private record View(FusionClient.Transform transform,int light,double intensity,String phase,double time){}
 static void register(){build();NeoForge.EVENT_BUS.addListener(FusionHousing::extract);NeoForge.EVENT_BUS.addListener(FusionHousing::submit);}
 private static void build(){
  try(var reader=new java.io.InputStreamReader(FusionHousing.class.getResourceAsStream("/assets/essenceindustry/fusion/tokamak-scene.json"),java.nio.charset.StandardCharsets.UTF_8)){
   var route=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("route");
   int n=route.size();double[][] points=new double[n][3];
   for(int i=0;i<n;i++)for(int j=0;j<3;j++)points[i][j]=route.get(i).getAsJsonArray().get(j).getAsDouble();
   for(int segment=0;segment<n;segment++)for(int panel=0;panel<2;panel++){
    double from=panel*.5,to=from+.5;
    // Plasma-facing cassette tiles: sloping targets flank the recessed exhaust channel.
    for(int tile=0;tile<4;tile++){
     double begin=from+.012+tile*.12,end=begin+.105;
     for(int target:new int[]{7,9})LINER.add(quad(points,segment,begin,end,target,.08,.92,-.075));
     LINER.add(quad(points,segment,begin,end,8,.06,.34,-.09));
     LINER.add(quad(points,segment,begin,end,8,.66,.94,-.09));
     TRIM.add(quad(points,segment,begin,end,8,.39,.61,-.065));
     // Small upper shielding cassettes mirror the vessel curvature.
     for(int upper:new int[]{1,3})LINER.add(quad(points,segment,begin,end,upper,.1,.9,-.055));
    }
    // Diagnostic aperture on selected inner upper panels, above the plasma envelope.
    if(segment%4==1){
     TRIM.add(quad(points,segment,from+.16,from+.34,4,.30,.75,-.07));
     LINER.add(quad(points,segment,from+.20,from+.30,4,.4,.65,-.08));
    }
    LINER_ENDS.add(LINER.size());
    for(int face=0;face<CROSS.length;face++){
     boolean window=face==5||face==11;
     if(window)WINDOWS.add(quad(points,segment,from,to,face,0,1,-.035));
     else if(face==2)serviceBay(points,segment,from,to);
     else surface(ARMOR,points,segment,from,to,face,0,1,0);
     if(!window){
      if(face==1)ventBank(points,segment,from);
      if(face==8)extrude(COVERS,TRIM,points,segment,from+.09,to-.09,face,.2,.8,.002,.045);
      // Structural straps align across adjacent shoulder faces rather than appearing as block borders.
      if(face!=2)extrude(TRIM,ARMOR,points,segment,from+.004,from+.027,face,0,1,.002,.062);
     }else{
      TRIM.add(quad(points,segment,from,from+.018,face,0,1,.012));
      TRIM.add(quad(points,segment,from,to,face,0,.08,.012));
      TRIM.add(quad(points,segment,from,to,face,.92,1,.012));
      // Recessed segmented luminaires illuminate the chamber visually without world-light updates.
      LIGHTS.add(quad(points,segment,from+.055,to-.055,face,.035,.055,.018));
      LIGHTS.add(quad(points,segment,from+.055,to-.055,face,.945,.965,.018));
     }
    }
   }
  }catch(Exception ex){throw new IllegalStateException("Could not create tokamak housing mesh",ex);}
 }
 /** Repeated removable access lids sit inside a real recessed deck bay. */
 private static void serviceBay(double[][] p,int seg,double from,double to){
  int face=2;double f0=from+.04,f1=to-.04,t0=.10,t1=.90;
  surface(ARMOR,p,seg,from,f0,face,0,1,0);surface(ARMOR,p,seg,f1,to,face,0,1,0);
  surface(ARMOR,p,seg,f0,f1,face,0,t0,0);surface(ARMOR,p,seg,f0,f1,face,t1,1,0);
  double i0=f0+.022,i1=f1-.022,j0=t0+.055,j1=t1-.055;
  ring(ARMOR,p,seg,face,f0,f1,t0,t1,0,i0,i1,j0,j1,-.10);
  surface(TRIM,p,seg,i0,i1,face,j0,j1,-.10);
  // Dark gasket is exposed around the raised, removable inspection lid.
  extrude(TRIM,TRIM,p,seg,from+.09,to-.09,face,.24,.76,-.098,-.035);
  extrude(COVERS,ARMOR,p,seg,from+.105,to-.105,face,.27,.73,-.033,.035);
  for(double f:new double[]{from+.125,to-.15})for(double t:new double[]{.31,.65}){
   extrude(TRIM,TRIM,p,seg,f-.006,f+.031,face,t-.01,t+.05,.036,.045);
   extrude(HARDWARE,TRIM,p,seg,f,f+.025,face,t,t+.04,.046,.078);
  }
  // A recessed grip with two brackets is recognizable at close range without extra emissive dots.
  extrude(TRIM,TRIM,p,seg,from+.208,from+.292,face,.43,.57,.036,.043);
  for(double t:new double[]{.43,.55})extrude(HARDWARE,TRIM,p,seg,from+.231,from+.269,face,t,t+.02,.044,.105);
  extrude(HARDWARE,TRIM,p,seg,from+.231,from+.269,face,.45,.55,.081,.105);
  // Paired recessed guides on the two deck shoulders. Kept off the handle and bolts.
  for(double y:new double[]{.032,.936}){
   TRIM.add(quad(p,seg,from+.107,to-.107,face,y-.009,y+.041,.004));
   DECK.add(quad(p,seg,from+.119,to-.119,face,y,y+.032,.008));
  }
  // One continuous proud rib per bay follows the deck and shoulder joints.
  extrude(TRIM,ARMOR,p,seg,from+.004,from+.027,face,0,1,.002,.095);
 }
 private static void ventBank(double[][] p,int seg,double from){
  int face=1;
  extrude(TRIM,ARMOR,p,seg,from+.075,from+.425,face,.14,.86,.002,.038);
  for(int i=0;i<4;i++){
   double f=from+.11+i*.075;
   Vertex a=vertex(p,seg,f,face,.23,.11),b=vertex(p,seg,f,face,.77,.11),
    c=vertex(p,seg,f+.043,face,.77,.043),d=vertex(p,seg,f+.043,face,.23,.043);
   tiled(COVERS,a,b,c,d);
   Vertex aa=vertex(p,seg,f,face,.23,.039),bb=vertex(p,seg,f,face,.77,.039);
   tiled(ARMOR,aa,bb,b,a);tiled(TRIM,aa,a,d,vertex(p,seg,f+.043,face,.23,.039));
   tiled(TRIM,bb,vertex(p,seg,f+.043,face,.77,.039),c,b);
  }
 }
 private static void surface(List<Quad> out,double[][] p,int seg,double f0,double f1,int face,double t0,double t1,double off){
  tiled(out,vertex(p,seg,f0,face,t0,off),vertex(p,seg,f0,face,t1,off),vertex(p,seg,f1,face,t1,off),vertex(p,seg,f1,face,t0,off));
 }
 private static void extrude(List<Quad> top,List<Quad> side,double[][] p,int seg,double f0,double f1,int face,double t0,double t1,double bottom,double height){
  Vertex a=vertex(p,seg,f0,face,t0,height),b=vertex(p,seg,f0,face,t1,height),c=vertex(p,seg,f1,face,t1,height),d=vertex(p,seg,f1,face,t0,height);
  Vertex aa=vertex(p,seg,f0,face,t0,bottom),bb=vertex(p,seg,f0,face,t1,bottom),cc=vertex(p,seg,f1,face,t1,bottom),dd=vertex(p,seg,f1,face,t0,bottom);
  tiled(top,a,b,c,d);tiled(side,aa,bb,b,a);tiled(side,bb,cc,c,b);tiled(side,cc,dd,d,c);tiled(side,dd,aa,a,d);
 }
 private static void ring(List<Quad> out,double[][] p,int seg,int face,double f0,double f1,double t0,double t1,double off,double i0,double i1,double j0,double j1,double in){
  Vertex a=vertex(p,seg,f0,face,t0,off),b=vertex(p,seg,f0,face,t1,off),c=vertex(p,seg,f1,face,t1,off),d=vertex(p,seg,f1,face,t0,off);
  Vertex aa=vertex(p,seg,i0,face,j0,in),bb=vertex(p,seg,i0,face,j1,in),cc=vertex(p,seg,i1,face,j1,in),dd=vertex(p,seg,i1,face,j0,in);
  tiled(out,a,b,bb,aa);tiled(out,b,c,cc,bb);tiled(out,c,d,dd,cc);tiled(out,d,a,aa,dd);
 }
 /** Crop off the generic casing border and tile at 16 texture pixels per world block.
  * Each mesh patch covers at most one block so UVs never reach clamped texture edges. */
 private static void tiled(List<Quad> out,Vertex a,Vertex b,Vertex c,Vertex d){
  int cols=Math.max(1,(int)Math.ceil(Math.max(distance(a,d),distance(b,c)))),rows=Math.max(1,(int)Math.ceil(Math.max(distance(a,b),distance(d,c))));
  for(int col=0;col<cols;col++)for(int row=0;row<rows;row++){
   float u0=col/(float)cols,u1=(col+1f)/cols,v0=row/(float)rows,v1=(row+1f)/rows;
   Vertex aa=bilinear(a,b,c,d,u0,v0),bb=bilinear(a,b,c,d,u0,v1),cc=bilinear(a,b,c,d,u1,v1),dd=bilinear(a,b,c,d,u1,v0);
   var normal=new Vector3f(bb.x-aa.x,bb.y-aa.y,bb.z-aa.z).cross(new Vector3f(dd.x-aa.x,dd.y-aa.y,dd.z-aa.z)).normalize();
   out.add(new Quad(aa,bb,cc,dd,normal.x,normal.y,normal.z,.25f,.25f,.25f+(float)distance(aa,dd)*.5f,.25f+(float)distance(aa,bb)*.5f));
  }
 }
 private static double distance(Vertex a,Vertex b){return Math.sqrt((a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y)+(a.z-b.z)*(a.z-b.z));}
 private static Vertex bilinear(Vertex a,Vertex b,Vertex c,Vertex d,float u,float v){
  return new Vertex((1-u)*((1-v)*a.x+v*b.x)+u*((1-v)*d.x+v*c.x),(1-u)*((1-v)*a.y+v*b.y)+u*((1-v)*d.y+v*c.y),(1-u)*((1-v)*a.z+v*b.z)+u*((1-v)*d.z+v*c.z));
 }
 private static Quad quad(double[][] points,int seg,double f0,double f1,int face,double t0,double t1,double offset){
  Vertex a=vertex(points,seg,f0,face,t0,offset),b=vertex(points,seg,f0,face,t1,offset),c=vertex(points,seg,f1,face,t1,offset),d=vertex(points,seg,f1,face,t0,offset);
  var u=new Vector3f(b.x-a.x,b.y-a.y,b.z-a.z);var v=new Vector3f(d.x-a.x,d.y-a.y,d.z-a.z);var normal=u.cross(v).normalize();
  return new Quad(a,b,c,d,normal.x,normal.y,normal.z);
 }
 private static Vertex vertex(double[][] points,int seg,double f,int face,double t,double offset){
  double[] p=points[seg],q=points[(seg+1)%points.length],a=CROSS[face],b=CROSS[(face+1)%CROSS.length];
  double x=p[0]+(q[0]-p[0])*f,z=p[2]+(q[2]-p[2])*f;
  double nx0=p[0]-11.5,nz0=p[2]-11.5,l0=Math.hypot(nx0,nz0),nx1=q[0]-11.5,nz1=q[2]-11.5,l1=Math.hypot(nx1,nz1);
  double nx=(1-f)*nx0/l0+f*nx1/l1,nz=(1-f)*nz0/l0+f*nz1/l1;
  double r=a[0]+(b[0]-a[0])*t,dy=a[1]+(b[1]-a[1])*t;
  double length=Math.hypot(r,dy);r+=r/length*offset;dy+=dy/length*offset;
  return new Vertex((float)(x+nx*r),(float)(p[1]+dy),(float)(z+nz*r));
 }
 private static void extract(ExtractLevelRenderStateEvent e){
  var views=new ArrayList<View>();
  double time=e.getLevel().getGameTime()+e.getDeltaTracker().getGameTimeDeltaPartialTick(false);
  for(var controller:FusionController.clientTiles(e.getLevel())){
   if(controller.isStellarator()||!controller.formed())continue;
   var transform=FusionClient.transform(controller,e.getCamera().position());
   if(!e.getFrustum().isVisible(transform.bounds())||transform.distanceSquared()>192*192)continue;
   var lightPos=controller.position(new BlockPos(11,8,11));
   int light=e.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK,lightPos)<<4
    |e.getLevel().getBrightness(net.minecraft.world.level.LightLayer.SKY,lightPos)<<20;
   views.add(new View(transform,light,controller.visualIntensity(),controller.visualPhase(),time));
  }
  e.getRenderState().setRenderData(KEY,List.copyOf(views));
 }
 private static void submit(SubmitCustomGeometryEvent e){
  var views=e.getLevelRenderState().getRenderData(KEY);if(views==null)return;
  for(var view:views){
   var stack=e.getPoseStack();stack.pushPose();view.transform.apply(stack);
   // Under Iris the sky sample can fall to almost black at midnight. Add local bounce
   // along the jacket while leaving the foundations and distant terrain in shadow.
   int jacket=view.transform.scale()!=1?view.light:(view.light&0xffff0000)|
       Math.max(view.light&0xffff,((int)(5+6*view.intensity))<<4);
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entitySolid(STEEL),(pose,v)->draw(ARMOR,pose,v,jacket));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entitySolid(DARK),(pose,v)->draw(TRIM,pose,v,jacket));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entitySolid(STEEL),(pose,v)->drawColor(COVERS,pose,v,jacket,0xffc5cdd0));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entitySolid(STEEL),(pose,v)->drawColor(HARDWARE,pose,v,jacket,0xffe5e9e7));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entityTranslucent(GLASS),(pose,v)->draw(WINDOWS,pose,v,view.light));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entitySolid(STEEL),(pose,v)->drawLiner(view,pose,v));
   e.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entityTranslucentEmissive(LIGHT,false),
       (pose,v)->drawLights(view,pose,v));
   stack.popPose();
  }
 }
 // Light only the inward-facing blanket tiles. Reuse the flow phase instead of
 // emitting world-light updates or making the whole steel housing fullbright.
 private static void drawLiner(View view,PoseStack.Pose pose,VertexConsumer out){
  if(view.intensity<=.001){drawColor(LINER,pose,out,view.light,0xffb9b7ac);return;}
  Vector3f normal=new Vector3f();
  int first=0;
  for(int bay=0;bay<LINER_ENDS.size();bay++){
   int end=LINER_ENDS.get(bay);
   double arc=(bay+.5)/LINER_ENDS.size();
   double crest=.5+.5*Math.cos(arc*Math.PI*8-view.time*.10);
   double power=view.intensity*(.54+.46*crest);
   int color=0xff000000|((int)(185-51*power)<<16)|((int)(183+31*power)<<8)|(int)(172+83*power);
   if(view.phase.equals("warning")&&arc>=.75&&arc<.9375)color=0xfff1a05b;
   int light=(view.light&0xffff0000)|Math.max(view.light&0xffff,((int)(14*power))<<4);
   for(int k=first;k<end;k++)drawPanel(LINER.get(k),pose,out,light,color,normal,true);
   first=end;
  }
 }
 // The four window strips per half-bay share the same travelling maximum
 // as the plasma sheath. Idle machinery keeps a dim blue inspection light.
 private static void drawLights(View view,PoseStack.Pose pose,VertexConsumer out){
  Vector3f normal=new Vector3f();
  for(int i=0;i<LIGHTS.size();i+=4){
   double progress=(i+2.)/LIGHTS.size();
   double crest=.5+.5*Math.cos(progress*Math.PI*8-view.time*.10);
   double power=Math.clamp(view.intensity,0.,1.)*(.46+.54*crest*crest);
   int color=0xff000000|((int)(42+152*power)<<16)|((int)(78+169*power)<<8)|(int)(101+154*Math.sqrt(power));
   if(view.phase.equals("warning"))color=progress>=.75&&progress<.9375?0xffffc170:0xffbc6329;
   if(view.transform.scale()==1)color=FusionLighting.strip(view.phase,view.intensity,crest,false);
   if(view.transform.scale()==1){
    int bay=i/4;
    for(int j=2*bay;j<2*bay+2;j++)drawPanel(DECK.get(j),pose,out,0xf000f0,color,normal,false);
   }
   for(int strip=0;strip<4;strip++){
    var q=LIGHTS.get(i+strip);
    pose.transformNormal(q.nx,q.ny,q.nz,normal);
    emit(q.a,q.u0,q.v0,pose,out,normal,0xf000f0,color);
    emit(q.b,q.u0,q.v1,pose,out,normal,0xf000f0,color);
    emit(q.c,q.u1,q.v1,pose,out,normal,0xf000f0,color);
    emit(q.d,q.u1,q.v0,pose,out,normal,0xf000f0,color);
   }
  }
 }
 private static void draw(List<Quad> quads,PoseStack.Pose pose,VertexConsumer out,int light){
  drawColor(quads,pose,out,light,0xffffffff);
 }
 private static void drawColor(List<Quad> quads,PoseStack.Pose pose,VertexConsumer out,int light,int color){
  Vector3f normal=new Vector3f();for(var q:quads)drawPanel(q,pose,out,light,color,normal,quads!=WINDOWS);
 }
 private static void drawPanel(Quad q,PoseStack.Pose pose,VertexConsumer out,int light,int color,Vector3f normal,boolean twoSided){
   pose.transformNormal(q.nx,q.ny,q.nz,normal);
   emit(q.a,q.u0,q.v0,pose,out,normal,light,color);emit(q.b,q.u0,q.v1,pose,out,normal,light,color);emit(q.c,q.u1,q.v1,pose,out,normal,light,color);emit(q.d,q.u1,q.v0,pose,out,normal,light,color);
   if(twoSided){normal.negate();emit(q.d,q.u1,q.v0,pose,out,normal,light,color);emit(q.c,q.u1,q.v1,pose,out,normal,light,color);emit(q.b,q.u0,q.v1,pose,out,normal,light,color);emit(q.a,q.u0,q.v0,pose,out,normal,light,color);}
 }
 private static void emit(Vertex v,float u,float t,PoseStack.Pose pose,VertexConsumer out,Vector3f normal,int light,int color){
  out.addVertex(pose,v.x,v.y,v.z).setColor(color).setUv(u,t).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal.x,normal.y,normal.z);
 }
 private FusionHousing(){}
}
