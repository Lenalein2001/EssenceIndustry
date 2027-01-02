package com.neolena.essenceindustry.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.neolena.essenceindustry.farmland.VitalizedFarmlandBlock;
import com.neolena.essenceindustry.simulation.SimulationLootContext;
import cy.jdkdigital.productivefarming.util.ExternalCropStats;
import cy.jdkdigital.productivefarming.common.attachment.CropTraitState;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo
@Mixin(targets="cy.jdkdigital.productivefarming.util.ExternalCropStats",remap=false)
public abstract class SimulationGeneticsMixin {
 // Productive Farming calls this once at maturity. Retry only a missed chance,
 // leaving stat selection, caps and the single trait update to the original handler.
 @WrapOperation(method="rollStatIncrease",at=@At(value="INVOKE",
         target="Lcy/jdkdigital/productivefarming/util/TraitsHelper;rollIncreasedStat(Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/Holder;)Ljava/lang/String;"),remap=false)
 private static String essenceindustry$vitalizedRoll(RandomSource random, Holder<Item> seed, Operation<String> original,
                                                    ServerLevel level, BlockPos pos, BlockState state) {
  String stat=original.call(random,seed);
  if(stat==null && level.getBlockState(ExternalCropStats.canonicalPos(pos,state).below()).getBlock() instanceof VitalizedFarmlandBlock)
   return original.call(random,seed);
  return stat;
 }

 @Inject(method="getTrait",at=@At("HEAD"),cancellable=true,remap=false)
 private static void extraSeeds$seedTraits(Level level,BlockPos pos,BlockState state,CallbackInfoReturnable<CropTraitState> cir){var seed=SimulationLootContext.seed(level,pos);if(seed!=null){SimulationLootContext.handled();cir.setReturnValue(ExternalCropStats.fromSeedStack(seed));}}
}
