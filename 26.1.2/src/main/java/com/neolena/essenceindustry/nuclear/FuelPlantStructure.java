package com.neolena.essenceindustry.nuclear;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;

/** A complete candidate is validated before any formed visual state changes. */
public final class FuelPlantStructure {
 public record Result(int status,BlockPos issue,String component,int found,int required){public Result(int status,BlockPos issue){this(status,issue,"",0,0);}public boolean valid(){return status==0;}}
 public static Result check(ServerLevel level,BlockPos controller,Direction facing,String machine){
  var tile=level.getBlockEntity(controller);var anchor=tile==null?controller:com.neolena.essenceindustry.blueprint.ControllerPlacement.anchor(tile);
  return checkAt(level,controller,anchor,facing,machine);
 }
 private static Result checkAt(ServerLevel level,BlockPos controller,BlockPos anchor,Direction facing,String machine){
  var scan=new Scan(level,controller,anchor,facing,machine);while(scan.result==null)scan.step(256);return scan.result;
 }
 /** One unit is one visited world position; no chunk is requested by the scanner. */
 public static final class Scan {
  private final ServerLevel level;private final BlockPos controller,anchor;private final Direction facing;private final String machine;
  private final FuelPlantLayout.Layout layout;private final Map<String,Integer> required=new HashMap<>(),found=new HashMap<>();
  private int inputs,outputs,cursor;private Result result;private final List<BlockPos> ports=new ArrayList<>();
  public Scan(ServerLevel level,BlockPos controller,BlockPos anchor,Direction facing,String machine){
   this.level=level;this.controller=controller;this.anchor=anchor;this.facing=facing;this.machine=machine;
   layout=FuelPlantLayout.get(machine);for(var cell:layout.cells())if(!shellSite(layout,cell))required.merge(cell.kind(),1,Integer::sum);
  }
  public Result result(){return result;}public List<BlockPos> ports(){return List.copyOf(ports);}
  public int step(int allowance){int used=0;while(result==null&&used<allowance&&cursor<layout.width()*layout.depth()*layout.height()){
   int index=cursor++;int x=index%layout.width(),z=index/layout.width()%layout.depth(),y=index/(layout.width()*layout.depth());used++;
   inspect(x,y,z);
  }
  if(result==null&&cursor==layout.width()*layout.depth()*layout.height()){
   for(var entry:new TreeMap<>(required).entrySet())if(found.getOrDefault(entry.getKey(),0).intValue()!=entry.getValue().intValue()){result=new Result(13,controller,entry.getKey(),found.getOrDefault(entry.getKey(),0),entry.getValue());break;}
   if(result==null)result=new Result(inputs==0?10:outputs==0?11:0,controller);
   if(result.valid()&&NuclearOwners.conflict(level,controller,layout.minimum(anchor,facing),layout.maximum(anchor,facing)))result=new Result(8,controller);
  }return used;}
  private void inspect(int x,int y,int z){
   var pos=layout.position(anchor,facing,new BlockPos(x,y,z));if(!level.isLoaded(pos)){result=new Result(7,pos);return;}
   var state=level.getBlockState(pos);String kind=NuclearReactor.kind(state);
   boolean boundary=x==0||x==layout.width()-1||y==0||y==layout.height()-1||z==0||z==layout.depth()-1;
   if(pos.equals(controller)){if(!boundary||state.getBlock()!=FuelPlantLayout.block(machine,"controller"))result=new Result(5,pos);return;}
   if(boundary){
    if(NuclearReactor.PORTS.contains(kind)){ports.add(pos.immutable());String role=NuclearReactor.role(state);if(role.equals("fuel_input"))inputs++;else if(role.equals("waste_output"))outputs++;return;}
    if(Set.of("casing","frame","pressure_panel","glass","roof_window").contains(kind))return;
    if(kind.equals("actuator")&&required.containsKey(kind)&&y==layout.height()-1){found.merge(kind,1,Integer::sum);return;}
    result=new Result(5,pos);return;
   }
   if(state.isAir())return;
   if(!required.containsKey(kind)||kind.equals("actuator")){result=new Result(6,pos);return;}
   found.merge(kind,1,Integer::sum);
  }
 }
 public static boolean shellSite(FuelPlantLayout.Layout l,FuelPlantLayout.Cell c){
  var p=c.local();boolean boundary=p.getX()==0||p.getX()==l.width()-1||p.getY()==0||p.getY()==l.height()-1||p.getZ()==0||p.getZ()==l.depth()-1;
  return boundary&&(Set.of("controller","casing","frame","pressure_panel","glass","roof_window").contains(c.kind())||NuclearReactor.PORTS.contains(c.kind()));
 }
 private static boolean controllerSite(FuelPlantLayout.Layout l,FuelPlantLayout.Cell c){var p=c.local();return shellSite(l,c)&&p.getY()>0&&p.getY()<l.height()-1&&((p.getX()==0||p.getX()==l.width()-1)^(p.getZ()==0||p.getZ()==l.depth()-1));}
 /** Controller-location discovery shares the same budget as membership checking. */
 public static final class Search {
  private record Candidate(BlockPos anchor,Direction facing){}
  private final ServerLevel level;private final BlockPos controller;private final String machine;
  private final List<Candidate> candidates;private int index;private Scan scan;private Result initial,result;private BlockPos min,max;
  public Search(ServerLevel level,BlockPos controller,BlockPos anchor,Direction facing,String machine,boolean discover){
   this.level=level;this.controller=controller;this.machine=machine;
   var all=new LinkedHashSet<Candidate>();all.add(new Candidate(anchor,facing));var layout=FuelPlantLayout.get(machine);
   if(discover)for(var face:Direction.Plane.HORIZONTAL)for(var cell:layout.cells())if(cell.kind().equals("controller")||controllerSite(layout,cell))
    all.add(new Candidate(controller.subtract(layout.position(BlockPos.ZERO,face,cell.local())),face));
   candidates=List.copyOf(all);scan=create();
   for(var c:candidates){var a=layout.minimum(c.anchor(),c.facing());var b=layout.maximum(c.anchor(),c.facing());
    min=min==null?a:new BlockPos(Math.min(min.getX(),a.getX()),Math.min(min.getY(),a.getY()),Math.min(min.getZ(),a.getZ()));
    max=max==null?b:new BlockPos(Math.max(max.getX(),b.getX()),Math.max(max.getY(),b.getY()),Math.max(max.getZ(),b.getZ()));}
  }
  private Scan create(){var c=candidates.get(index);return new Scan(level,controller,c.anchor(),c.facing(),machine);}
  public int step(int allowance){int used=0;while(result==null&&used<allowance){
   used+=scan.step(allowance-used);if(scan.result()==null)break;
   if(index==0)initial=scan.result();
   if(scan.result().valid()){result=scan.result();break;}
   if(++index==candidates.size()){index=0;result=initial;break;}scan=create();
  }return used;}
  public Result result(){return result;}public BlockPos anchor(){return candidates.get(index).anchor();}public Direction facing(){return candidates.get(index).facing();}
  public BlockPos minimum(){return min;}public BlockPos maximum(){return max;}
  public boolean contains(BlockPos p){return p.getX()>=min.getX()&&p.getX()<=max.getX()&&p.getY()>=min.getY()&&p.getY()<=max.getY()&&p.getZ()>=min.getZ()&&p.getZ()<=max.getZ();}
  public List<BlockPos> ports(){return result!=null&&result.valid()?scan.ports():List.of();}
 }
 /** Small fixed plants can search every eligible wall panel, testing exact interiors before accepting. */
 public static boolean discover(FuelProcessorTile tile){
  if(!(tile.getLevel() instanceof ServerLevel level))return false;var l=tile.layout();var actual=tile.getBlockPos();
  for(var face:Direction.Plane.HORIZONTAL)for(var c:l.cells())if(c.kind().equals("controller")||controllerSite(l,c)){
   var offset=l.position(BlockPos.ZERO,face,c.local());var anchor=actual.subtract(offset);
   if(checkAt(level,actual,anchor,face,tile.machine()).valid()){com.neolena.essenceindustry.blueprint.ControllerPlacement.set(tile,anchor);com.neolena.essenceindustry.blueprint.ControllerPlacement.setFacing(tile,face);return true;}
  }return false;
 }
 public static void visuals(ServerLevel level,BlockPos controller,Direction facing,String machine,boolean formed,boolean running){
  var layout=FuelPlantLayout.get(machine);
  var tile=level.getBlockEntity(controller);var anchor=tile==null?controller:com.neolena.essenceindustry.blueprint.ControllerPlacement.anchor(tile);
  var min=layout.minimum(anchor,facing);var max=layout.maximum(anchor,facing);
  for(var pos:BlockPos.betweenClosed(min,max)){
   if(pos.equals(controller)||!level.isLoaded(pos))continue;var state=level.getBlockState(pos);
   if(!(state.getBlock() instanceof NuclearPart))continue;
   var next=FuelPlantLayout.property(state,"powered",Boolean.toString(formed&&running));
   if(next.hasProperty(NuclearPart.SHELL)){
    int mask=0;if(formed){if(pos.getX()==min.getX())mask|=1;if(pos.getX()==max.getX())mask|=2;if(pos.getY()==min.getY())mask|=4;if(pos.getY()==max.getY())mask|=8;if(pos.getZ()==min.getZ())mask|=16;if(pos.getZ()==max.getZ())mask|=32;}
    next=next.setValue(NuclearPart.SHELL,mask);
   }
   next=NuclearPart.connected(next,level,pos);
   if(next!=state)level.setBlock(pos,next,2);
  }
 }

 private FuelPlantStructure(){}
}
