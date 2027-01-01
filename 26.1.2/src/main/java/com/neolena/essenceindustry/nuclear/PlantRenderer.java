package com.neolena.essenceindustry.nuclear;

import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;

import static com.neolena.essenceindustry.nuclear.PlantEquipment.*;

/** Immutable client frame, built from tracking packets. No world access from geometry callbacks. */
final class PlantRenderer {
    private static final Identifier ATLAS=Identifier.parse("essenceindustry:textures/block/reactor/plant_instruments.png");
    private static final ContextKey<List<View>> KEY=new ContextKey<>(Identifier.parse("essenceindustry:plant_instruments"));
    private record View(Vec3 origin,Direction facing,int type,PanelReading state,boolean steam,
                        boolean front,boolean roof,int light,double phase) {}
    static void register(){
        NeoForge.EVENT_BUS.addListener(PlantRenderer::extract);
        NeoForge.EVENT_BUS.addListener(PlantRenderer::submit);
    }
    private static Vec3 origin(BlockPos pos,Direction face,Vec3 eye){
        return new Vec3(pos.getX()+.5+face.getStepX()*.5-eye.x,pos.getY()-1-eye.y,pos.getZ()+.5+face.getStepZ()*.5-eye.z);
    }
    private static void screen(List<View> views,BlockPos pos,Direction face,Vec3 eye,int type,PanelReading r,boolean steam){
        if(!face.getAxis().isHorizontal()||!r.formed())return;
        Vec3 relative=origin(pos,face,eye);
        if(relative.lengthSqr()>32*32||relative.x*face.getStepX()+relative.z*face.getStepZ()>0)return;
        views.add(new View(relative,face,type,r,steam,false,false,PlantMesh.EMISSIVE,0));
    }
    private static boolean clear(ClientLevel level,BlockPos a,BlockPos b){
        for(var p:BlockPos.betweenClosed(a,b))
            if(!level.hasChunkAt(p)||!level.isEmptyBlock(p))return false;
        return true;
    }
    // A render frame can be submitted several times in one tick, particularly with shader passes.
    // The weak key retains neither an unloaded world nor the controller through its value.
    private record Clearance(long tick,BlockPos base,Direction facing,boolean front,boolean roof){}
    private static final WeakHashMap<FuelProcessorTile,Clearance> CLEARANCE=new WeakHashMap<>();
    private static Clearance access(ClientLevel level,FuelProcessorTile tile,BlockPos base,Direction f,
                                    FuelPlantLayout.Layout shape,BlockPos top,BlockPos last){
        var old=CLEARANCE.get(tile);
        if(old!=null&&old.tick==level.getGameTime()&&old.base.equals(base)&&old.facing==f)return old;
        var p=shape.position(base,f,new BlockPos(0,0,-1));
        var q=shape.position(base,f,new BlockPos(shape.width()-1,shape.height()-1,-1));
        boolean front=true;
        for(var block:BlockPos.betweenClosed(p,q)){
            var behind=block.relative(f.getOpposite());
            int side=behind.distManhattan(base);
            // The console and conveyor port row are recessed. Pipes can use those cells.
            if(block.getY()==base.getY()&&side<shape.width()/2)continue;
            if(behind.equals(tile.getBlockPos())||!level.hasChunkAt(block)||!level.isEmptyBlock(block)){
                front=false;break;
            }
        }
        var result=new Clearance(level.getGameTime(),base,f,front,clear(level,top,last));
        CLEARANCE.put(tile,result);
        return result;
    }
    private static void extract(ExtractLevelRenderStateEvent event){
        var level=event.getLevel();
        var eye=event.getCamera().position();
        var views=new ArrayList<View>();
        double angle=(level.getGameTime()%40+event.getDeltaTracker().getGameTimeDeltaPartialTick(false))*Math.PI/20;
        for(var tile:FuelProcessorTile.clientTiles(level)){
            if(tile.isRemoved()||tile.getBlockPos().distToCenterSqr(eye)>72*72)continue;
            var r=tile.panelReading();
            if(!r.formed())continue;
            int kind=switch(tile.machine()){
                case "fuel_enricher"->ENRICHER;
                case "fuel_reprocessor"->RECOVERY;
                case "fuel_fabricator"->PRESS;
                default->-1;
            };
            if(kind<0)continue;
            var shape=tile.layout();var base=tile.layoutAnchor();var f=tile.facing();
            var lo=shape.minimum(base,f);var hi=shape.maximum(base,f);
            if(!event.getFrustum().isVisible(new AABB(lo).minmax(new AABB(hi)).inflate(1)))continue;
            screen(views,tile.getBlockPos(),NuclearPart.facing(tile.getBlockState()),eye,kind,r,false);
            var top=new BlockPos(lo.getX(),hi.getY()+1,lo.getZ());
            var space=access(level,tile,base,f,shape,top,hi.above());
            boolean front=space.front,roof=space.roof;
            if(!front&&!roof)continue;
            var lightPos=front?base.relative(f).above(2):top;
            int light=level.getBrightness(LightLayer.BLOCK,lightPos)<<4|level.getBrightness(LightLayer.SKY,lightPos)<<20;
            views.add(new View(origin(base,f,eye),f,kind,r,false,front,roof,light,r.running()?angle:0));
        }
        for(var tile:ReactorTile.clientTiles(level)){
            if(!tile.isRemoved()&&tile.getBlockPos().distToCenterSqr(eye)<32*32&&event.getFrustum().isVisible(new AABB(tile.getBlockPos())))
                screen(views,tile.getBlockPos(),tile.facing(),eye,REACTOR,tile.panelReading(),tile.activeCooling());
        }
        if(!views.isEmpty())event.getRenderState().setRenderData(KEY,List.copyOf(views));
    }
    private static void submit(SubmitCustomGeometryEvent event){
        var views=event.getLevelRenderState().getRenderData(KEY);
        if(views==null)return;
        var stack=event.getPoseStack();
        for(var v:views){
            stack.pushPose();
            stack.translate(v.origin.x,v.origin.y,v.origin.z);
            stack.mulPose(Axis.YP.rotationDegrees(switch(v.facing){case NORTH->180;case EAST->90;case WEST->-90;default->0;}));
            event.getSubmitNodeCollector().submitCustomGeometry(stack,RenderTypes.entityCutout(ATLAS),(pose,out)->{
                var mesh=new PlantMesh(pose,out,v.light);
                if(v.front||v.roof)PlantEquipment.draw(mesh,v.type,v.front,v.roof,v.state,v.phase);
                else display(mesh,v);
            });
            stack.popPose();
        }
    }
    private static String status(PanelReading r,boolean reactor){
        if(r.running())return "RUN";
        if(!reactor)return switch(r.status()){
            case 1->"INPUT";case 2->"FULL";case 3->"FAULT";case 4->"LOW FE";case 9->"PAUSED";default->"IDLE";
        };
        var states=ReactorCore.Status.values();
        if(r.status()<0||r.status()>=states.length)return "CHECK";
        return switch(states[r.status()]){
            case OFF->"OFF";case NO_FUEL->"EMPTY";case RODS_INSERTED->"RODS";
            case WASTE_FULL->"WASTE";case ENERGY_FULL,STEAM_FULL->"FULL";
            case THERMAL_TRIP->"HOT";case REDSTONE_PAUSED->"PAUSED";case COOLANT_MISSING->"DRY";
            default->"CHECK";
        };
    }
    private static void display(PlantMesh m,View v){
        var r=v.state;boolean reactor=v.type==REACTOR;
        int accent=tint(v.type),white=0xe6f8ff;
        // Front glass is inset .59/16. Keep the opaque backplate and glyphs inside its bezel.
        m.face(-.327,1.366,-.033,.654,.449,0x08151f);
        // Beyond reading distance use a large percentage and a single high-contrast status.
        // Fine strokes otherwise shimmer in motion under temporal antialiasing.
        double range=v.origin.add(0,1.56,0).lengthSqr();
        String status=status(r,reactor);
        String value=Math.clamp(r.progress()/10,0,100)+"%";
        if(range>20){
            String large=r.running()?value:status;
            double size=Math.min(.025,.56/(6*large.length()-1));
            int color=r.running()?accent:0xffbf62;
            m.text(large,-size*(6*large.length()-1)/2,1.59,-.025,size,0xebfcff);
            m.face(-.29,1.429,-.028,.58,.07,0x263645);
            if(r.progress()>0)m.face(-.29,1.429,-.022,.58*Math.clamp(r.progress(),0,1000)/1000d,.07,color);
            return;
        }
        m.text(switch(v.type){case REACTOR->"CORE";case PRESS->"PRESS";case RECOVERY->"RECOVER";default->"ENRICH";},
            -.297,1.711,-.027,.007,accent);
        m.text(status,.30-status.length()*.042,1.711,-.027,.007,r.running()?0x7cf2b6:0xffbf62);
        m.text(reactor?"FUEL":"JOB",-.295,1.601,-.027,.009,white);
        m.text(value,.30-value.length()*.075,1.59,-.027,.0125,white);
        m.face(-.296,1.515,-.028,.592,.038,0x30404c);
        if(r.progress()>0)m.face(-.296,1.515,-.023,.592*Math.clamp(r.progress(),0,1000)/1000d,.038,accent);
        String unit=!reactor?" FE":v.steam?" mB/t":" FE/t";
        String digits=Integer.toString(r.energy());
        var grouped=new StringBuilder(18);
        for(int i=0;i<digits.length();i++){
            if(i!=0&&(digits.length()-i)%3==0)grouped.append(',');
            grouped.append(digits.charAt(i));
        }
        String energy=grouped.append(unit).toString();
        m.text(energy,-.295,1.402,-.027,Math.min(.009,.59/(6*energy.length())),0xa9d2de);
    }
    private PlantRenderer(){}
}
