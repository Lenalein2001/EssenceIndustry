package com.neolena.essenceindustry.compat.jei;

import com.neolena.essenceindustry.fusion.*;
import com.neolena.essenceindustry.nuclear.NuclearSteam;
import java.util.*;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.*;

/** Batch recipes follow gameplay. Thermal recipes explicitly show reference default balance. */
public final class FusionJeiCategory implements IRecipeCategory<FusionJeiCategory.Recipe> {
 public record FluidAmount(Fluid fluid,long amount){}
 public enum Recipe {
  SEPARATION("isotope_separator"),ACTIVATION("neutron_activator"),IRRADIATION("lithium_irradiator"),FUSION("tokamak"),BOILER("tokamak"),STELLAR_FUSION("stellarator"),STELLAR_BOILER("stellarator");
  private final String station;
  Recipe(String station){this.station=station;}
  public String station(){return station;}
  private FusionProcess.Rules rates(){
   var base=FusionProcess.Rules.defaults();
   return station.equals("stellarator")?base.stellarator():base;
  }
  public FusionFuelBatch batch(){return new FusionFuelBatch(switch(this){case SEPARATION->FusionFuelBatch.Kind.SEPARATOR;case ACTIVATION->FusionFuelBatch.Kind.ACTIVATOR;case IRRADIATION->FusionFuelBatch.Kind.IRRADIATOR;default->throw new IllegalStateException("Thermal process has no fuel-preparation batch");});}
  public List<FluidAmount> fluidInputs(){return switch(this){case SEPARATION->List.of(new FluidAmount(Fluids.WATER,1000));case FUSION,STELLAR_FUSION->{long amount=rates().burnUnitsPerCycle()*20/FusionProcess.UNITS_PER_MB;yield List.of(new FluidAmount(FusionFluids.fluid("deuterium"),amount),new FluidAmount(FusionFluids.fluid("tritium"),amount));}case BOILER,STELLAR_BOILER->List.of(new FluidAmount(Fluids.WATER,1000));default->List.of();};}
  public List<FluidAmount> fluidOutputs(){return switch(this){case SEPARATION->List.of(new FluidAmount(FusionFluids.fluid("deuterium"),batch().outputPerBatch()));case ACTIVATION,IRRADIATION->List.of(new FluidAmount(FusionFluids.fluid("tritium"),batch().outputPerBatch()));case FUSION,STELLAR_FUSION->List.of(new FluidAmount(FusionFluids.fluid("helium"),rates().burnUnitsPerCycle()*40/FusionProcess.UNITS_PER_MB));case BOILER,STELLAR_BOILER->List.of(new FluidAmount(NuclearSteam.STEAM.get(),1000));};}
  public List<ItemStack> itemInputs(){return this==ACTIVATION||this==IRRADIATION?List.of(new ItemStack(FusionFuelProcessing.LITHIUM.get())):List.of();}
  public List<String> notes(){var r=rates();return switch(this){
   case SEPARATION,ACTIVATION->List.of(format("%,d FE per batch | %.1f seconds",batch().cost(),batch().duration()/20d),"Extract fluid to keep running.");
   case IRRADIATION->List.of(format("%.1f seconds per batch | No FE",batch().duration()/20d),"Place directly against a running fission", "reactor shell. Pauses when it stops.");
   case FUSION,STELLAR_FUSION->List.of("Default balance: 1 second at 100%",format("Heat produced: %,d HU/s",r.heatHUPerCycle()*20),format("Support: %,d FE/t",r.supportFEPerCycle()),format("Start: %,d FE | %.0f s warmup",r.ignitionFE(),r.warmupTicks()/20d),"Server settings may change these rates.");
   case BOILER,STELLAR_BOILER->List.of(format("Heat cost: %,d HU per batch",1000*r.heatHUPerSteamMb()),format("Maximum steam: %,d mB/t",r.boilerMbPerTick()),"Steam feeds a turbine for FE.","HU measures heat; FE measures energy.","Defaults; server settings may differ.");
  };}
 }
 public static final Map<String,RecipeType<Recipe>> TYPES=new LinkedHashMap<>();
 static {for(String station:List.of("isotope_separator","neutron_activator","lithium_irradiator","tokamak","stellarator"))TYPES.put(station,RecipeType.create("essenceindustry",station,Recipe.class));}
 public static ItemLike station(String station){return switch(station){case "isotope_separator"->FusionFuelProcessing.SEPARATOR.get();case "neutron_activator"->FusionFuelProcessing.ACTIVATOR.get();case "lithium_irradiator"->FusionFuelProcessing.IRRADIATOR.get();case "stellarator"->FusionReactor.stellaratorBlock("controller");case "tokamak"->FusionReactor.block("controller");default->throw new IllegalArgumentException(station);};}
 private final String station;private final IDrawable icon;
 public FusionJeiCategory(String station,IDrawable icon){this.station=station;this.icon=icon;}
 public RecipeType<Recipe> getRecipeType(){return TYPES.get(station);}
 public Component getTitle(){return new ItemStack(station(station)).getHoverName();}
 public int getWidth(){return 250;}public int getHeight(){return 140;}public IDrawable getIcon(){return icon;}
 public void setRecipe(IRecipeLayoutBuilder builder,Recipe recipe,IFocusGroup focus){
  int x=8;for(var item:recipe.itemInputs()){builder.addInputSlot(x,25).setStandardSlotBackground().addItemStack(item);x+=48;}
  for(var fluid:recipe.fluidInputs()){builder.addInputSlot(x,25).setStandardSlotBackground().addFluidStack(fluid.fluid(),fluid.amount()).setFluidRenderer(fluid.amount(),false,16,16);x+=48;}
  x=188;for(var fluid:recipe.fluidOutputs()){builder.addOutputSlot(x,25).setOutputSlotBackground().addFluidStack(fluid.fluid(),fluid.amount()).setFluidRenderer(fluid.amount(),false,16,16);x+=40;}
 }
 public void draw(Recipe recipe,IRecipeSlotsView slots,GuiGraphicsExtractor g,double mx,double my){
  var font=Minecraft.getInstance().font;int dark=0xFF303E48;g.text(font,"Inputs",8,6,dark,false);g.text(font,"Products",184,6,dark,false);
  g.fill(114,32,155,35,0xFF28647D);for(int i=0;i<5;i++)g.fill(155+i,29+i,156+i,38-i,0xFF28647D);
  int x=8+recipe.itemInputs().size()*48;for(var fluid:recipe.fluidInputs()){g.text(font,format("%,d mB",fluid.amount()),x-3,47,dark,false);x+=48;}
  x=188;for(var fluid:recipe.fluidOutputs()){g.text(font,format("%,d mB",fluid.amount()),x-4,47,dark,false);x+=40;}
  int y=68;for(var line:recipe.notes()){g.text(font,line,4,y,dark,false);y+=13;}
 }
 public Identifier getRegistryName(Recipe recipe){return Identifier.parse("essenceindustry:fusion/"+recipe.name().toLowerCase(Locale.ROOT));}
 private static String format(String format,Object... args){return String.format(Locale.ROOT,format,args);}
}
