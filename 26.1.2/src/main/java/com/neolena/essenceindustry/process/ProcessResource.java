package com.neolena.essenceindustry.process;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

/** Stable identity decoded before component binding; transfer resources are materialized only on use. */
public record ProcessResource(Holder<Item> itemType, Holder<Fluid> fluidType, DataComponentPatch components) {
    private record ItemKey(Holder<Item> type, DataComponentPatch patch) {
        static final Codec<ItemKey> CODEC = RecordCodecBuilder.create(i -> i.group(
            Item.CODEC.fieldOf("id").forGetter(ItemKey::type),
            DataComponentPatch.CODEC.optionalFieldOf("components",DataComponentPatch.EMPTY).forGetter(ItemKey::patch)
        ).apply(i,ItemKey::new));
    }
    private record FluidKey(Holder<Fluid> type, DataComponentPatch patch) {
        static final Codec<FluidKey> CODEC = RecordCodecBuilder.create(i -> i.group(
            FluidInstance.FLUID_HOLDER_CODEC.fieldOf("id").forGetter(FluidKey::type),
            DataComponentPatch.CODEC.optionalFieldOf("components",DataComponentPatch.EMPTY).forGetter(FluidKey::patch)
        ).apply(i,FluidKey::new));
    }
    public static final Codec<ProcessResource> CODEC = ProcessCodecSafety.safe(RecordCodecBuilder.create(i -> i.group(
        ItemKey.CODEC.optionalFieldOf("item").forGetter(k -> k.isItem()?Optional.of(new ItemKey(k.itemType(),k.components())):Optional.empty()),
        FluidKey.CODEC.optionalFieldOf("fluid").forGetter(k -> k.isItem()?Optional.empty():Optional.of(new FluidKey(k.fluidType(),k.components())))
    ).apply(i,(item,fluid) -> {
        if(item.isPresent()==fluid.isPresent()) throw new IllegalArgumentException("Exactly one resource is required");
        return item.isPresent()?new ProcessResource(item.get().type(),null,item.get().patch()):new ProcessResource(null,fluid.get().type(),fluid.get().patch());
    })));
    public ProcessResource {
        if((itemType==null)==(fluidType==null)||components==null
            ||itemType!=null&&itemType.is(Items.AIR.builtInRegistryHolder())
            ||fluidType!=null&&fluidType.is(Fluids.EMPTY.builtInRegistryHolder()))
            throw new IllegalArgumentException("Exactly one nonempty resource is required");
    }
    public static ProcessResource item(ItemResource item) {
        if(item==null||item.isEmpty())throw new IllegalArgumentException("Empty item resource");
        return new ProcessResource(item.typeHolder(),null,item.getComponentsPatch());
    }
    public static ProcessResource fluid(FluidResource fluid) {
        if(fluid==null||fluid.isEmpty())throw new IllegalArgumentException("Empty fluid resource");
        return new ProcessResource(null,fluid.typeHolder(),fluid.getComponentsPatch());
    }
    public ItemResource item(){return isItem()?ItemResource.of(itemType,components):null;}
    public FluidResource fluid(){return isItem()?null:FluidResource.of(fluidType,components);}
    /** Normalize redundant patches after registry components have been bound. */
    public ProcessResource canonical(){return isItem()?item(item()):fluid(fluid());}
    public boolean isItem(){return itemType!=null;}
}
