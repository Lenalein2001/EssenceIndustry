package com.neolena.essenceindustry.fusion;

import com.neolena.essenceindustry.EssenceIndustry;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.*;

/** Real, transportable steam. It is a tank fluid, never a placeable world block. */
public final class FusionFluids extends Fluid {
 private static final DeferredRegister<FluidType> TYPES=DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES,EssenceIndustry.MOD_ID);
 private static final DeferredRegister<Fluid> FLUIDS=DeferredRegister.create(Registries.FLUID,EssenceIndustry.MOD_ID);
 private final String kind;
 private FusionFluids(String kind){this.kind=kind;}
 private static final java.util.Map<String,DeferredHolder<FluidType,FluidType>> TYPE_MAP=new java.util.LinkedHashMap<>();
 public static final java.util.Map<String,DeferredHolder<Fluid,FusionFluids>> ALL=new java.util.LinkedHashMap<>();
 static {for(String kind:java.util.List.of("deuterium","tritium","helium")){
  TYPE_MAP.put(kind,TYPES.register(kind,()->new FluidType(FluidType.Properties.create().descriptionId("fluid.essenceindustry."+kind).density(-10).viscosity(100))));
  ALL.put(kind,FLUIDS.register(kind,()->new FusionFluids(kind)));
 }}
 public static FusionFluids fluid(String kind){return ALL.get(kind).get();}
 public static void register(net.neoforged.bus.api.IEventBus bus){TYPES.register(bus);FLUIDS.register(bus);}
 @Override public FluidType getFluidType(){return TYPE_MAP.get(kind).get();}
 @Override public Item getBucket(){return Items.AIR;}
 @Override protected boolean canBeReplacedWith(FluidState s,BlockGetter l,BlockPos p,Fluid f,Direction d){return false;}
 @Override protected Vec3 getFlow(BlockGetter l,BlockPos p,FluidState s){return Vec3.ZERO;}
 @Override public int getTickDelay(LevelReader l){return 20;}
 @Override protected float getExplosionResistance(){return 0;}
 @Override public float getHeight(FluidState s,BlockGetter l,BlockPos p){return 0;}
 @Override public float getOwnHeight(FluidState s){return 0;}
 @Override protected BlockState createLegacyBlock(FluidState s){return Blocks.AIR.defaultBlockState();}
 @Override public boolean isSource(FluidState s){return true;}
 @Override public int getAmount(FluidState s){return 0;}
 @Override public VoxelShape getShape(FluidState s,BlockGetter l,BlockPos p){return Shapes.empty();}
}
