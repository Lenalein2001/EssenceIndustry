package com.neolena.essenceindustry.wireless;

import com.google.gson.Gson;
import com.neolena.essenceindustry.EssenceIndustry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

public final class Wireless {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EssenceIndustry.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(EssenceIndustry.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, EssenceIndustry.MOD_ID);
    static final DeferredBlock<PowerNodeBlock> NODE = BLOCKS.registerBlock("wireless_power_node", p -> new PowerNodeBlock(p, false));
    static final DeferredBlock<PowerNodeBlock> COLLECTOR = BLOCKS.registerBlock("wireless_power_collector", p -> new PowerNodeBlock(p, true));
    static final DeferredBlock<PowerStationBlock> CONTROLLER = BLOCKS.registerBlock("wireless_power_controller", p -> new PowerStationBlock(p, true));
    static final DeferredBlock<PowerStationBlock> STORAGE = BLOCKS.registerBlock("wireless_power_storage", p -> new PowerStationBlock(p, false));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerNode>> TYPE =
            TILES.register("wireless_power_node", () -> new BlockEntityType<>(PowerNode::new, NODE.get(), COLLECTOR.get(), CONTROLLER.get(), STORAGE.get()));
    private static final Gson JSON = new Gson();
    private static java.util.function.Consumer<Display> display = ignored -> {};

    public static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(NODE);
        ITEMS.registerSimpleBlockItem(COLLECTOR);
        ITEMS.registerSimpleBlockItem(CONTROLLER);
        ITEMS.registerSimpleBlockItem(STORAGE);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
        bus.addListener((RegisterCapabilitiesEvent e) ->
                e.registerBlockEntity(Capabilities.Energy.BLOCK, TYPE.get(), PowerNode::energy));
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(COLLECTOR.get());
                e.accept(NODE.get());
                e.accept(CONTROLLER.get());
                e.accept(STORAGE.get());
            }
        });
        bus.addListener((RegisterPayloadHandlersEvent e) -> {
            var registrar = e.registrar("3");
            registrar.playToServer(Command.ID, Command.CODEC, (c, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) WirelessSession.receive(p, c);
            }));
            registrar.playToClient(Display.ID, Display.CODEC, (d, ctx) -> ctx.enqueueWork(() -> display.accept(d)));
        });
        if (FMLEnvironment.getDist().isClient()) Client.bind();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> PowerGrid.get(e.getServer()).tick(e.getServer()));
    }

    private static final class Client {
        static void bind() {
            display = d -> {
                if (d.json.isEmpty()) { WirelessScreen.dismiss(); return; }
                var view = JSON.fromJson(d.json, WirelessView.class);
                if (d.initial) WirelessScreen.show(view);
                else WirelessScreen.update(view);
            };
        }
        static void send(Command c) {
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(c);
        }
    }

    static void send(String session, String action, String target, String value) {
        Client.send(new Command(session, action, target, value));
    }

    static void show(ServerPlayer player, boolean initial, WirelessView view) {
        PacketDistributor.sendToPlayer(player, new Display(initial, JSON.toJson(view)));
    }

    static void dismiss(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new Display(false, ""));
    }

    record Command(String session, String action, String target, String value) implements CustomPacketPayload {
        static final Type<Command> ID = new Type<>(EssenceIndustry.id("wireless_action"));
        static final StreamCodec<RegistryFriendlyByteBuf, Command> CODEC = StreamCodec.of((buf, c) -> {
            buf.writeUtf(c.session, 36); buf.writeUtf(c.action, 16); buf.writeUtf(c.target, 64); buf.writeUtf(c.value, 64);
        }, buf -> new Command(buf.readUtf(36), buf.readUtf(16), buf.readUtf(64), buf.readUtf(64)));
        public Type<Command> type() { return ID; }
    }

    private record Display(boolean initial, String json) implements CustomPacketPayload {
        static final Type<Display> ID = new Type<>(EssenceIndustry.id("wireless_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Display> CODEC = StreamCodec.of((buf, d) -> {
            buf.writeBoolean(d.initial); buf.writeUtf(d.json, 131072);
        }, buf -> new Display(buf.readBoolean(), buf.readUtf(131072)));
        public Type<Display> type() { return ID; }
    }

    private Wireless() {}
}
