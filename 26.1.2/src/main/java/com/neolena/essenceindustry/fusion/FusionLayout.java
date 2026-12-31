package com.neolena.essenceindustry.fusion;

import com.google.gson.JsonParser;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Authored non-rectangular membership, shared by validation and construction. */
public final class FusionLayout {
 public record Cell(BlockPos pos,String kind,int shape){}
 public static final BlockPos CONTROLLER=new BlockPos(10,4,0);
 private static final List<Cell> CELLS=load();
 private static List<Cell> load(){
  try(var stream=FusionLayout.class.getResourceAsStream("/assets/essenceindustry/fusion/tokamak-scene.json")){
   if(stream==null)throw new IllegalStateException("Missing tokamak layout");
   var json=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
   var result=new ArrayList<Cell>();var unique=new HashSet<BlockPos>();
   for(var entry:json.getAsJsonArray("blocks")){var o=entry.getAsJsonObject();var p=o.getAsJsonArray("pos");var pos=new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt());
    if(!unique.add(pos))throw new IllegalStateException("Duplicate tokamak member");
    String kind=o.get("kind").getAsString();if(kind.equals("controller")&&!pos.equals(CONTROLLER))kind="service";
    result.add(new Cell(pos,kind,o.get("shape").getAsInt()));
   }
   if(result.stream().filter(c->c.kind.equals("controller")).count()!=1)throw new IllegalStateException("Tokamak needs one controller");
   return List.copyOf(result);
  }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
 }
 public static List<Cell> cells(){return CELLS;}
 public static Rotation rotation(Direction facing){return switch(facing){case EAST->Rotation.CLOCKWISE_90;case SOUTH->Rotation.CLOCKWISE_180;case WEST->Rotation.COUNTERCLOCKWISE_90;default->Rotation.NONE;};}
 public static BlockPos position(BlockPos controller,Direction facing,BlockPos local){return controller.offset(local.subtract(CONTROLLER).rotate(rotation(facing)));}
 public static BlockState state(Cell cell){return state(cell,Direction.NORTH);}
 public static BlockState state(Cell cell,Direction facing){return FusionReactor.block(cell.kind).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing);}
 public static final BlockPos STELLARATOR_CONTROLLER=new BlockPos(20,2,-2);
 private static final List<Cell> STELLARATOR=loadStellarator();
 private static List<Cell> loadStellarator(){
  try(var stream=FusionLayout.class.getResourceAsStream("/assets/essenceindustry/fusion/stellarator-layout.json")){
   if(stream==null)throw new IllegalStateException("Missing stellarator layout");
   var result=new ArrayList<Cell>();var unique=new HashSet<BlockPos>();
   for(var entry:JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray()){
    var o=entry.getAsJsonObject();var p=o.getAsJsonArray("pos");
    var pos=new BlockPos(p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt());
    var kind=o.get("kind").getAsString();
    if(!unique.add(pos)||kind.equals("controller")!=pos.equals(STELLARATOR_CONTROLLER)
        ||pos.getX()<2||pos.getX()>40||pos.getZ() < -3||pos.getZ()>36||pos.getY()<0||pos.getY()>14)
     throw new IllegalStateException("Invalid stellarator member "+pos);
    result.add(new Cell(pos,kind,0));
   }
   if(result.size()!=2249||!unique.contains(STELLARATOR_CONTROLLER))throw new IllegalStateException("Incomplete stellarator");
   return List.copyOf(result);
  }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
 }
 public static List<Cell> stellaratorCells(){return STELLARATOR;}
 public static BlockPos stellaratorPosition(BlockPos controller,Direction facing,BlockPos local){
  return controller.offset(local.subtract(STELLARATOR_CONTROLLER).rotate(rotation(facing)));
 }
 public static BlockState stellaratorState(Cell cell,Direction facing){
  return FusionReactor.stellaratorBlock(cell.kind).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
 }
 private FusionLayout(){}
}
