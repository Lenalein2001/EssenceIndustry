package com.neolena.essenceindustry.compat.jei;

import com.neolena.essenceindustry.process.*;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/** One source of truth: synchronized, datapack-defined process recipes. */
public final class ProcessJeiCategory implements IRecipeCategory<RecipeHolder<NativeProcessRecipe>> {
    public static final IRecipeHolderType<NativeProcessRecipe> TYPE=IRecipeHolderType.create(Identifier.parse("essenceindustry:process"));
    private final IDrawable icon;
    public ProcessJeiCategory(IDrawable icon){this.icon=icon;}
    public IRecipeHolderType<NativeProcessRecipe> getRecipeType(){return TYPE;}
    public Component getTitle(){return Component.literal("Industrial Processing");}
    public IDrawable getIcon(){return icon;}
    public int getWidth(){return 260;}
    public int getHeight(){return 174;}
    public Identifier getIdentifier(RecipeHolder<NativeProcessRecipe> recipe){return recipe.id().identifier();}
    private static void resource(IRecipeSlotBuilder slot,ProcessResource resource,long amount){
        if(resource.isItem())slot.add(resource.item().toStack((int)Math.min(Integer.MAX_VALUE,amount)));
        else slot.add(resource.fluid().getFluid(),amount,resource.fluid().getComponentsPatch()).setFluidRenderer(amount,false,16,16);
    }
    private static void demand(IRecipeSlotBuilder slot,NativeProcessRecipe.Demand demand,boolean catalyst){
        if(demand.exact().isPresent())resource(slot,demand.exact().get(),demand.amount());
        else if(demand.itemTag().isPresent())BuiltInRegistries.ITEM.stream().map(ItemResource::of).filter(r->!r.isEmpty()).filter(r->demand.matches(ProcessResource.item(r))).forEach(r->resource(slot,ProcessResource.item(r),demand.amount()));
        else BuiltInRegistries.FLUID.stream().map(FluidResource::of).filter(r->!r.isEmpty()).filter(r->demand.matches(ProcessResource.fluid(r))).forEach(r->resource(slot,ProcessResource.fluid(r),demand.amount()));
        slot.addRichTooltipCallback((view,tooltip)->{
            tooltip.add(Component.literal("Required: "+String.format(Locale.ROOT,"%,d",demand.amount())+(demand.fluidTag().isPresent()||demand.exact().map(r->!r.isItem()).orElse(false)?" mB":"")));
            if(catalyst)tooltip.add(Component.literal("Catalyst - returned unchanged"));
            demand.itemTag().ifPresent(tag->tooltip.add(Component.literal("Tag: #"+tag)));
            demand.fluidTag().ifPresent(tag->tooltip.add(Component.literal("Tag: #"+tag)));
        });
    }
    public void setRecipe(IRecipeLayoutBuilder builder,RecipeHolder<NativeProcessRecipe> holder,IFocusGroup focus){
        var recipe=holder.value();
        int inputIndex=0; for(var input:recipe.inputs()){var slot=builder.addSlot(RecipeIngredientRole.INPUT); if(recipe.inputs().size()<=8)slot.setPosition(3+18*(inputIndex%4),34+18*(inputIndex/4)).setStandardSlotBackground(); demand(slot,input,false); inputIndex++;}
        int catalystIndex=0; for(var catalyst:recipe.catalysts()){var slot=builder.addSlot(RecipeIngredientRole.INPUT).setSlotName("catalyst_"+catalystIndex); if(recipe.catalysts().size()<=4)slot.setPosition(3+18*catalystIndex,99).setStandardSlotBackground(); demand(slot,catalyst,true); catalystIndex++;}
        var products=recipe.outputs().stream().filter(o->o.chance()>0).toList(); int outputIndex=0; for(var output:products){
            var slot=builder.addSlot(RecipeIngredientRole.OUTPUT); if(products.size()<=12)slot.setPosition(169+18*(outputIndex%4),34+18*(outputIndex/4)).setStandardSlotBackground(); outputIndex++; resource(slot,output.resource(),output.amount());
            slot.addRichTooltipCallback((view,tooltip)->{
                tooltip.add(Component.literal(String.format(Locale.ROOT,"Amount: %,d%s",output.amount(),output.resource().isItem()?"":" mB")));
                tooltip.add(Component.literal(String.format(Locale.ROOT,"Chance: %.2f%%",output.chance()*100)));
            });
        }
    }
    public void createRecipeExtras(IRecipeExtrasBuilder builder,RecipeHolder<NativeProcessRecipe> holder,IFocusGroup focus){
        var slots=builder.getRecipeSlots();
        if(holder.value().inputs().size()>8)builder.addScrollGridWidget(slots.getSlots(RecipeIngredientRole.INPUT).stream().filter(s->!s.getSlotName().orElse("").startsWith("catalyst_")).toList(),4,2).setPosition(3,34);
        if(holder.value().catalysts().size()>4)builder.addScrollGridWidget(slots.getSlots(RecipeIngredientRole.INPUT).stream().filter(s->s.getSlotName().orElse("").startsWith("catalyst_")).toList(),4,1).setPosition(3,99);
        if(slots.getSlots(RecipeIngredientRole.OUTPUT).size()>12)builder.addScrollGridWidget(slots.getSlots(RecipeIngredientRole.OUTPUT),4,3).setPosition(169,34);
        var recipe=holder.value();var lines=new ArrayList<net.minecraft.network.chat.FormattedText>();
        recipe.requirements().stream().sorted().forEach(r->lines.add(Component.literal("Requires: "+r.replace('_',' '))));
        recipe.minimumRequirements().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e->lines.add(Component.literal(e.getKey().replace('_',' ')+": at least "+e.getValue())));
        if(lines.isEmpty())lines.add(Component.literal("No additional conditions"));
        builder.addScrollBoxWidget(254,30,3,142).setScrollbarVisibility(mezz.jei.api.gui.widgets.ScrollbarVisibility.AUTO_HIDE).setContents(lines);
    }
    public void draw(RecipeHolder<NativeProcessRecipe> holder,IRecipeSlotsView slots,GuiGraphicsExtractor g,double mx,double my){
        var recipe=holder.value();var font=Minecraft.getInstance().font;
        var id=Identifier.parse(recipe.machine());var machine=BuiltInRegistries.BLOCK.getValue(id);
        var name=!BuiltInRegistries.BLOCK.containsKey(id)?Component.literal(id.getPath().replace('_',' ')):machine.getName();
        g.text(font,font.substrByWidth(name,254).getString(),3,1,0xFF253A45,false);
        g.text(font,"Inputs",3,21,0xFF455B65,false);g.text(font,"Products",169,21,0xFF455B65,false);
        if(!recipe.catalysts().isEmpty())g.text(font,"Catalysts (retained)",3,86,0xFF455B65,false);
        g.text(font,String.format(Locale.ROOT,"%,d FE  |  %.1f s",recipe.energy(),recipe.duration()/20d),3,128,0xFF253A45,false);
        g.fill(104,41,143,44,0xFF28647D);for(int i=0;i<5;i++)g.fill(143+i,38+i,144+i,47-i,0xFF28647D);
    }
}
