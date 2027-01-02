package dev.dabmeupbro;

import java.util.*;
import java.util.function.Predicate;
import static dev.dabmeupbro.TrialWire.*;

/** Ordered from the ledge down. Only deliberate taps by the anchor can leave ANCHOR. */
final class Chain<T> {
    static final double GAP = 1.82;
    private final List<T> members = new ArrayList<>();
    private final List<T> view = Collections.unmodifiableList(members);
    private final Map<T,Deque<Integer>> clicks = new HashMap<>();
    private final int capacity;
    private boolean grouped;
    private int mode = ANCHOR, tension, cps, goal, lifted;

    Chain(T anchor, int capacity) { members.add(anchor); this.capacity=capacity; }
    List<T> members() { return view; }
    T anchor() { return members.getFirst(); }
    T tail() { return members.getLast(); }
    int count() { return members.size()-1; }
    int mode() { return mode; }
    int lifted() { return lifted; }
    boolean grouped() { return grouped; }
    int percent() { return tension==0 ? 0 : Math.max(1,tension/10); }
    int goal() { return goal; }
    int cps() { return cps; }
    int own(T p) { var q=clicks.get(p); return q==null ? 0 : q.size(); }

    boolean open(T hand) { return mode==ANCHOR && tail().equals(hand) && count()<capacity; }
    boolean accepts(T hand,T p,Predicate<T> sameGroup) {
        return open(hand) && !members.contains(p) && ((!grouped && count()==0)
                || (sameGroup.test(p) && members.stream().allMatch(sameGroup)));
    }
    boolean join(T hand,T p,Predicate<T> sameGroup) {
        if (!accepts(hand,p,sameGroup)) return false;
        members.add(p);
        // A group chain stays private even while the last player is away or already on the ledge.
        if (count()>1) grouped=true;
        return true;
    }
    List<T> detach(T p) {
        int from=members.indexOf(p);
        if (mode!=ANCHOR || from<1) return List.of();
        var suffix=members.subList(from,members.size());
        var released=List.copyOf(suffix);
        suffix.clear();
        return released;
    }

    void begin(int load, boolean qte) {
        if (mode!=ANCHOR || count()==0) return;
        goal=2+(load+1)/2;
        tension=qte ? 300 : 1000;
        mode=qte ? LIFT : REEL;
    }
    // The shared per-player TapGate has already filtered duplicates from all input sources.
    void tap(T p, int tick) {
        if (mode!=LIFT || !members.contains(p)) return;
        clicks.computeIfAbsent(p,k->new ArrayDeque<>()).addLast(tick);
        cps++;
    }
    boolean strain(int now, Predicate<T> strong) {
        if (mode!=LIFT) return true;
        cps=0;
        for (var e:clicks.entrySet()) {
            var q=e.getValue();
            if (!strong.test(e.getKey())) q.clear();
            while (!q.isEmpty() && now-q.getFirst()>=20) q.removeFirst();
            cps+=q.size();
        }
        int rate=strong.test(anchor()) ? cps : 0;
        // Stored in tenths of a percent. A little starting tension gives the others time to react.
        int delta=rate>=goal ? Math.min(22,10*rate/goal) : -Math.max(3,10*(goal-rate)/goal);
        tension=Math.clamp(tension+delta,0,1000);
        if (tension==1000) mode=REEL;
        return tension>0;
    }
    T landed() {
        lifted++;
        return members.remove(1);
    }

    // Feet need to pass through the catch zone, upwards or downwards, below the free hand.
    static boolean inReach(double dx, double dy, double dz) {
        return dx*dx+dz*dz<=.85*.85 && dy>=-1.15 && dy<=.48;
    }
    record Step(double rise, double across) {
        // Keep a full body of clearance until the lead moves sideways onto the ledge.
        double followerRise(double firstDrop) { return firstDrop*rise+(GAP-firstDrop)*ease(2*across-1); }
    }
    static int reelTicks(int lifted) { return (int)Math.ceil(20/(1+.22*lifted)); }
    static Step step(int tick, int lifted) {
        // Each new lead was one rung further down. Speed it up, but always hit both endpoints.
        double t=tick*(1+.22*lifted);
        return new Step(ease(t/10),ease((t-10)/10));
    }
    private static double ease(double t) {
        double x=Math.clamp(t,0,1);
        return x*x*(3-2*x);
    }
}
