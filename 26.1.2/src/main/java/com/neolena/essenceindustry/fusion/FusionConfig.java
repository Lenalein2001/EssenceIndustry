package com.neolena.essenceindustry.fusion;
import net.neoforged.neoforge.common.ModConfigSpec;
public final class FusionConfig {
 public static final ModConfigSpec SPEC;
 private static final ModConfigSpec.DoubleValue OUTPUT,EFFICIENCY;
 static{var b=new ModConfigSpec.Builder();b.push("tokamak");OUTPUT=b.comment("Thermal and boiler throughput multiplier. Turbine ratings remain unchanged. Applied when controllers load.").defineInRange("outputMultiplier",1d,.25d,8d);EFFICIENCY=b.comment("Fuel lifetime multiplier; 2 uses half the D/T at unchanged output. Applied when controllers load.").defineInRange("fuelEfficiencyMultiplier",1d,.25d,8d);b.pop();SPEC=b.build();}
 public static FusionProcess.Rules rules(){var r=FusionProcess.Rules.defaults();double output=OUTPUT.get(),efficiency=EFFICIENCY.get();return new FusionProcess.Rules(r.fuelCapacityMb(),r.waterCapacityMb(),r.steamCapacityMb(),r.heliumCapacityMb(),r.energyCapacityFE(),Math.round(r.heatCapacityHU()*output),r.ignitionFE(),r.supportFEPerCycle(),Math.max(1,Math.round(r.burnUnitsPerCycle()/efficiency)),Math.round(r.heatHUPerCycle()*output),Math.round(r.boilerMbPerTick()*output),r.heatHUPerSteamMb(),r.warmupTicks());}
 private FusionConfig(){}
}
