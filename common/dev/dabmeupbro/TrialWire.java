package dev.dabmeupbro;

import java.nio.ByteBuffer;

/** The client sends intents only. Targets, deadlines, loads and results are server-owned. */
public record TrialWire(int mode, int ticks, int value, int goal, int extra, int flags) {
    public static final String INPUT="dabmeupbro:input_v3", DISPLAY="dabmeupbro:display_v3";
    public static final byte USE=1, TAP=2, CANCEL=3, GESTURE=4, STANCE=5, HOLD=6, RELEASE=7;
    public static final int IDLE=0, DAB=1, LIFT=2, ANCHOR=3, HANG=4, REEL=5, CLEAR=6;
    public static final int HAND=1, PING=2, MAP=4, SOUND=8, PARTICLES=16, ANIM=32, HUD=64, DAMAGE=128, HOLD_INPUT=256;
    public static final int GREEN=45, HIGH=70, RED=85;
    public boolean has(int flag) { return (flags & flag)!=0; }
    public byte[] encode() {
        return ByteBuffer.allocate(24).putInt(mode).putInt(ticks).putInt(value).putInt(goal).putInt(extra).putInt(flags).array();
    }
    public static TrialWire read(byte[] bytes) {
        if (bytes.length!=24) return null;
        var b=ByteBuffer.wrap(bytes);
        var t=new TrialWire(b.getInt(),b.getInt(),b.getInt(),b.getInt(),b.getInt(),b.getInt());
        if (t.mode<0 || t.mode>CLEAR || t.ticks<0 || t.ticks>1200 || t.goal<1 || t.goal>1000
                || t.value<0 || t.value>t.goal || t.extra<0 || t.extra>9999) return null;
        return t;
    }
}
