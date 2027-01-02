package dev.dabmeupbro;

import dev.dabmeupbro.mixin.MapCursor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.io.IOException;
import static dev.dabmeupbro.Wire.*;

public final class PingClient implements ClientModInitializer {
    private record Packet(Type<Packet> type, byte[] data) implements CustomPacketPayload {
        static StreamCodec<RegistryFriendlyByteBuf, Packet> codec(Type<Packet> type) {
            return StreamCodec.of((buf, p) -> buf.writeBytes(p.data), buf -> {
                int n = buf.readableBytes();
                if (n > MAX_BYTES) { buf.skipBytes(n); return new Packet(type, new byte[0]); }
                byte[] data = new byte[n];
                buf.readBytes(data);
                return new Packet(type, data);
            });
        }
    }
    private static final Packet.Type<Packet> CLICK = new Packet.Type<>(Identifier.parse(REQUEST));
    private static final Packet.Type<Packet> UPDATE = new Packet.Type<>(Identifier.parse(SYNC));
    private static final Packet.Type<Packet> COOP = new Packet.Type<>(Identifier.parse(CoopWire.CHANNEL));
    private static final Packet.Type<Packet> INPUT = new Packet.Type<>(Identifier.parse(TrialWire.INPUT));
    private static final Packet.Type<Packet> DISPLAY = new Packet.Type<>(Identifier.parse(TrialWire.DISPLAY));
    private static final Packet.Type<Packet> CHAIN = new Packet.Type<>(Identifier.parse(ChainWire.CHANNEL));
    private static final Packet.Type<Packet> PARKOUR = new Packet.Type<>(Identifier.parse(ParkourWire.CHANNEL));
    private static final Packet.Type<Packet> RELEASE = new Packet.Type<>(Identifier.parse(UpdateWire.OFFER));
    private static final Packet.Type<Packet> DOWNLOAD = new Packet.Type<>(Identifier.parse(UpdateWire.GET));
    private static final Packet.Type<Packet> CHUNK = new Packet.Type<>(Identifier.parse(UpdateWire.DATA));
    private static ClientLevel level;
    private static Frame frame = Frame.OFF;
    private static long received;

    @Override public void onInitializeClient() {
        Controls.init();
        ClientUpdater.init();
        PayloadTypeRegistry.serverboundPlay().register(DOWNLOAD,Packet.codec(DOWNLOAD));
        PayloadTypeRegistry.clientboundPlay().register(RELEASE,Packet.codec(RELEASE));
        PayloadTypeRegistry.clientboundPlay().register(CHUNK,Packet.codec(CHUNK));
        ClientPlayNetworking.registerGlobalReceiver(RELEASE,(packet,ctx)->ClientUpdater.offer(ctx.client(),packet.data,
                hash->ClientPlayNetworking.send(new Packet(DOWNLOAD,hash))));
        ClientPlayNetworking.registerGlobalReceiver(CHUNK,(packet,ctx)->ClientUpdater.chunk(packet.data));
        PayloadTypeRegistry.serverboundPlay().register(INPUT,Packet.codec(INPUT));
        PayloadTypeRegistry.clientboundPlay().register(DISPLAY,Packet.codec(DISPLAY));
        ClientPlayNetworking.registerGlobalReceiver(DISPLAY,(packet,ctx)->TrialHud.receive(ctx.client(),TrialWire.read(packet.data)));
        PayloadTypeRegistry.clientboundPlay().register(CHAIN,Packet.codec(CHAIN));
        ClientPlayNetworking.registerGlobalReceiver(CHAIN,(packet,ctx)->ChainClient.receive(ctx.client(),ChainWire.read(packet.data)));
        PayloadTypeRegistry.clientboundPlay().register(PARKOUR,Packet.codec(PARKOUR));
        ClientPlayNetworking.registerGlobalReceiver(PARKOUR,(packet,ctx)->ParkourClient.receive(ctx.client(),ParkourWire.read(packet.data)));
        CoopClient.init();
        PayloadTypeRegistry.clientboundPlay().register(COOP, Packet.codec(COOP));
        ClientPlayNetworking.registerGlobalReceiver(COOP, (packet, context) -> {
            var event = CoopWire.read(packet.data);
            if (event != null) CoopClient.receive(context.client(), event);
        });
        PayloadTypeRegistry.serverboundPlay().register(CLICK, Packet.codec(CLICK));
        PayloadTypeRegistry.clientboundPlay().register(UPDATE, Packet.codec(UPDATE));
        ClientPlayNetworking.registerGlobalReceiver(UPDATE, (packet, context) -> {
            try {
                frame = decode(packet.data);
                level = context.client().level;
                received = System.nanoTime();
            } catch (IOException ignored) { reset(); }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((connection, mc) -> {
            ClientUpdater.disconnect(); Controls.disconnect(); reset(); CoopClient.clear(); ChainClient.clear(); ParkourClient.clear(); TrialHud.clear();
            SceneCamera.reset(mc);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ClientUpdater.tick();
            Controls.tick(mc);
            TrialHud.tick(mc);
            ChainClient.tick(mc);
            ParkourClient.tick(mc);
            CoopClient.tick(mc);
            SceneCamera.tick(mc);
            if (level != mc.level || !frame.enabled() || System.nanoTime() - received > 6_000_000_000L) {
                if (level != null || frame.enabled()) reset();
            } else if (level != null) {
                if (Controls.on("enabled") && Controls.on("waypoints")) XaeroMarks.show(frame.marks());
                else XaeroMarks.clear();
            }
        });
    }

    private static void reset() {
        level = null;
        frame = Frame.OFF;
        XaeroMarks.clear();
    }

    static void intent(byte action) { ClientPlayNetworking.send(new Packet(INPUT,new byte[]{action})); }
    static boolean click(long window,boolean stance) {
        if (!frame.enabled() && !TrialHud.connected()) return false;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getConnection() == null
                || !mc.isWindowActive() || mc.getWindow().handle() != window || mc.gui.overlay() != null) return false;
        Point point = null;
        var screen = mc.gui.screen();
        if (screen instanceof MapCursor cursor) {
            if (mc.player.isShiftKeyDown()) return true;
            if (level!=mc.level || !frame.enabled() || !Controls.on("map") || !TrialHud.allowed(TrialWire.MAP)) return false;
            if (!level.dimension().equals(cursor.dabmeupbro$dimension())) {
                mc.player.sendOverlayMessage(Component.literal("Открой карту текущего измерения"));
                return true;
            }
            point = new Point(cursor.dabmeupbro$x(), cursor.dabmeupbro$y(), cursor.dabmeupbro$z());
        } else if (screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        else {
            boolean sneak=mc.player.isShiftKeyDown();
            boolean ping=!sneak && frame.enabled() && Controls.on("pings") && TrialHud.allowed(TrialWire.PING);
            if (TrialHud.connected() && Controls.on("gestures") && TrialHud.allowed(TrialWire.HAND)) {
                intent(stance ? TrialWire.STANCE : ping ? TrialWire.USE : TrialWire.GESTURE); return true;
            }
            if (!ping) return false;
        }
        // A live server frame confirms support even on proxies that omit minecraft:register.
        ClientPlayNetworking.send(new Packet(CLICK, request(point)));
        return true;
    }
}
