package com.neolena.essenceindustry;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Advertise the build in NeoForge's channel list. No extra packet or round trip is needed. */
final class JoinVersion {
    private JoinVersion() {}

    static void register(IEventBus bus, String version) {
        // Encode the whole version, including qualifiers that aren't valid resource path characters.
        String key = HexFormat.of().formatHex(version.getBytes(StandardCharsets.UTF_8));
        var channel = new CustomPacketPayload.Type<Marker>(EssenceIndustry.id("version/" + key));
        // Optional here so an older client reaches our readable disconnect instead of a channel error.
        bus.addListener((RegisterPayloadHandlersEvent event) ->
            event.registrar("1").optional().configurationToServer(channel,
                StreamCodec.unit(new Marker(channel)), (marker, context) -> {}));

        // Check while tasks are collected. A queued task would run after registry synchronization.
        bus.addListener((RegisterConfigurationTasksEvent event) -> {
            var client = event.getListener();
            var connection = client.getConnection();
            if (connection.isMemoryConnection() || !connection.isConnected() || client.hasChannel(channel)) return;
            // Older clients have no translation entry for this message.
            var reason = Component.literal("This server requires Essence & Industry " + version + ".\n"
                + "Install that version in your modpack, restart Minecraft and reconnect.");
            // Flush the reason before closing. Let ServerConnectionListener handle cleanup once.
            connection.send(new ClientboundDisconnectPacket(reason),
                PacketSendListener.thenRun(() -> connection.disconnect(reason)));
            connection.setReadOnly();
        });
    }

    private record Marker(CustomPacketPayload.Type<Marker> type) implements CustomPacketPayload {}
}
