package dev.dabmeupbro;

import java.lang.reflect.*;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/** Mojang-mapped Paper 26.3. Copy the entity's flags, never change the real metadata. */
final class PrivateGlow {
    private final Logger log;
    private Method handle, data, get, create, send;
    private Constructor<?> packet;
    private Field connection;
    private Object flags;
    private boolean unavailable;

    PrivateGlow(Logger log, boolean enabled) { this.log = log; unavailable=!enabled; }

    private void bind(Player player) throws ReflectiveOperationException {
        Class<?> entity = Class.forName("net.minecraft.world.entity.Entity");
        Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
        Class<?> accessor = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
        Field key = entity.getDeclaredField("DATA_SHARED_FLAGS_ID");
        key.setAccessible(true);
        flags = key.get(null);
        data = entity.getMethod("getEntityData");
        get = data.getReturnType().getMethod("get", accessor);
        create = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue")
                .getMethod("create", accessor, Object.class);
        packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket")
                .getConstructor(int.class, List.class);
        connection = serverPlayer.getField("connection");
        send = connection.getType().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
        handle = player.getClass().getMethod("getHandle");
    }

    void show(Player viewer, Player actor, boolean on) {
        if (unavailable || !viewer.isOnline() || viewer.getWorld() != actor.getWorld()
                || !viewer.canSee(actor) || !actor.isTrackedBy(viewer)) return;
        try {
            if (handle == null) bind(actor);
            byte original = (Byte)get.invoke(data.invoke(handle.invoke(actor)), flags);
            byte value = on ? (byte)(original | 0x40) : original;
            var metadata = create.invoke(null, flags, value);
            send.invoke(connection.get(handle.invoke(viewer)), packet.newInstance(actor.getEntityId(), List.of(metadata)));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            unavailable = true;
            log.warning("Private glow unavailable on this Paper build: " + ex);
        }
    }
}
