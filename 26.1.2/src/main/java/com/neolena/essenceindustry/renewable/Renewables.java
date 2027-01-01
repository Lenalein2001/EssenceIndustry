package com.neolena.essenceindustry.renewable;

import com.neolena.essenceindustry.EssenceIndustry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.*;

public final class Renewables {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EssenceIndustry.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(EssenceIndustry.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, EssenceIndustry.MOD_ID);
    static final DeferredBlock<GeneratorBlock> SOLAR = generator("solar_panel", 256);
    static final DeferredBlock<GeneratorBlock> ADVANCED = generator("advanced_solar_panel", 1024);
    static final DeferredBlock<GeneratorBlock> WIND = generator("wind_turbine", 1024);
    static final DeferredItem<Item> CELL = ITEMS.registerSimpleItem("photovoltaic_cell");
    static final DeferredItem<Item> BLADE = ITEMS.registerSimpleItem("wind_blade");
    static final DeferredBlock<WindMast> MAST = BLOCKS.registerBlock("wind_mast", WindMast::new);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GeneratorTile>> TILE =
            TILES.register("renewable_generator", () -> new BlockEntityType<>(GeneratorTile::new,
                    SOLAR.get(), ADVANCED.get(), WIND.get()));

    private static DeferredBlock<GeneratorBlock> generator(String name, int peak) {
        var block = BLOCKS.registerBlock(name, properties ->
                name.equals("wind_turbine") ? new GeneratorBlock.Turbine(properties, peak) : new SolarPanel(properties, peak));
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(Capabilities.Energy.BLOCK, TILE.get(), GeneratorTile::externalOutput));
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
                event.accept(CELL.get());
                event.accept(BLADE.get());
            } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                event.accept(SOLAR.get());
                event.accept(ADVANCED.get());
                event.accept(WIND.get());
            }
        });
        if (FMLEnvironment.getDist().isClient()) WindRotor.register(bus);
    }

    private Renewables() {}
}
