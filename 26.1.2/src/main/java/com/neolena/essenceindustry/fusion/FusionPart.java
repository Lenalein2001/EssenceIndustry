package com.neolena.essenceindustry.fusion;

import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import com.neolena.essenceindustry.nuclear.NuclearOwners;

public class FusionPart extends TransparentBlock {
 public static final BooleanProperty FORMED=BooleanProperty.create("formed");
 public static final IntegerProperty SHAPE=IntegerProperty.create("shape",0,511);
 public final String kind;
 FusionPart(String kind,Properties p){super(p.noOcclusion().strength(5,20).sound(SoundType.METAL));this.kind=kind;registerDefaultState(defaultBlockState().setValue(FORMED,false).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));}
 @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){if(this instanceof Stellarator)b.add(FORMED,BlockStateProperties.HORIZONTAL_FACING);else b.add(FORMED,SHAPE,BlockStateProperties.HORIZONTAL_FACING);}
 @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());}
 @Override protected void onPlace(BlockState s,Level l,BlockPos p,BlockState old,boolean moving){super.onPlace(s,l,p,old,moving);if(!l.isClientSide()&&!old.is(s.getBlock()))NuclearOwners.changed(l,p);}
 @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){var host=NuclearOwners.at(l,p);if(host!=null&&host.formed()){if(!l.isClientSide())host.open(who);return InteractionResult.SUCCESS;}return InteractionResult.PASS;}
 // The formed vessel is a single mesh. These parts need no per-block mesh index.
 interface Stellarator {}
 static final class StellarPart extends FusionPart implements Stellarator {
  StellarPart(String kind,Properties p){super(kind,p);}
 }
 static final class StellarController extends Controller implements Stellarator {
  StellarController(Properties p){super(p);}
 }
 static final class StellarPort extends Port implements Stellarator {
  StellarPort(String kind,Properties p){super(kind,p);}
 }
 public static class Controller extends FusionPart implements EntityBlock {
  Controller(Properties p){super("controller",p);}
  @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new FusionController(p,s);}
  @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return !l.isClientSide()&&t==FusionReactor.TILE.get()?(world,pos,state,tile)->((FusionController)tile).tick():null;}
  @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){if(l.getBlockEntity(p) instanceof FusionController c){if(!l.isClientSide())c.open(who);return InteractionResult.SUCCESS;}return InteractionResult.PASS;}
  @Override public boolean onDestroyedByPlayer(BlockState s,Level l,BlockPos p,Player player,net.minecraft.world.item.ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState fluid){if(l.getBlockEntity(p) instanceof FusionController t&&!t.safeToMove())return false;return super.onDestroyedByPlayer(s,l,p,player,tool,harvest,fluid);}
  @Override public BlockState playerWillDestroy(Level l,BlockPos p,BlockState s,Player player){if(!l.isClientSide()&&player.isCreative()&&l instanceof net.minecraft.server.level.ServerLevel server&&l.getBlockEntity(p) instanceof FusionController t&&t.hasContents()&&t.safeToMove())for(var drop:Block.getDrops(s,server,p,t,player,player.getMainHandItem()))Block.popResource(l,p,drop);return super.playerWillDestroy(l,p,s,player);}
 }
 public static class Port extends FusionPart implements EntityBlock {
  Port(String kind,Properties p){super(kind,p);}
  @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new FusionPort(p,s);}
 }
}
