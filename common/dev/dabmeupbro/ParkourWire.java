package dev.dabmeupbro;

import java.nio.ByteBuffer;
import static dev.dabmeupbro.TrialWire.*;

/** Server -> client. Each carrier owns one link, so a tower needs no size or depth field. */
public record ParkourWire(Kind kind, int base, int partner, int flags) {
    public static final String CHANNEL="dabmeupbro:parkour_v1";
    public enum Kind { SEAT, STAND, READY, RUN, LAUNCH, CLEAR, CATCH }
    public boolean impact() { return kind==Kind.LAUNCH || kind==Kind.CATCH; }
    public boolean has(int flag) { return (flags&flag)!=0; }
    public boolean shoulders() { return kind==Kind.SEAT || kind==Kind.STAND; }

    public byte[] encode() {
        return ByteBuffer.allocate(10).put((byte)kind.ordinal()).putInt(base).putInt(partner).put((byte)flags).array();
    }
    public static ParkourWire read(byte[] bytes) {
        if (bytes.length!=10) return null;
        var b=ByteBuffer.wrap(bytes);
        int type=Byte.toUnsignedInt(b.get());
        if (type>=Kind.values().length) return null;
        var kind=Kind.values()[type];
        int base=b.getInt(), partner=b.getInt(), flags=Byte.toUnsignedInt(b.get());
        if ((base==partner)!=(kind==Kind.READY || kind==Kind.CLEAR)
                || (flags&~(ANIM|HUD|SOUND|PARTICLES))!=0) return null;
        return new ParkourWire(kind,base,partner,flags);
    }
}
