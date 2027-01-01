package dev.dabmeupbro;

import java.nio.ByteBuffer;

/** Server -> renderer only. No client packet is accepted on this channel. */
public record CoopWire(Kind kind, int actor, int partner, int ticks, int progress) {
    public static final String CHANNEL = "dabmeupbro:coop_v1";
    public static final String SOS = "@sos";
    public enum Kind { REACH, REACH_DOWN, DAB_CLAP, PULL, REVIVE, SAVED, STOP, BLEED, HELPING, HIDE,
        // Appended so older clients ignore the new presentation kinds as unknown ordinals.
        DAB_QTE, DAB_OVERLOAD }

    public byte[] encode() {
        return ByteBuffer.allocate(17).put((byte)kind.ordinal()).putInt(actor).putInt(partner)
                .putInt(ticks).putInt(progress).array();
    }

    public static CoopWire read(byte[] bytes) {
        if (bytes.length != 17) return null;
        var b = ByteBuffer.wrap(bytes);
        int key = Byte.toUnsignedInt(b.get());
        if (key >= Kind.values().length) return null;
        var e = new CoopWire(Kind.values()[key], b.getInt(), b.getInt(), b.getInt(), b.getInt());
        return e.ticks < 0 || e.ticks > 1000 || e.progress < 0 || e.progress > 70 ? null : e;
    }
}
