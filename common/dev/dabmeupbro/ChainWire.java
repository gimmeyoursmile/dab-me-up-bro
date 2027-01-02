package dev.dabmeupbro;

import java.nio.ByteBuffer;
import java.util.*;
import static dev.dabmeupbro.TrialWire.*;

/** Server-only snapshots. The ordered IDs describe both neighbours of every middle player. */
public record ChainWire(int mode, float yaw, int lifted, int percent, int cps, int goal, int own,
                        int flags, List<Integer> members) {
    public static final String CHANNEL="dabmeupbro:chain_v1";
    public static final int TIRED=1, ANCHOR_TIRED=2;
    private static final int HEADER=11;

    public ChainWire { members=List.copyOf(members); }
    public int anchor() { return members.getFirst(); }
    public boolean has(int mask) { return (flags & mask)!=0; }
    public boolean leftUp(int index) { return ((index+lifted)&1)!=0; }
    public String status(int index) {
        if (mode==REEL) return "Подъём • осталось: "+(members.size()-1);
        if (members.size()==1) return "Рука над уступом • жди зацепа";
        String tired=has(TIRED) ? " • Поешь!" : has(ANCHOR_TIRED) ? " • Верхнему нужна еда" : "";
        if (mode==LIFT) return percent+"% • "+cps+"/"+goal+" CPS • твои: "+own+tired;
        return (index==0 ? "Цепочка ×"+(members.size()-1) : "Держись! • звено "+index)+tired;
    }
    public static ChainWire clear(int anchor) {
        return new ChainWire(CLEAR,0,0,0,0,0,0,0,List.of(anchor));
    }
    public byte[] encode() {
        var b=ByteBuffer.allocate(HEADER+members.size()*4).put((byte)mode).putFloat(yaw)
                .put((byte)lifted).put((byte)percent).put((byte)cps).put((byte)goal).put((byte)own).put((byte)flags);
        for (int id:members) b.putInt(id);
        return b.array();
    }
    public static ChainWire read(byte[] bytes) {
        int n=bytes.length-HEADER;
        if (n<4 || n>24 || n%4!=0) return null;
        var b=ByteBuffer.wrap(bytes);
        int mode=b.get();
        float yaw=b.getFloat();
        int lifted=b.get(), percent=b.get(), cps=b.get(), goal=b.get(), own=b.get(), flags=b.get();
        if ((mode!=ANCHOR && mode!=LIFT && mode!=REEL && mode!=CLEAR) || !Float.isFinite(yaw)
                || lifted<0 || lifted>4 || percent<0 || percent>100 || cps<0 || cps>60
                || goal<0 || goal>60 || own<0 || own>10 || own>cps || (flags & ~(TIRED|ANCHOR_TIRED|ANIM|HUD))!=0
                || (mode==CLEAR && n!=4) || ((mode==LIFT || mode==REEL) && (n<8 || (goal==0 && (flags&HUD)!=0)))) return null;
        var ids=new ArrayList<Integer>(n/4);
        while (b.hasRemaining()) {
            int id=b.getInt();
            if (ids.contains(id)) return null;
            ids.add(id);
        }
        return new ChainWire(mode,yaw,lifted,percent,cps,goal,own,flags,ids);
    }
}
