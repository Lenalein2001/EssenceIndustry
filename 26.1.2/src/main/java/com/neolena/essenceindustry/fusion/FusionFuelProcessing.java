package com.neolena.essenceindustry.fusion;
import com.neolena.essenceindustry.EssenceIndustry;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.capabilities.*;

public final class FusionFuelProcessing {
 private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(EssenceIndustry.MOD_ID);
 private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(EssenceIndustry.MOD_ID);
 private static final DeferredRegister<BlockEntityType<?>> TILES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,EssenceIndustry.MOD_ID);
 public static final DeferredItem<Item> LITHIUM=ITEMS.registerSimpleItem("lithium_feedstock");
 public static final DeferredBlock<Machine> SEPARATOR=BLOCKS.registerBlock("isotope_separator",p->new Machine(FusionFuelBatch.Kind.SEPARATOR,p));
 public static final DeferredBlock<Machine> ACTIVATOR=BLOCKS.registerBlock("neutron_activator",p->new Machine(FusionFuelBatch.Kind.ACTIVATOR,p));
 public static final DeferredBlock<Machine> IRRADIATOR=BLOCKS.registerBlock("lithium_irradiator",p->new Machine(FusionFuelBatch.Kind.IRRADIATOR,p));
 public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<FusionFuelProcessor>> TILE=TILES.register("fusion_fuel_processor",()->new BlockEntityType<>(FusionFuelProcessor::new,SEPARATOR.get(),ACTIVATOR.get(),IRRADIATOR.get()));
 static {ITEMS.registerSimpleBlockItem(SEPARATOR);ITEMS.registerSimpleBlockItem(ACTIVATOR);ITEMS.registerSimpleBlockItem(IRRADIATOR);}
 public static void register(IEventBus bus){BLOCKS.register(bus);ITEMS.register(bus);TILES.register(bus);bus.addListener((RegisterCapabilitiesEvent e)->{
  e.registerBlockEntity(Capabilities.Fluid.BLOCK,TILE.get(),(t,s)->t.fluids());
  e.registerBlockEntity(Capabilities.Item.BLOCK,TILE.get(),(t,s)->t.items());
  e.registerBlockEntity(Capabilities.Energy.BLOCK,TILE.get(),(t,s)->t.energy());
 });bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e)->{if(e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS){e.accept(SEPARATOR.get());e.accept(ACTIVATOR.get());e.accept(IRRADIATOR.get());e.accept(LITHIUM.get());}});}
 public static final class Machine extends Block implements EntityBlock {
  public final FusionFuelBatch.Kind kind;
  Machine(FusionFuelBatch.Kind kind,Properties p){super(p.strength(4,15).sound(SoundType.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));this.kind=kind;registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH));}
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){b.add(BlockStateProperties.HORIZONTAL_FACING);}
  @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,c.getHorizontalDirection().getOpposite());}
  @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new FusionFuelProcessor(p,s);}
  @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){return !l.isClientSide()&&t==TILE.get()?(world,pos,state,tile)->((FusionFuelProcessor)tile).tick():null;}
  @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){if(!l.isClientSide()&&l.getBlockEntity(p) instanceof FusionFuelProcessor t)who.sendOverlayMessage(Component.literal(t.status()));return InteractionResult.SUCCESS;}
  @Override public BlockState playerWillDestroy(Level l,BlockPos p,BlockState s,Player who){if(!l.isClientSide()&&who.getAbilities().instabuild&&l.getBlockEntity(p) instanceof FusionFuelProcessor t&&t.hasContents()&&t.safeToMove())for(var drop:Block.getDrops(s,(net.minecraft.server.level.ServerLevel)l,p,t))Block.popResource(l,p,drop);return super.playerWillDestroy(l,p,s,who);}
  @Override public boolean onDestroyedByPlayer(BlockState s,Level l,BlockPos p,Player who,ItemStack tool,boolean harvest,net.minecraft.world.level.material.FluidState f){if(l.getBlockEntity(p) instanceof FusionFuelProcessor t&&!t.safeToMove())return false;return super.onDestroyedByPlayer(s,l,p,who,tool,harvest,f);}
 }
 private FusionFuelProcessing(){}
}
