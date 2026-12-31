package com.neolena.essenceindustry.fusion;
import com.neolena.essenceindustry.EssenceIndustry;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.capabilities.*;

public final class FusionReactor {
 private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(EssenceIndustry.MOD_ID);
 private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(EssenceIndustry.MOD_ID);
 private static final DeferredRegister<BlockEntityType<?>> TILES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,EssenceIndustry.MOD_ID);
 private static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,EssenceIndustry.MOD_ID);
 private static final Map<String,DeferredBlock<FusionPart>> PARTS=new LinkedHashMap<>();
 private static final Map<String,DeferredBlock<FusionPart>> STELLAR=new LinkedHashMap<>();
 public static final Set<String> PORTS=Set.of("injector","thermal_port","igniter");
 public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<FusionController>> TILE;
 public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<FusionPort>> PORT_TILE;
 public static final DeferredHolder<MenuType<?>,MenuType<FusionMenu>> MENU=MENUS.register("tokamak",()->net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(FusionMenu::new));
 static {
  for(String kind:List.of("chamber","coil","support","controller","service","injector","thermal_port","igniter")){
   var b=BLOCKS.registerBlock("tokamak_"+kind,p->kind.equals("controller")?new FusionPart.Controller(p):PORTS.contains(kind)?new FusionPart.Port(kind,p):new FusionPart(kind,p));PARTS.put(kind,b);ITEMS.registerSimpleBlockItem(b);
   DeferredBlock<FusionPart> star=BLOCKS.registerBlock("stellarator_"+kind,p->kind.equals("controller")?new FusionPart.StellarController(serviceLight(p,12)):PORTS.contains(kind)?new FusionPart.StellarPort(kind,serviceLight(p,9)):new FusionPart.StellarPart(kind,kind.equals("service")?serviceLight(p,7):p));
   STELLAR.put(kind,star);ITEMS.registerSimpleBlockItem(star);
  }
  TILE=TILES.register("tokamak",()->new BlockEntityType<>(FusionController::new,block("controller"),stellaratorBlock("controller")));
  PORT_TILE=TILES.register("tokamak_port",()->new BlockEntityType<>(FusionPort::new,PORTS.stream().flatMap(k->java.util.stream.Stream.of(block(k),stellaratorBlock(k))).toArray(Block[]::new)));
 }
 private static net.minecraft.world.level.block.state.BlockBehaviour.Properties serviceLight(net.minecraft.world.level.block.state.BlockBehaviour.Properties p,int strength){
  return p.lightLevel(state->state.getValue(FusionPart.FORMED)?strength:0);
 }
 public static FusionPart stellaratorBlock(String kind){return STELLAR.get(kind).get();}
 public static FusionPart block(String kind){return PARTS.get(kind).get();}
 public static void register(IEventBus bus){
  BLOCKS.register(bus);ITEMS.register(bus);TILES.register(bus);MENUS.register(bus);FusionFluids.register(bus);FusionFuelProcessing.register(bus);
  bus.addListener((RegisterCapabilitiesEvent e)->{
   e.registerBlockEntity(Capabilities.Energy.BLOCK,PORT_TILE.get(),(t,s)->t.role().equals("igniter")?t.energy:null);
   e.registerBlockEntity(Capabilities.Fluid.BLOCK,PORT_TILE.get(),(t,s)->t.role().equals("injector")||t.role().equals("thermal_port")?t.fluids:null);
  });
  bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e)->{if(e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS)java.util.stream.Stream.concat(PARTS.values().stream(),STELLAR.values().stream()).forEach(b->e.accept(b.get()));});
  if(net.neoforged.fml.loading.FMLEnvironment.getDist().isClient())FusionClient.register(bus);
 }
 private FusionReactor(){}
}
