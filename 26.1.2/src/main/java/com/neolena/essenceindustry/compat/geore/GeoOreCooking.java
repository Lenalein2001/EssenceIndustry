package com.neolena.essenceindustry.compat.geore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.neolena.essenceindustry.EssenceIndustry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.ModifyRecipeJsonsEvent;

/** Rebuild ordinary furnace recipes from GeOre's active shard recipes at each datapack reload. */
public final class GeoOreCooking {
    private static final Codec<Optional<Recipe<?>>> ACTIVE = ConditionalOps.createConditionalCodec(Recipe.CODEC);
    private record Block(String material, Item input, Item shard) {}
    private record Cooking(AbstractCookingRecipe recipe, Collection<Holder<Item>> inputs, Optional<ItemStackTemplate> result) {}

    private GeoOreCooking() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GeoOreCooking::addRecipes);
    }

    private static void addRecipes(ModifyRecipeJsonsEvent event) {
        var context = ConditionalOps.retrieveContext().codec().parse(event.getOps(), new JsonObject()).getOrThrow();
        List<Block> blocks = new ArrayList<>();
        List<Cooking> cooking = new ArrayList<>();
        event.getRecipeJsons().forEach((id, element) -> {
            if (!element.isJsonObject()) return;
            var json = element.getAsJsonObject();
            boolean block = id.getNamespace().equals("geore") && id.getPath().endsWith("_block");
            if (!block && !isCooking(json)) return;
            var recipe = ACTIVE.parse(event.getOps(), json).result().flatMap(value -> value).orElse(null);
            if (recipe instanceof AbstractCookingRecipe furnace && !furnace.input().isCustom())
                cooking.add(new Cooking(furnace, items(context, furnace.input()), output(event, context, json)));
            if (block && recipe instanceof ShapedRecipe shaped && shaped.getWidth() == 2 && shaped.getHeight() == 2) {
                String material = id.getPath().substring(0, id.getPath().length() - "_block".length());
                Item shard = item(material + "_shard");
                Item input = item(id.getPath());
                if (shard == Items.AIR || input == Items.AIR) return;
                var result = output(event, context, json);
                if (result.isEmpty() || result.get().item().value() != input || result.get().count() != 1) return;
                for (var slot : shaped.getIngredients()) {
                    if (slot.isEmpty() || slot.get().isCustom()
                            || !items(context, slot.get()).contains(shard.builtInRegistryHolder())) return;
                }
                blocks.add(new Block(material, input, shard));
            }
        });
        for (var block : blocks) {
            add(event, cooking, block, false);
            add(event, cooking, block, true);
        }
    }

    private static boolean isCooking(JsonObject json) {
        var type = json.get("type");
        if (type == null || !type.isJsonPrimitive()) return false;
        var ingredient = json.get("ingredient");
        if (ingredient == null) return false;
        if (ingredient.isJsonPrimitive() && !ingredient.getAsString().startsWith("geore:")
                && !ingredient.getAsString().startsWith("#")) return false;
        return switch (type.getAsString()) {
            case "minecraft:smelting", "minecraft:blasting", "geore:furnace", "geore:blasting" -> true;
            default -> false;
        };
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("geore", path));
    }

    // During recipe preparation item components are still unbound. Work with templates only.
    private static Collection<Holder<Item>> items(ICondition.IContext context, Ingredient ingredient) {
        var values = ingredient.getValues();
        return values.unwrapKey().map(context::getTag).orElseGet(() -> values.stream().toList());
    }

    private static Optional<ItemStackTemplate> output(ModifyRecipeJsonsEvent event, ICondition.IContext context, JsonObject json) {
        JsonElement result = json.get("result");
        if (result == null) return Optional.empty();
        if (result.isJsonPrimitive() && result.getAsString().startsWith("#"))
            return Ingredient.CODEC.parse(event.getOps(), result).result().filter(i -> !i.isCustom())
                    .flatMap(i -> items(context, i).stream().findFirst()).map(ItemStackTemplate::new);
        return ItemStackTemplate.CODEC.parse(event.getOps(), result).result();
    }

    private static void add(ModifyRecipeJsonsEvent event, List<Cooking> recipes, Block block, boolean blast) {
        Cooking source = null;
        for (var entry : recipes) {
            var recipe = entry.recipe();
            if (blast && !(recipe instanceof BlastingRecipe)) continue;
            if (!blast && !(recipe instanceof SmeltingRecipe)) continue;
            // Existing block recipes win, including the three ATM metals that produce a single nugget.
            if (entry.inputs().contains(block.input().builtInRegistryHolder())) return;
            if (entry.inputs().contains(block.shard().builtInRegistryHolder())) {
                if (source != null) return; // Ambiguous pack overrides must not depend on map order.
                source = entry;
            }
        }
        ItemStackTemplate result;
        float experience;
        int ticks;
        if (source != null) {
            var single = source.result();
            if (single.isEmpty() || single.get().count() != 1) return;
            result = single.get().withCount(4);
            experience = source.recipe().experience() * 4;
            ticks = source.recipe().cookingTime();
        } else if (block.material().equals("coal") || block.material().equals("ancient_debris")) {
            // Fuel and nine-shard crafting materials have no individual smelting output.
            result = new ItemStackTemplate(block.shard(), 4);
            experience = 0;
            ticks = blast ? 100 : 200;
        } else return;
        var info = new Recipe.CommonInfo(true);
        var book = new AbstractCookingRecipe.CookingBookInfo(CookingBookCategory.MISC, "");
        var ingredient = Ingredient.of(block.input());
        Recipe<?> recipe = blast ? new BlastingRecipe(info, book, ingredient, result, experience, ticks)
                : new SmeltingRecipe(info, book, ingredient, result, experience, ticks);
        var id = Identifier.fromNamespaceAndPath(EssenceIndustry.MOD_ID,
                "geore/" + (blast ? "blasting/" : "smelting/") + block.material() + "_block");
        event.getRecipeJsons().putIfAbsent(id, Recipe.CODEC.encodeStart(event.getOps(), recipe).getOrThrow());
    }
}