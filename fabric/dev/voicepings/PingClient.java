package dev.voicepings;

import dev.voicepings.mixin.MapCursor;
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
import static dev.voicepings.Wire.*;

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
    private static ClientLevel level;
    private static Frame frame = Frame.OFF;
    private static long received;

    @Override public void onInitializeClient() {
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
        ClientPlayConnectionEvents.DISCONNECT.register((connection, mc) -> { reset(); CoopClient.clear(); });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            CoopClient.tick(mc);
            if (level != mc.level || !frame.enabled() || System.nanoTime() - received > 6_000_000_000L) {
                if (level != null || frame.enabled()) reset();
            } else if (level != null) {
                XaeroMarks.show(frame.marks());
            }
        });
    }

    private static void reset() {
        level = null;
        frame = Frame.OFF;
        XaeroMarks.clear();
    }

    public static boolean click(long window) {
        if (!frame.enabled()) return false;
        var mc = Minecraft.getInstance();
        if (mc.level == null || level != mc.level || mc.player == null || mc.getConnection() == null
                || !mc.isWindowActive() || mc.getWindow().handle() != window || mc.gui.overlay() != null) return false;
        Point point = null;
        var screen = mc.gui.screen();
        if (screen instanceof MapCursor cursor) {
            if (!level.dimension().equals(cursor.voicepings$dimension())) {
                mc.player.sendOverlayMessage(Component.literal("Открой карту текущего измерения"));
                return true;
            }
            point = new Point(cursor.voicepings$x(), cursor.voicepings$y(), cursor.voicepings$z());
        } else if (screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        // A live server frame confirms support even on proxies that omit minecraft:register.
        ClientPlayNetworking.send(new Packet(CLICK, request(point)));
        return true;
    }
}
