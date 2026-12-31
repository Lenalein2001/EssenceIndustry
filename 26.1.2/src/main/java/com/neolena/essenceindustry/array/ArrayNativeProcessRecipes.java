package com.neolena.essenceindustry.array;
import appeng.api.stacks.*;
import com.neolena.essenceindustry.process.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
/** Honest bridge to native process data. Unsupported executor semantics are refused, never flattened. */
public final class ArrayNativeProcessRecipes {
 public enum Refusal {
  NONE(""),MACHINE("This machine needs its standalone environment; it cannot run inside the Array."),
  REQUIREMENTS("This recipe requires an environment the Array cannot provide."),
  CATALYSTS("This recipe retains catalysts; the Array has no catalyst buffer."),
  CHANCE("This recipe has chance outputs; the Array requires deterministic outputs."),
  ENERGY("This recipe's total FE cannot be represented exactly by the Array's FE-per-tick executor."),
  LIMITS("This recipe exceeds the Array's resource or duration limits."),
  INVALID("This recipe contains an invalid resource definition.");
  private final String explanation;Refusal(String text){explanation=text;}public String explanation(){return explanation;}
 }
 public record Conversion(ArrayRecipes.Native recipe,Refusal refusal){public boolean supported(){return recipe!=null&&refusal==Refusal.NONE;}}
 private record Warnings(long generation,Set<String> ids){}
 private static final Map<MinecraftServer,Warnings> WARNINGS=new WeakHashMap<>();
 private static final Set<String> MACHINES=Set.of("essenceindustry:isotope_separator","essenceindustry:neutron_activator");
 public static boolean machine(ItemStack stack){return MACHINES.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());}
 public static boolean fuelMachine(ItemStack stack){return machine(stack)||BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("essenceindustry:lithium_irradiator");}
 public static Refusal machineRefusal(ItemStack stack){return fuelMachine(stack)&&!machine(stack)?Refusal.MACHINE:Refusal.NONE;}
 private static Conversion refuse(Refusal reason){return new Conversion(null,reason);}
 public static Conversion convert(String id,NativeProcessRecipe recipe){
  if(!MACHINES.contains(recipe.machine()))return refuse(Refusal.MACHINE);
  if(!recipe.requirements().isEmpty()||!recipe.minimumRequirements().isEmpty())return refuse(Refusal.REQUIREMENTS);
  if(!recipe.catalysts().isEmpty())return refuse(Refusal.CATALYSTS);
  if(recipe.outputs().stream().anyMatch(o->o.chance()>0&&o.chance()<1))return refuse(Refusal.CHANCE);
  if(recipe.duration()>1_000_000||recipe.inputs().isEmpty()||recipe.inputs().size()>32)return refuse(Refusal.LIMITS);
  if(recipe.energy()==0||recipe.energy()%recipe.duration()!=0||recipe.energy()/recipe.duration()>100_000_000)return refuse(Refusal.ENERGY);
  try{
   var inputs=new ArrayList<ArrayRecipes.Demand>();
   for(var demand:recipe.inputs()){
    if(demand.amount()>ArrayLedger.MAX_AMOUNT)return refuse(Refusal.LIMITS);
    inputs.add(new ArrayRecipes.Demand(key->{var resource=fromAe(key);return resource!=null&&demand.matches(resource);},demand.amount()));
   }
   var output=recipe.maximumOutputs();
   if(output.isEmpty()||output.size()>32||output.values().stream().anyMatch(n->n>ArrayLedger.MAX_AMOUNT))return refuse(Refusal.LIMITS);
   var products=new ArrayList<GenericStack>();for(var e:output.entrySet())products.add(new GenericStack(toAe(e.getKey()),e.getValue()));
   return new Conversion(new ArrayRecipes.Native(id,recipe.machine(),recipe.duration(),recipe.energy()/recipe.duration(),List.copyOf(inputs),List.copyOf(products),List.of()),Refusal.NONE);
  }catch(RuntimeException failure){return refuse(Refusal.INVALID);}
 }
 public static ProcessResource fromAe(AEKey key){
  if(key instanceof AEItemKey item)return ProcessResource.item(ItemResource.of(item.toStack()));
  if(key instanceof AEFluidKey fluid)return ProcessResource.fluid(FluidResource.of(fluid.toStack(1)));
  return null;
 }
 public static AEKey toAe(ProcessResource key){return key.isItem()?AEItemKey.of(key.item()):AEFluidKey.of(key.fluid().toStack(1));}
 public static List<ArrayRecipes.Native> catalog(ServerLevel level,Set<String> installed){
  if(installed.size()!=1)return List.of();var machine=installed.iterator().next();if(!MACHINES.contains(machine))return List.of();
  long generation=ProcessRecipes.generation(level);var previous=WARNINGS.get(level.getServer());
  if(previous==null||previous.generation()!=generation){previous=new Warnings(generation,new HashSet<>());WARNINGS.put(level.getServer(),previous);}
  var result=new ArrayList<ArrayRecipes.Native>();
  for(var entry:ProcessRecipes.catalog(level,machine).entrySet()){
   var conversion=convert(entry.getKey(),entry.getValue());if(conversion.supported())result.add(conversion.recipe());
   else if(previous.ids().add(entry.getKey()))com.mojang.logging.LogUtils.getLogger().warn("Array refuses process recipe {}: {}",entry.getKey(),conversion.refusal().explanation());
  }
  return List.copyOf(result);
 }
 public static void registerTooltips(){net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event)->{
  if(!fuelMachine(event.getItemStack()))return;
  var reason=machineRefusal(event.getItemStack());
  event.getToolTip().add(net.minecraft.network.chat.Component.literal(reason==Refusal.NONE
   ?"Array: deterministic recipes only; no retained catalysts or environmental requirements."
   :reason.explanation()).withStyle(net.minecraft.ChatFormatting.GRAY));
 });}
 private ArrayNativeProcessRecipes(){}
}
