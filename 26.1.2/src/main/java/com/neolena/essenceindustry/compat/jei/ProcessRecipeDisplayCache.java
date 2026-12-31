package com.neolena.essenceindustry.compat.jei;

import com.neolena.essenceindustry.process.*;
import java.util.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;

/** Receives server recipes before JEI's LOWEST-priority reload observer. No JEI dependency. */
@EventBusSubscriber(modid="essenceindustry", value=Dist.CLIENT)
public final class ProcessRecipeDisplayCache {
    private static List<RecipeHolder<NativeProcessRecipe>> recipes=List.of();
    @SubscribeEvent public static void receive(RecipesReceivedEvent event) {
        recipes=event.getRecipeMap().byType(ProcessRecipes.TYPE.get()).stream()
            .sorted(Comparator.comparing(r->r.id().identifier().toString())).toList();
    }
    public static List<RecipeHolder<NativeProcessRecipe>> recipes(){return recipes;}
}
